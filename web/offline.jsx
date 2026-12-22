import {Readability} from '@mozilla/readability';

export const restoreLock={active:false};
const keys=['folders_v3','stream_settings','global_stream_settings','feed_specific_settings',
  'blocked_words','read_urls_v1','unread_urls_v1','open_external_browser','folder_open_state',
  'ui_state','tts_settings','dark_mode'].map(k=>'akkar_'+k);

function snapshot(articles){
  const data=Object.fromEntries(keys.map(k=>[k,localStorage.getItem(k)]));
  const {voice,speed,steps,waitForFull,serverUrl,username}=JSON.parse(data.akkar_tts_settings||'{}');
  data.akkar_tts_settings=JSON.stringify({voice,speed,steps,waitForFull,serverUrl,username});
  if(!Array.isArray(JSON.parse(data.akkar_folders_v3))) throw Error('Mangler mapper');
  return {time:Date.now(),data,read:articles.filter(a=>a.read).map(a=>a.url),
    known:articles.map(a=>a.url)};
}

function transact(open,work){
  return open().then(db=>new Promise((resolve,reject)=>{
    const tx=db.transaction('state','readwrite');
    tx.oncomplete=()=>resolve();
    tx.onabort=()=>reject(tx.error||Error('Avbrutt'));
    try{work(tx.objectStore('state'));}catch(e){tx.abort();reject(e);}
  }));
}
const historyKey='backups46';
async function save(open,articles,forced=false){
  const snap=snapshot(articles);
  await transact(open,store=>{
    const req=store.get(historyKey);
    req.onsuccess=()=>{
      const list=req.result||[];
      const last=list[0];
      if(!forced && last && JSON.stringify({...last,time:0})===JSON.stringify({...snap,time:0}))return;
      const days=new Set();
      const next=[snap,...list].filter((item,i)=>{
        if(i<5)return true;
        const day=new Date(item.time).toDateString();
        if(days.has(day)||days.size>=7)return false;
        days.add(day);
        return true;
      });
      store.put(next,historyKey);
    };
  });
}

async function restore(open,snap,articles){
  if(!confirm('Gjenopprette abonnementer, innstillinger, filtre og lesestatus? Endringene kan synkroniseres til andre enheter. Lagrede artikler beholdes.'))return;
  restoreLock.active=true;
  const data={...snap.data};
  const before={};
  try{
    await save(open,articles,true);
    const now=Date.now();
    const read=JSON.parse(data.akkar_read_urls_v1||'{}');
    const unread=JSON.parse(data.akkar_unread_urls_v1||'{}');
    const seen=new Set(snap.read);
    const known=new Set(snap.known);
    for(const url of new Set([...snap.known,...Object.keys(read),...Object.keys(unread),
      ...Object.keys(JSON.parse(localStorage.getItem('akkar_read_urls_v1')||'{}'))])){
      const wasRead=seen.has(url)||(!known.has(url)&&read[url]&&!unread[url]);
      (wasRead?read:unread)[url]=now;
      delete (wasRead?unread:read)[url];
    }
    data.akkar_read_urls_v1=JSON.stringify(read);
    data.akkar_unread_urls_v1=JSON.stringify(unread);
    data.akkar_folders_updated_at=data.akkar_settings_updated_at=String(now);
    data.akkar_startup_articles=null;
    const current=JSON.parse(localStorage.getItem('akkar_tts_settings')||'{}');
    const cfg=JSON.parse(data.akkar_tts_settings);
    if(cfg.serverUrl===current.serverUrl && cfg.username===current.username)cfg.password=current.password;
    data.akkar_tts_settings=JSON.stringify(cfg);
    const apply=(k,v)=>v===null?localStorage.removeItem(k):localStorage.setItem(k,v);
    for(const [k,v] of Object.entries(data)){
      before[k]=localStorage.getItem(k);
      apply(k,v);
    }
    await transact(open,store=>store.put(articles.map(a=>({...a,read:!!read[a.url]})),'articles'));
    location.reload();
  }catch(e){
    restoreLock.active=false;
    for(const k of Object.keys(before).reverse())before[k]===null?localStorage.removeItem(k):localStorage.setItem(k,before[k]);
    throw e;
  }
}

