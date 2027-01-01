package cn.starboard.deskplus;

import android.content.Context;
import android.provider.Settings;
import android.util.AtomicFile;
import java.io.*;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class Auth {
    static final String HOST="https://aidesk-pass-9825.leapingeagle4.chatgpt.site";
    static final class Failure extends Exception {
        final int status;
        Failure(String s,int c){super(s);status=c;}
    }
    static String device(Context c)throws Exception{
        String raw=Settings.Secure.getString(c.getContentResolver(),Settings.Secure.ANDROID_ID);
        if(raw==null||raw.isEmpty())throw new IOException();
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(("Desk3|"+raw).getBytes(StandardCharsets.UTF_8));
        StringBuilder id=new StringBuilder();
        for(byte b:digest)id.append(String.format(Locale.ROOT,"%02x",b&255));
        return id.toString();
    }
    static JSONObject body(Object... kv){
        JSONObject o=new JSONObject();
        try{for(int i=0;i<kv.length;i+=2)o.put((String)kv[i],kv[i+1]);}catch(JSONException e){throw new IllegalArgumentException(e);}
        return o;
    }
    static JSONObject call(String path,String bearer,JSONObject data)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(HOST+"/api/"+path).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(15000);
            c.setRequestMethod("POST");c.setUseCaches(false);c.setDoOutput(true);
            c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Accept","application/json");
            if(!bearer.isEmpty())c.setRequestProperty("Authorization","Bearer "+bearer);
            byte[] request=data.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(request.length);
            try(OutputStream out=c.getOutputStream()){out.write(request);}
            int code=c.getResponseCode();
            try(InputStream in=code==200?c.getInputStream():c.getErrorStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                if(in==null)throw new IOException();
                int n;byte[] b=new byte[4096];
                while((n=in.read(b))!=-1){bytes.write(b,0,n);if(bytes.size()>131072)throw new IOException();}
                JSONObject answer=new JSONObject(bytes.toString("UTF-8"));
                if(code!=200)throw new Failure(answer.optString("error","请稍后重试"),code);
                return answer;
            }
        }finally{c.disconnect();}
    }
    static String error(Exception e){return e instanceof Failure?e.getMessage():"连接授权服务失败，请检查网络后重试";}
    static AtomicFile file(Context ctx){return new AtomicFile(new File(ctx.getNoBackupFilesDir(),"session3.json"));}
    static synchronized String load(Context ctx){
        try{return new JSONObject(new String(file(ctx).readFully(),StandardCharsets.UTF_8)).getString("token");}
        catch(Exception e){return "";}
    }
    static synchronized void save(Context ctx,JSONObject data)throws Exception{
        String token=data.getString("token");if(!token.matches("[0-9a-f]{64}"))throw new IOException();
        AtomicFile f=file(ctx);FileOutputStream s=f.startWrite();
        try{s.write(body("token",token).toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(s);}
        catch(IOException e){f.failWrite(s);throw e;}
    }
    static String validate(Context c,String secret){
        if(secret.isEmpty())return "请先激活工作台";
        try{return call("verify",secret,body("device",device(c))).getBoolean("ok")?"":"请重新激活";}
        catch(Exception e){return error(e);}
    }
}
