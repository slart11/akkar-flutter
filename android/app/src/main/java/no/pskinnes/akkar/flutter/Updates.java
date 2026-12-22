package no.pskinnes.akkar.flutter;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.Toast;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class Updates {
    static final String REPO = "slart11/akkar-flutter";
    static final String NAME = "Akkar-Flutter.apk";
    final Activity activity;
    boolean busy;
    boolean requested;
    Updates(Activity a){activity=a;}

    void check(boolean manual){
        requested |= manual;
        if(busy)return;
        SharedPreferences prefs=activity.getSharedPreferences("releases",Context.MODE_PRIVATE);
        long age=System.currentTimeMillis()-prefs.getLong("last",0);
        if(!manual && age>=0 && age<12*3600000L)return;
        busy=true;
        if(manual)toast("Ser etter oppdateringer …");
        new Thread(()->{
            try{
                int current=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionCode;
                JSONObject release=latest();
                String tag=release.getString("tag_name");
                if(!tag.matches("v[1-9][0-9]{0,8}") || release.optBoolean("draft") || release.optBoolean("prerelease"))throw new IOException();
                int version=Integer.parseInt(tag.substring(1));
                String link="https://github.com/"+REPO+"/releases/download/"+tag+"/"+NAME;
                JSONArray assets=release.getJSONArray("assets");
                boolean found=false;
                for(int i=0;i<assets.length();i++){
                    JSONObject file=assets.getJSONObject(i);
                    if(link.equals(file.optString("browser_download_url")) && file.optLong("size")>0)found=true;
                }
                if(!found)throw new IOException();
                prefs.edit().putLong("last",System.currentTimeMillis()).apply();
                activity.runOnUiThread(()->{
                    boolean show=requested;
                    busy=false;requested=false;
                    if(activity.isFinishing() || activity.isDestroyed())return;
                    if(version<=current){if(show)toast("Du har nyeste versjon (v"+current+").");return;}
                    new AlertDialog.Builder(activity).setTitle("Ny versjon av Akkar")
                        .setMessage("Du har v"+current+". Vil du laste ned "+tag+" fra GitHub? Åpne APK-filen for å installere oppdateringen.")
                        .setPositiveButton("Last ned",(d,w)->{
                            try{activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(link)));}
                            catch(Exception e){toast("Kunne ikke åpne nettleseren.");}
                        }).setNegativeButton("Senere",null).show();
                });
            }catch(Exception e){
                activity.runOnUiThread(()->{
                    if(requested)toast("Kunne ikke sjekke GitHub. Prøv igjen senere.");
                    busy=false;requested=false;
                });
            }
        },"AkkarUpdates").start();
    }

    private JSONObject latest() throws Exception {
        HttpsURLConnection con=(HttpsURLConnection)new URL("https://api.github.com/repos/"+REPO+"/releases/latest").openConnection();
        con.setConnectTimeout(8000);con.setReadTimeout(8000);con.setInstanceFollowRedirects(false);
        con.setRequestProperty("User-Agent","Akkar-Android");
        con.setRequestProperty("Accept","application/vnd.github+json");
        try(InputStream in=con.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;
            while((n=in.read(buf))!=-1){if(out.size()+n>1048576)throw new IOException();out.write(buf,0,n);}
            return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
        }finally{con.disconnect();}
    }
    private void toast(String s){Toast.makeText(activity,s,Toast.LENGTH_SHORT).show();}
}
