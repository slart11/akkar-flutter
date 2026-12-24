package no.pskinnes.akkar.flutter;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.view.View;
import android.webkit.*;
import android.widget.Toast;
import io.flutter.embedding.android.FlutterActivity;
import io.flutter.embedding.engine.FlutterEngine;
import io.flutter.plugin.common.MethodChannel;
import io.flutter.plugin.common.StandardMessageCodec;
import io.flutter.plugin.platform.PlatformView;
import io.flutter.plugin.platform.PlatformViewFactory;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

public final class MainActivity extends FlutterActivity {
  private static final String HOME="https://pskinnes.no/akkar/";
  private final Updates updates=new Updates(this);
  @Override protected void onResume(){super.onResume();updates.check(false);}
  private MethodChannel channel;
  private WebView active;
  private ValueCallback<Uri[]> picker;
  private String pendingExport;
  private boolean readerReady;
  private String incoming;
  private int importGeneration;

  @Override protected void onCreate(android.os.Bundle state){
    super.onCreate(state);
    if (android.os.Build.VERSION.SDK_INT >= 33) unregisterBack = ModernBack.install(this);
    receive(getIntent());
  }
  private Runnable unregisterBack;
  private boolean pendingBack;

  // One owner for button and gesture navigation. Flutter has no Navigator here.
  @Override public void setFrameworkHandlesBack(boolean handled) { }

  @android.annotation.TargetApi(33)
  private static final class ModernBack {
    static Runnable install(MainActivity activity) {
      android.window.OnBackInvokedDispatcher dispatcher = activity.getOnBackInvokedDispatcher();
      android.window.OnBackInvokedCallback callback = activity::readerBack;
      dispatcher.registerOnBackInvokedCallback(
          android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
      return () -> dispatcher.unregisterOnBackInvokedCallback(callback);
    }
  }

  @Override protected void onDestroy() {
    if (unregisterBack != null) unregisterBack.run();
    super.onDestroy();
  }

  @SuppressWarnings("deprecation")
  @Override public void onBackPressed() { readerBack(); }

  private void readerBack() {
    if (!readerReady || active == null) {
      pendingBack = true;
      return;
    }
    pendingBack = false;
    WebView reader = active;
    reader.evaluateJavascript("window.akkarBack?.()", value -> {
      if (reader != active || !readerReady || isFinishing() || isDestroyed()) return;
      if ("\"exit\"".equals(value)) {
        finish();
      }
    });
  }