export function useBackup(open,read,ready,articles,settingsOpen,changes){
  const [list,setList]=React.useState([]);
  const [error,setError]=React.useState('');
  const [selected,select]=React.useState(null);
  const first=React.useRef(true);
  const report=()=>setError('Lagring mislyktes. Sjekk ledig plass og nettlesertillatelser.');
  const reload=()=>read(historyKey).then(value=>setList(value||[])).catch(report);
  React.useEffect(()=>{
    if(!ready)return;
    const run=()=>{if(!restoreLock.active)save(open,articles).then(()=>{setError('');if(settingsOpen)reload();}).catch(report);};
    if(first.current){first.current=false;run();}
    const id=setTimeout(run,1800);
    const flush=()=>{if(document.hidden)run();};
    document.addEventListener('visibilitychange',flush);
    return ()=>{clearTimeout(id);document.removeEventListener('visibilitychange',flush);};
  },[ready,articles,settingsOpen,...changes]);
  React.useEffect(()=>{if(settingsOpen)reload();},[settingsOpen]);
  const item=selected ? list.find(a=>a.time===selected) : list[0];
  return <section className="space-y-2 p-3 rounded-xl border dark:border-darkborder">
    <h4 className="font-semibold text-sm">Sikkerhetskopier</h4>
    <p>Abonnementer, innstillinger, filtre og lesestatus lagres automatisk på denne enheten. Hvis du sletter nettstedsdata, forsvinner også kopiene.</p>
    {error&&<p role="alert" className="text-red-500">{error}</p>}
    {item&&<select aria-label="Sikkerhetskopi" className="w-full p-2 rounded dark:bg-darksidebar" value={item.time} onChange={e=>select(Number(e.target.value))}>
      {list.map(s=><option value={s.time} key={s.time}>{new Date(s.time).toLocaleString('nb-NO')} · {JSON.parse(s.data.akkar_folders_v3).flatMap(f=>f.feeds||[]).length} kilder</option>)}
    </select>}
    <div className="flex gap-3">
      <button disabled={!ready} onClick={()=>save(open,articles,true).then(()=>{select(0);reload();}).catch(report)} className="underline">Ta kopi nå</button>
      <button disabled={!ready||!item} onClick={()=>restore(open,item,articles).catch(report)} className="rounded-lg bg-brand-600 text-white px-3 py-2">Gjenopprett</button>
    </div>
  </section>;
}

export function feedText(raw){
  if(typeof raw!=="string"||!raw)return '';
  if(!/[<&]/.test(raw))return raw.trim();
  const template=document.createElement('template');
  template.innerHTML=raw;
  template.content.querySelectorAll('script,style,noscript,iframe,svg').forEach(el=>el.remove());
  template.content.querySelectorAll('p,br,li,div,h2,h3').forEach(el=>el.after('\n'));
  return template.content.textContent.replace(/\n\s*\n/g,'\n\n').trim();
}

export function useOffline(saved,ready,setArticles){
  const [online,setOnline]=React.useState(navigator.onLine);
  const queue=React.useRef(new Map());
  const running=React.useRef(false);
  const tried=React.useRef(new Set());
  React.useEffect(()=>{
    const update=()=>{tried.current.clear();setOnline(navigator.onLine);};
    window.addEventListener('online',update);
    window.addEventListener('offline',update);
    return ()=>{window.removeEventListener('online',update);window.removeEventListener('offline',update);};
  },[]);
  React.useEffect(()=>{
    if(!ready)return;
    queue.current=new Map(saved.filter(a=>!a.offlineText && /^https?:\/\//i.test(a.url)&&!tried.current.has(a.url)).map(a=>[a.url,a]));
    if(running.current||!online)return;
    async function drain(){
      running.current=true;
      try{
        while(navigator.onLine && queue.current.size){
          const [url,a]=queue.current.entries().next().value;
          queue.current.delete(url);
          tried.current.add(url);
          try{
            const res=await fetch('/akkar/read?url='+encodeURIComponent(url),{credentials:'omit',referrerPolicy:'no-referrer',signal:AbortSignal.timeout(10000)});
            if(!res.ok||!res.headers.get('content-type')?.includes('text/'))continue;
            const doc=new DOMParser().parseFromString(await res.text(),'text/html');
            const parsed=new Readability(doc,{maxElemsToParse:30000}).parse();
            const text=feedText(parsed?.content);
            if(text.length>Math.max(250,feedText(a.content||a.summary).length))
              setArticles(prev=>prev.map(row=>row.url===url&&row.starred?{...row,offlineText:text}:row));
          }catch{/* The stored RSS text remains available when the publisher blocks direct access. */}
        }
      }finally{running.current=false;}
    }
    drain();
  },[saved,ready,online]);
  return online;
}

