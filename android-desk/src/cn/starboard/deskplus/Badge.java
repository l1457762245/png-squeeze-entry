package cn.starboard.deskplus;

import android.content.*;
import android.graphics.*;
import android.net.*;
import android.util.Base64;
import org.json.*;
import java.io.*;

final class Badge {
    static final long FRESH=120000;
    static boolean allowed(int site,String url){
        if(site<0||site>=Sites.NAMES.length)return false;
        String h=Sites.host(url);
        switch(site){
            case 0:return h.equals("muse.ai")||h.equals("www.muse.ai")||h.equals("app.muse.ai");
            case 1:return h.equals("chatgpt.com")||h.equals("www.chatgpt.com");
            case 2:return h.equals("www.doubao.com")||h.equals("doubao.com");
            case 3:return h.equals("chat.deepseek.com");
            case 4:return h.equals("claude.ai");
        }
        return false;
    }
    static boolean disconnected(Context ctx){
        try {
            ConnectivityManager cm=ctx.getSystemService(ConnectivityManager.class);
            if(cm==null)return false;
            return cm.getActiveNetwork()==null;
        }catch(RuntimeException e){return false;}
    }
    JSONObject values;
    Badge(){values=new JSONObject();}
    Badge(JSONObject from){values=from==null?new JSONObject():from;}
    static Badge load(String s){
        try{if(s!=null&&s.length()<=30000)return new Badge(new JSONObject(s));}catch(JSONException ignored){}
        return new Badge();
    }
    String get(String k){return values.optString(k,"");}
    long at(String k){return values.optLong(k+"At",0);}
    boolean recent(long now){
        long age=now-at("state");
        return "in".equals(get("state"))&&age>=0&&age<FRESH;
    }
    String status(long now,boolean offline){
        if(offline)return "网络断开";
        if("out".equals(get("state")))return "需登录";
        if("error".equals(get("state")))return "连接失败";
        return recent(now)?"在线":"待确认";
    }
    void put(String key,String value,long now){
        try{values.put(key,value).put(key+"At",now);}catch(JSONException ignored){}
    }
    void state(String next,long now){
        if("out".equals(next))values=new JSONObject();
        put("state",next,now);
    }
    String account(){
        if(!get("hint").isEmpty())return get("hint");
        return !get("user").isEmpty()?get("user"):get("agent");
    }
    boolean hasUsage(){return !get("used").isEmpty()||!get("extra").isEmpty()||!get("video").isEmpty()||!get("reset").isEmpty();}
    // Only accept a small fixed schema from the foreground browser. Never retain unrecognised fields.
    String apply(int site,JSONObject signal,long now){
        String s=signal.optString("state","");
        if("out".equals(s)){state("out",now);return "需登录";}
        if("error".equals(s)){state("error",now);return "网络未连接";}
        if(site==0&&signal.optBoolean("multi",false)){
            state("unknown",now);put("multi","1",now);return "识别到多个账号，请打开当前账号的个人资料";
        }
        boolean online="in".equals(s);
        if("1".equals(get("multi"))){
            if(!signal.optString("hint","").matches("[a-z0-9.+_-]{1,3}[*]{3}[a-z0-9.+_-]{0,2}@[a-z0-9.-]{1,64}[.][a-z]{2,15}"))
                return "请先展开当前账号的邮箱资料";
            values.remove("multi");values.remove("multiAt");
        }
        if(!online&&!"unknown".equals(s))return "未确认登录";
        boolean partial=signal.has("agent")||signal.has("hint")||signal.has("name")||signal.has("avatar")||signal.has("user")||signal.has("used")||
                signal.has("extra")||signal.has("reset")||signal.has("video")||signal.has("box");
        if(!online&&!partial){
            if(!recent(now)&&!"out".equals(get("state")))state("unknown",now);
            return recent(now)?"已保留最近登录记录":"未确认登录";
        }
        String hint=signal.optString("hint","");
        boolean goodHint=site==0&&hint.matches("[a-z0-9.+_-]{1,3}[*]{3}[a-z0-9.+_-]{0,2}@[a-z0-9.-]{1,64}[.][a-z]{2,15}");
        if(goodHint&&!get("hint").isEmpty()&&!get("hint").equals(hint))values=new JSONObject();
        String agent=signal.optString("agent","");
        boolean goodAgent=site==0&&agent.matches("[a-z0-9.+_-]{1,3}[*]{3}[a-z0-9.+_-]{0,2}@muse[.]ai");
        if(goodAgent&&!get("agent").isEmpty()&&!get("agent").equals(agent))values=new JSONObject();
        String user=signal.optString("user","").trim();
        boolean goodUser=site==0&&user.matches("@?[\\p{L}\\p{N} _·.\\-]{1,32}")&&!user.matches(".*\\d{5}.*");
        if(goodUser&&!get("user").isEmpty()&&!get("user").equals(user)&&!goodHint)values=new JSONObject();
        String name=signal.optString("name","").trim();
        if(site==0&&name.matches("[\\p{L}\\p{N} _·.\\-]{1,32}")&&!name.matches(".*[0-9]{5}.*")){
            if(!get("name").isEmpty()&&!get("name").equals(name))values=new JSONObject();
            put("name",name,now);
        }
        if(goodHint)put("hint",hint,now);
        if(goodAgent)put("agent",agent,now);
        if(goodUser)put("user",user,now);
        if(online)state("in",now);
        else if(!recent(now))state("unknown",now);
        if(site!=0)return "已确认登录";
        StringBuilder got=new StringBuilder();
        if(goodUser||goodHint)got.append(" 账号");if(goodAgent)got.append(" Muse 邮箱");
        double used=signal.optDouble("used",-1);
        if(used>=0&&used<=100){
            double pct=Math.round(used*100)/100.0;
            put("used",pct==(int)pct?Integer.toString((int)pct):Double.toString(pct),now);
            got.append(" 用量");
        }
        String video=signal.optString("video","");
        if(video.matches("[0-9]{1,6}")){put("video",video,now);got.append(" 视频");}
        String extra=signal.optString("extra","");
        if(extra.matches("[0-9]{1,15}(?:\\.[0-9]{1,6})?[亿万KMB]?")){put("extra",extra,now);got.append(" 词元");}
        String reset=signal.optString("reset","");
        if(reset.matches("[0-9年月日 A-Za-z.,:\\-]{3,25}")&&reset.matches(".*[0-9].*")){put("reset",reset,now);got.append(" 重置时间");}
        String image=signal.optString("avatar","");
        if(!image.isEmpty()&&image.length()<23000){
            if(!image.equals(get("avatar"))){
                Bitmap b=decode(image);
                if(b!=null&&b.getWidth()==96&&b.getHeight()==96){
                    String safe=encode(b);if(!safe.isEmpty())put("avatar",safe,now);
                }
            }
        }
        if(!get("avatar").isEmpty()&&at("avatar")==now)got.append(" 头像");
        return got.length()==0?(online?"已确认登录，当前未见额度":"未确认登录"):"已同步"+got;
    }
    static Bitmap decode(String b64){
        if(b64==null||b64.length()<4||b64.length()>24000||!b64.startsWith("/9j/"))return null;
        try{
            byte[] bytes=Base64.decode(b64,Base64.NO_WRAP);
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            if(opts.outWidth<=0||opts.outHeight<=0||opts.outWidth>128||opts.outHeight>128||!"image/jpeg".equals(opts.outMimeType))return null;
            return BitmapFactory.decodeByteArray(bytes,0,bytes.length);
        }catch(Exception bad){return null;}
    }
    static String encode(Bitmap image){
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        if(!image.compress(Bitmap.CompressFormat.JPEG,84,buf)||buf.size()>17500)return "";
        return Base64.encodeToString(buf.toByteArray(),Base64.NO_WRAP);
    }
    static String pick(Context ctx,Uri uri){
        if(uri==null||!"content".equals(uri.getScheme()))return "";
        try{
            ImageDecoder.Source src=ImageDecoder.createSource(ctx.getContentResolver(),uri);
            Bitmap pic=ImageDecoder.decodeBitmap(src,(decoder,info,input)->{
                int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                if(w<=0||h<=0||w>20000||h>20000)throw new IllegalArgumentException();
                float k=Math.min(1f,480f/Math.max(w,h));
                decoder.setTargetSize(Math.max(1,Math.round(w*k)),Math.max(1,Math.round(h*k)));
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            return encode(android.media.ThumbnailUtils.extractThumbnail(pic,112,112));
        }catch(Exception bad){return "";}
    }
}
