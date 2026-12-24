const fs=require('fs');
let s=fs.readFileSync('app.jsx','utf8').replaceAll('\r','');
const start=s.indexOf('            useEffect(() => {',s.indexOf('mobileBackStateRef.current = {'));
const end=s.indexOf('            }, []);',start);
if(start<0||end<start)throw Error('Back handlers missing');
s=s.slice(0,start)+`            const exitDeadline = useRef(0);
            const [exitHint,setExitHint] = useState(false);
            const clearExit = () => {
                exitDeadline.current = 0;
                setExitHint(false);
            };
            React.useLayoutEffect(clearExit,[isMenuOpen]);
            useEffect(() => {
                if(!exitHint)return;
                const id=setTimeout(clearExit,Math.max(0,exitDeadline.current-performance.now()));
                return ()=>clearTimeout(id);
            },[exitHint]);
            useEffect(() => {
                window.addEventListener('pagehide',clearExit);
                document.addEventListener('visibilitychange',clearExit);
                document.addEventListener('pointerdown',clearExit,true);
                window.akkarBack=()=>{
                    const s=mobileBackStateRef.current;
                    if(s.readingArticle)setReadingArticle(null);
                    else if(s.isAppSettingsOpen)setIsAppSettingsOpen(false);
                    else if(s.contextMenu)setContextMenu(null);
                    else if(s.renameDialog)setRenameDialog(null);
                    else if(s.moveFeedDialog)setMoveFeedDialog(null);
                    else if(s.feedInfoDialog)setFeedInfoDialog(null);
                    else if(s.isFilteredArticlesOpen)setIsFilteredArticlesOpen(false);
                    else if(s.isWordFilterOpen)setIsWordFilterOpen(false);
                    else if(s.isSizeMenuOpen)setIsSizeMenuOpen(false);
                    else if(s.ttsSettingsOpen)setTtsSettingsOpen(false);
                    else if(s.isAddFeedOpen)setIsAddFeedOpen(false);
                    else if(s.isShortcutsOpen)setIsShortcutsOpen(false);
                    else if(s.showReadLaterOnly)setShowReadLaterOnly(false);
                    else if(s.ttsExpanded)setTtsState(prev=>({...prev,expanded:false}));
                    else if(!s.isMenuOpen)setIsMenuOpen(true);
                    else {
                        const now=performance.now();
                        if(now<exitDeadline.current){
                            clearExit();
                            return 'exit';
                        }
                        exitDeadline.current=now+2000;
                        setExitHint(exitDeadline.current);
                        return true;
                    }
                    clearExit();
                    return true;
                };
                return ()=>{
                    delete window.akkarBack;
                    window.removeEventListener('pagehide',clearExit);
                    document.removeEventListener('visibilitychange',clearExit);
                    document.removeEventListener('pointerdown',clearExit,true);
                };
`+s.slice(end);
s=s.replace('{renderSidebarContents(true)}',`{renderSidebarContents(true)}
                                {exitHint && <div role="status" style={{position:'fixed',bottom:80,left:'50%',transform:'translateX(-50%)',width:'max-content',maxWidth:'90vw',textAlign:'center',background:'#10243b',color:'white',border:'1px solid #79c7ce',borderRadius:18,padding:'10px 16px',fontSize:14,pointerEvents:'none'}}>Trykk tilbake én gang til for å avslutte</div>}`)
 .replace('mobileBackStateRef.current = {','mobileBackStateRef.current = { readingArticle, isAppSettingsOpen,')
 .replace("if ('serviceWorker' in navigator && window.isSecureContext)",'if(false)')
 .replace("const blob = new Blob([xmlContent]", "return nativeAction('export',xmlContent); const blob = new Blob([xmlContent]")
 .replace('const exportOPML = () => {',`const exportOPML = () => {
                const esc=v=>String(v??'').replaceAll('&','&amp;').replaceAll('"','&quot;').replaceAll('<','&lt;').replaceAll('>','&gt;');`);
s=s.replace(/const xmlContent = [\s\S]*?<\/opml>/,t=>t.replace(/\$\{(feed\.(?:title|url|type|sourceUrl)[^}]*|f\.name)\}/g,(_,x)=>'$'+'{esc('+x+')}'));
s=`function nativeAction(action,data){
  if(window.prompt('akkar-native',JSON.stringify({action,data}))!=='ok')throw Error('Avbrutt');
}
Object.defineProperty(navigator,'share',{configurable:true,value:async obj=>nativeAction('share',[obj.text,obj.url].filter(Boolean).join('\\\\n'))});
window.open=url=>{nativeAction('open',String(url));return null;};
document.addEventListener('click',e=>{
 const a=e.target.closest?.('a[href]');
 if(a && /^https?:/.test(a.href)){e.preventDefault();nativeAction('open',a.href);}
},true);
`+s;
require('esbuild').buildSync({stdin:{contents:s,resolveDir:process.cwd(),loader:'jsx'},outfile:'../assets/akkar/app.js',bundle:true,target:'es2020',minify:true,legalComments:'inline'});
