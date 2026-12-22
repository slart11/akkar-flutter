package no.pskinnes.akkar.flutter;

import android.webkit.WebResourceResponse;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.net.*;
import java.util.Collections;

// Same-origin, read-only bridge for text feeds. No third-party CORS proxies.
final class DirectReader {
    static WebResourceResponse read(String source) {
        HttpsURLConnection con=null;
        try {
            URL url=new URL(source);
            for(int i=0;i<5;i++){
                if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null)break;
                con=(HttpsURLConnection)url.openConnection();
                con.setConnectTimeout(5000);con.setReadTimeout(8000);
                con.setInstanceFollowRedirects(false);
                con.setRequestProperty("User-Agent","Akkar RSS Android");
                int status=con.getResponseCode();
                if(status>=300&&status<400){
                    url=new URL(url,con.getHeaderField("Location"));
                    con.disconnect();
                    continue;
                }
                if(status!=200)break;
                try(InputStream in=con.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] buf=new byte[16384];int n;
                    while((n=in.read(buf))!=-1){
                        if(out.size()+n>8388608)throw new IOException();
                        out.write(buf,0,n);
                    }
                    return new WebResourceResponse("text/plain","UTF-8",200,"OK",
                        Collections.singletonMap("X-Content-Type-Options","nosniff"),new ByteArrayInputStream(out.toByteArray()));
                }
            }
        }catch(Exception ignored){}finally{if(con!=null)con.disconnect();}
        return new WebResourceResponse("text/plain","UTF-8",502,"Unavailable",null,new ByteArrayInputStream(new byte[0]));
    }
}
