package no.pskinnes.akkar.flutter;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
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

  @Override public void configureFlutterEngine(FlutterEngine engine) {
    super.configureFlutterEngine(engine);
    channel=new MethodChannel(engine.getDartExecutor().getBinaryMessenger(),"akkar/android");
    channel.setMethodCallHandler((call,result)->{
      if(call.method.equals("back") && active!=null) {
        active.evaluateJavascript("Boolean(window.akkarBack && window.akkarBack())",value->result.success("true".equals(value)));
      } else if(call.method.equals("minimize")) {
        moveTaskToBack(true);
        result.success(null);
      } else result.success(false);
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
      active=web;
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
        @Override public void onPageFinished(WebView v,String url){
          checkReady(v,40);
        }
        private void checkReady(WebView v,int remaining){
          if(active==v)v.evaluateJavascript("!!(window.akkarBack && document.getElementById('root')?.childElementCount)",value->{
            if(active!=v)return;
            if("true".equals(value))channel.invokeMethod("loaded",null);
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
        @Override public boolean onJsPrompt(WebView v,String url,String msg,String value,JsPromptResult result){
          if(!local(Uri.parse(url)) || !"akkar-native".equals(msg))return false;
          try {
            JSONObject obj=new JSONObject(value);
            String action=obj.getString("action");
            String data=obj.getString("data");
            if("check".equals(action))updates.check(true);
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