  @Override protected void onNewIntent(Intent intent){
    super.onNewIntent(intent);
    receive(intent);
  }
  private void receive(Intent intent){
    if(intent==null || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)!=0)return;
    Uri uri;
    if(Intent.ACTION_VIEW.equals(intent.getAction()))uri=intent.getData();
    else if(Intent.ACTION_SEND.equals(intent.getAction())){
      Object stream=intent.getParcelableExtra(Intent.EXTRA_STREAM);
      uri=stream instanceof Uri?(Uri)stream:null;
      if(uri==null && intent.getClipData()!=null && intent.getClipData().getItemCount()>0)
        uri=intent.getClipData().getItemAt(0).getUri();
    }else return;
    setIntent(new Intent(Intent.ACTION_MAIN));
    if(uri==null || !"content".equals(uri.getScheme()) || uri.getAuthority()==null ||
        uri.getAuthority().startsWith(getPackageName())){toast("Velg en OPML-fil i Akkar");return;}
    openImport(uri);
  }
  private void openImport(Uri source){
    final int generation=++importGeneration;
    incoming=null;
    new Thread(()->{
      try(InputStream in="file".equals(source.getScheme()) ? new FileInputStream(source.getPath()) : getContentResolver().openInputStream(source);
          ByteArrayOutputStream buffer=new ByteArrayOutputStream()){
        if(in==null)throw new IOException();
        byte[] block=new byte[16384];int n;
        while((n=in.read(block))!=-1){
          if(buffer.size()+n>2097152)throw new IOException();
          buffer.write(block,0,n);
        }
        String encoded=android.util.Base64.encodeToString(buffer.toByteArray(),android.util.Base64.NO_WRAP);
        runOnUiThread(()->{
          if(generation!=importGeneration || isDestroyed())return;
          incoming=encoded;deliverImport();
        });
      }catch(Exception e){runOnUiThread(()->toast("Velg en lesbar OPML-fil på maks 2 MB"));}
    },"AkkarImport").start();
  }
  private void showMatches(java.util.List<OpmlMatch> files) {
    if(isFinishing()||isDestroyed())return;
    if(files.isEmpty()){toast("Fant ingen OPML-filer");return;}
    files.sort((a,b)->Long.compare(b.modified,a.modified));
    String[] labels=new String[files.size()];
    for(int i=0;i<files.size();i++){
      OpmlMatch item=files.get(i);
      labels[i]=item.name+"\n"+item.folder+(item.modified>0?" · "+android.text.format.DateFormat.getDateFormat(this).format(new java.util.Date(item.modified)):"");
    }
    new android.app.AlertDialog.Builder(this).setTitle("Velg OPML-fil ("+files.size()+")")
      .setItems(labels,(d,i)->{
        OpmlMatch selected=files.get(i);
        openImport(selected.source);
      }).setNegativeButton("Avbryt",null).show();
  }
  private static final class OpmlMatch {
    final Uri source;
    final String name,folder;
    final long modified;
    OpmlMatch(Uri source,String name,String folder,long modified) {
      this.source=source;this.name=name;this.folder=folder;this.modified=modified;
    }
  }
  private static final int ACCESS=83;
  private void askForScan(){
    if(android.os.Build.VERSION.SDK_INT<30){chooseFolder();return;}
    if(android.os.Environment.isExternalStorageManager()){scanPhone();return;}
    new android.app.AlertDialog.Builder(this)
      .setTitle("Finn OPML på telefonen")
      .setMessage("For å søke i delt lagring, inkludert Nedlastinger, krever Android lese- og skrivetilgang til alle filer. Akkar søker lokalt etter filnavn og leser bare OPML-filen du velger. Du kan slå av tilgangen etterpå i Android-innstillingene.")
      .setPositiveButton("Åpne innstillinger",(d,w)->{
        try{startActivityForResult(new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+getPackageName())),ACCESS);}
        catch(Exception e){chooseFolder();}
      }).setNeutralButton("Velg mappe",(d,w)->chooseFolder())
      .setNegativeButton("Avbryt",null).show();
  }
  private void scanPhone(){
    if(android.os.Build.VERSION.SDK_INT<30 || !android.os.Environment.isExternalStorageManager())return;
    android.os.storage.StorageManager storage=getSystemService(android.os.storage.StorageManager.class);
    startSearch((matches,cancel)->{
      for(android.os.storage.StorageVolume volume:storage.getStorageVolumes()){
        File root=volume.getDirectory();
        if(root==null)continue;
        java.util.ArrayDeque<File> dirs=new java.util.ArrayDeque<>();
        dirs.add(root);
        while(!dirs.isEmpty()&&!cancel.get()){
          File dir=dirs.removeFirst();
          File[] items=dir.listFiles();
          if(items==null)continue;
          for(File item:items){
            if(cancel.get())return;
            if(java.nio.file.Files.isSymbolicLink(item.toPath()))continue;
            if(item.isDirectory()){
              if(dir.getName().equals("Android") && (item.getName().equals("data")||item.getName().equals("obb")))continue;
              dirs.add(item);
            } else if(item.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".opml")&&item.isFile()&&item.canRead()){
              matches.add(new OpmlMatch(Uri.fromFile(item),item.getName(),dir.getName(),item.lastModified()));
            }
          }
        }
      }
    });
  }
  private void chooseFolder(){
    try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),84);}
    catch(Exception e){toast("Kunne ikke åpne mappevelgeren");}
  }
  private interface Search {
    void run(java.util.List<OpmlMatch> matches,java.util.concurrent.atomic.AtomicBoolean cancel);
  }
  private void startSearch(Search search){
    java.util.concurrent.atomic.AtomicBoolean cancel=new java.util.concurrent.atomic.AtomicBoolean();
    android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this)
      .setMessage("Søker etter OPML-filer …")
      .setNegativeButton("Avbryt",(d,w)->cancel.set(true))
      .setOnCancelListener(d->cancel.set(true)).show();
    new Thread(()->{
      java.util.List<OpmlMatch> matches=new java.util.ArrayList<>();
      try{search.run(matches,cancel);}catch(Exception e){
        runOnUiThread(()->{if(!isDestroyed()&&!cancel.get()){dialog.dismiss();toast("Kunne ikke lese mappen");}});return;
      }
      runOnUiThread(()->{if(!isDestroyed()&&!cancel.get()){dialog.dismiss();showMatches(matches);}});
    },"AkkarFileSearch").start();
  }
  private void scanFolder(Uri tree){
    startSearch((matches,cancel)->{
      java.util.ArrayDeque<String[]> queue=new java.util.ArrayDeque<>();
      java.util.HashSet<String> seen=new java.util.HashSet<>();
      queue.add(new String[]{DocumentsContract.getTreeDocumentId(tree),"Valgt mappe"});
      String[] columns={"document_id","_display_name","mime_type","last_modified"};
      while(!queue.isEmpty()&&!cancel.get()){
        String[] current=queue.removeFirst();
        if(!seen.add(current[0]))continue;
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,current[0]);
        try(android.database.Cursor c=getContentResolver().query(children,columns,null,null,null)){
          while(c!=null && !cancel.get() && c.moveToNext()){
            String id=c.getString(0), name=c.getString(1);
            if(id==null||name==null)continue;
            if(DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2)))queue.add(new String[]{id,name});
            else if(name.toLowerCase(java.util.Locale.ROOT).endsWith(".opml"))
              matches.add(new OpmlMatch(DocumentsContract.buildDocumentUriUsingTree(tree,id),name,current[1],c.getLong(3)));
          }
        }
      }
    });
  }
  private void deliverImport(){
    if(!readerReady || active==null || incoming==null)return;
    String data=incoming;
    incoming=null;
    active.evaluateJavascript("window.akkarReceiveOpml("+JSONObject.quote(data)+")",null);
  }

  @Override public void configureFlutterEngine(FlutterEngine engine) {
    super.configureFlutterEngine(engine);
    channel=new MethodChannel(engine.getDartExecutor().getBinaryMessenger(),"akkar/android");
    channel.setMethodCallHandler((call,result)->{
      if ("back".equals(call.method)) {
        readerBack();
        result.success(null);
      } else result.notImplemented();
    });
    engine.getPlatformViewsController().getRegistry().registerViewFactory("akkar/reader",
      new PlatformViewFactory(StandardMessageCodec.INSTANCE) {
        @Override public PlatformView create(Context ctx,int id,Object args){return new Reader(ctx);}
      });
  }

  private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
  private void external(Uri uri){
    if(uri!=null && ("https".equals(uri.getScheme())||"http".equals(uri.getScheme()))){
      try{startActivity(new Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE));}
      catch(Exception e){toast("Kunne ikke åpne lenken");}
    }
  }
  private boolean local(Uri u){
    return u!=null && "https".equals(u.getScheme()) && "pskinnes.no".equals(u.getHost())
      && u.getPort()==-1 && u.getPath()!=null && u.getPath().startsWith("/akkar/");
  }
  private final class Reader implements PlatformView {
    private final WebView web;
    @SuppressLint("SetJavaScriptEnabled")
    Reader(Context context) {
      web=new WebView(context);
      readerReady=false;active=web;
      web.setBackgroundColor(Color.rgb(6,13,32));
      WebSettings settings=web.getSettings();
      settings.setJavaScriptEnabled(true);
      settings.setDomStorageEnabled(true);
      settings.setAllowFileAccess(false);
      settings.setAllowContentAccess(false);
      settings.setMediaPlaybackRequiresUserGesture(false);
      settings.setTextZoom(100);
      web.setWebViewClient(new WebViewClient(){
        @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){
          Uri u=req.getUrl();
          if(!local(u))return req.isForMainFrame()?new WebResourceResponse("text/plain","UTF-8",null):null;
          String name=u.getPath().substring("/akkar/".length());
          if(name.equals("read") && !req.isForMainFrame() && "GET".equals(req.getMethod()))return DirectReader.read(u.getQueryParameter("url"));
          if(name.isEmpty())name="index.html";
          if(!name.matches("[a-zA-Z0-9_-]+\\.(html|js|css|png|json|webmanifest)"))return new WebResourceResponse("text/plain","UTF-8",null);
          String type=name.endsWith(".js")?"application/javascript":name.endsWith(".css")?"text/css":
            name.endsWith(".png")?"image/png":name.endsWith(".html")?"text/html":"application/json";
          try {
            InputStream in=getAssets().open("flutter_assets/assets/akkar/"+name);
            WebResourceResponse response=new WebResourceResponse(type,type.equals("image/png")?null:"UTF-8",in);
            response.setResponseHeaders(java.util.Collections.singletonMap("Cache-Control","no-store"));
            return response;
          } catch(IOException e){return new WebResourceResponse("text/plain","UTF-8",null);}
        }
        @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){
          if(!req.isForMainFrame())return true;
          if(local(req.getUrl()) && "/akkar/".equals(req.getUrl().getPath()))return false;
          external(req.getUrl());return true;
        }
        @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap icon){
          if(v==active)readerReady=false;
        }
        @Override public void onPageFinished(WebView v,String url){
          checkReady(v,40);
        }
        private void checkReady(WebView v,int remaining){
          if(active==v)v.evaluateJavascript("!!(window.akkarReceiveOpml && window.akkarBack && document.getElementById('root')?.childElementCount)",value->{
            if(active!=v)return;
            if ("true".equals(value)) {
              readerReady = true;
              channel.invokeMethod("loaded", null);
              if (pendingBack) readerBack();
              deliverImport();
            }
            else if(remaining>0)v.postDelayed(()->checkReady(v,remaining-1),150);
            else channel.invokeMethod("failed",null);
          });
        }
        @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e){
          if(r.isForMainFrame() && active==v)channel.invokeMethod("failed",null);
        }
      });
      web.setWebChromeClient(new WebChromeClient(){
        @Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams p){
          if(picker!=null)picker.onReceiveValue(null);
          picker=cb;
          try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),81);}
          catch(Exception e){picker=null;cb.onReceiveValue(null);}
          return true;
        }
        @Override public boolean onJsConfirm(WebView v,String url,String msg,JsResult result){
          if(!local(Uri.parse(url)) || isFinishing()){result.cancel();return true;}
          new android.app.AlertDialog.Builder(MainActivity.this).setTitle("Akkar")
            .setMessage(msg).setPositiveButton("OK",(dialog,which)->result.confirm())
            .setNegativeButton("Avbryt",(dialog,which)->result.cancel())
            .setOnCancelListener(dialog->result.cancel()).show();
          return true;
        }
        @Override public boolean onJsPrompt(WebView v,String url,String msg,String value,JsPromptResult result){
          if(!local(Uri.parse(url)) || !"akkar-native".equals(msg))return false;
          try {
            JSONObject obj=new JSONObject(value);
            String action=obj.getString("action");
            String data=obj.getString("data");
            if("scan".equals(action))web.post(()->askForScan());
            else if("check".equals(action))updates.check(true);
            else if("open".equals(action))external(Uri.parse(data));
            else if("share".equals(action)){
              Intent send=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,data);
              startActivity(Intent.createChooser(send,"Del fra Akkar"));
            }else if("export".equals(action)){
              pendingExport=data;
              startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/xml").putExtra(Intent.EXTRA_TITLE,"akkar_abonnementer.opml"),82);
            }else throw new IllegalArgumentException();
            result.confirm("ok");
          }catch(Exception e){result.cancel();toast("Handlingen kunne ikke fullføres");}
          return true;
        }
      });
      web.loadUrl(HOME);
    }
    @Override public View getView(){return web;}
    @Override public void dispose(){if(active==web)active=null;web.destroy();}
  }
  @Override protected void onActivityResult(int code,int result,Intent intent){
    super.onActivityResult(code,result,intent);
    if(code==ACCESS){
      if(android.os.Build.VERSION.SDK_INT>=30 && android.os.Environment.isExternalStorageManager())scanPhone();
      else toast("Velg Importer OPML for å åpne én fil.");
    }
    if(code==84 && result==Activity.RESULT_OK && intent!=null && intent.getData()!=null)scanFolder(intent.getData());
    if(code==81 && picker!=null){
      picker.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result,intent));picker=null;
    }
    if(code==82){
      String xml=pendingExport;pendingExport=null;
      if(result==Activity.RESULT_OK && intent!=null && xml!=null){
        try(OutputStream out=getContentResolver().openOutputStream(intent.getData())){
          out.write(xml.getBytes(StandardCharsets.UTF_8));toast("Abonnementene er lagret");
        }catch(Exception e){toast("Kunne ikke lagre abonnementene");}
      }
    }
  }
}


