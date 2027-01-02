package cn.starboard.deskplus;

import android.content.Intent;
import android.os.*;
import android.webkit.WebView;
import android.graphics.*;
import android.view.*;
import java.io.*;
import org.json.*;

final class CardReader {
    private final Screen activity;
    private final WebView web;
    private final int site;
    private final LiveProfile strip;
    private final Runnable changed;
    private final Badge badge;
    private final String script;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable tick=()->check(false);
    private boolean resumed,ready,checking,signedOut;
    private int serial;
    private boolean inThisVisit,actual;
    private long lastImage,loadedAt;
    private Runnable exit;
    private final Runnable deadline=()->finishPending();
    private final boolean picture;
    private String displayed="";
    CardReader(Screen owner,WebView webView,int provider,LiveProfile banner,Runnable onChange){
        activity=owner;web=webView;site=provider;strip=banner;changed=onChange;
        badge=Badge.load(owner.getIntent().getStringExtra("previousCard"));
        picture=site==0&&owner.getIntent().getBooleanExtra("picture32",false);
        String code="";
        try(BufferedReader r=new BufferedReader(new InputStreamReader(owner.getResources().openRawResource(R.raw.card_probe),"UTF-8"))){
            StringBuilder b=new StringBuilder();String line;
            while((line=r.readLine())!=null)b.append(line).append('\n');
            code=b.toString();
        }catch(Exception ignored){}
        script=code;resume();
    }
    void resume(){resumed=true;schedule(180);}
    void pause(){resumed=false;cancel();finishPending();}
    void cancel(){timer.removeCallbacks(tick);serial++;checking=false;}
    void loading(){
        cancel();ready=false;actual=false;
        if(!inThisVisit&&!"out".equals(badge.get("state")))badge.state("unknown",System.currentTimeMillis());
        if(strip!=null)strip.update(badge,"加载中",false);
    }
    void loaded(){
        if(!ready)loadedAt=SystemClock.uptimeMillis();
        ready=true;
        if(!Badge.allowed(site,web.getUrl())){
            if(strip!=null)strip.update(badge,"登录跳转",false);
            return;
        }
        schedule(125);
    }
    void failed(){
        cancel();ready=false;actual=false;inThisVisit=false;
        badge.state("error",System.currentTimeMillis());send();finishPending();
    }
    private void schedule(int ms){
        timer.removeCallbacks(tick);
        if(ready&&resumed&&!activity.isFinishing()&&Badge.allowed(site,web.getUrl()))timer.postDelayed(tick,ms);
    }
    Intent result(){
        return new Intent().putExtra("member",activity.getIntent().getStringExtra("id"))
                .putExtra("card",badge.values.toString()).putExtra("signedOut",signedOut);
    }
    String known(){return badge.account();}
    boolean remember(String hint){
        if(!resumed||!ready||site!=0||!Badge.allowed(site,web.getUrl())||"out".equals(badge.get("state")))return false;
        try{
            badge.apply(0,new JSONObject().put("state","unknown").put("hint",hint),System.currentTimeMillis());
            if(!hint.equals(badge.account()))return false;
            send();return true;
        }catch(Exception bad){return false;}
    }
    void lookup(float x,float y,boolean mail,java.util.function.Consumer<String> done){
        if(!ready||site!=0||!resumed||!Badge.allowed(site,web.getUrl())){done.accept("");return;}
        final String here=web.getUrl();int sx=web.getScrollX(),sy=web.getScrollY();
        String option=mail?"account":"name";
        String js=script+"(0,{pick:{x:"+x+",y:"+y+",field:'"+option+"'}})";
        web.evaluateJavascript(js,raw->{
            if(!resumed||!ready||!here.equals(web.getUrl())||sx!=web.getScrollX()||sy!=web.getScrollY()||activity.isFinishing())return;
            String value="";
            try{
                if(raw!=null&&raw.length()<256){
                    JSONObject row=new JSONObject(raw);Badge temp=new Badge();
                    temp.apply(0,row.put("state","unknown"),System.currentTimeMillis());
                    value=mail?temp.get("hint"):temp.get("name");
                }
            }catch(Exception ignored){}
            done.accept(value);
        });
    }
    private void send(){
        if(strip!=null)strip.update(badge,"",actual);
        changed.run();
    }
    void beforeExit(Runnable done){
        if(!resumed||!ready||!Badge.allowed(site,web.getUrl())){done.run();return;}
        exit=done;timer.postDelayed(deadline,480);check(false);
    }
    private void finishPending(){
        if(exit!=null){
            Runnable done=exit;exit=null;timer.removeCallbacks(deadline);done.run();
        }
    }
    private boolean valid(int token,String address){
        return resumed&&ready&&token==serial&&!activity.isFinishing()&&!activity.isDestroyed()&&
            address.equals(web.getUrl())&&Badge.allowed(site,address);
    }
    void check(boolean tapped){
        if(!resumed||activity.isFinishing()||activity.isDestroyed())return;
        if(!ready||script.isEmpty()||!Badge.allowed(site,web.getUrl())||!web.isShown()){
            if(ready&&!script.isEmpty()&&Badge.allowed(site,web.getUrl())&&!web.isShown())schedule(500);
            if(tapped)activity.pop("请等官网加载完成，登录跳转页不做同步");
            finishPending();return;
        }
        if(checking&&!tapped&&exit==null)return;
        final int op=++serial;checking=true;
        final String here=web.getUrl();
        final String call=script+"("+site+",{bounds:"+picture+",wasIn:"+(inThisVisit&&badge.recent(System.currentTimeMillis()))+"})";
        try{
            web.evaluateJavascript(call,raw->{
                if(op!=serial)return;
                checking=false;
                schedule(site==0?(SystemClock.uptimeMillis()-loadedAt<20000?1000:2000):4000);
                if(!valid(op,here)){finishPending();return;}
                try{
                    if(raw==null||raw.length()>30000||!raw.startsWith("{"))throw new JSONException("unavailable");
                    JSONObject obj=new JSONObject(raw);
                    long now=System.currentTimeMillis();
                    String state=obj.optString("state","");
                    if("out".equals(state)){signedOut=true;inThisVisit=false;lastImage=0;displayed="";}
                    if(obj.optBoolean("multi",false)){inThisVisit=false;lastImage=0;displayed="";}
                    actual="in".equals(state);
                    if(actual)inThisVisit=true;
                    String before=badge.account();
                    String image=obj.optString("avatar","");
                    if(!image.isEmpty()&&image.equals(displayed)&&!badge.get("avatar").isEmpty()
                       &&(obj.optString("hint","").isEmpty()||before.equals(obj.optString("hint")))
                       &&(obj.optString("agent","").isEmpty()||badge.get("agent").equals(obj.optString("agent")))
                       &&(obj.optString("name","").isEmpty()||badge.get("name").equals(obj.optString("name"))))obj.remove("avatar");
                    String note=badge.apply(site,obj,now);
                    if(!image.isEmpty()&&obj.has("avatar")&&!badge.get("avatar").isEmpty()){
                        displayed=image;badge.put("source","web",now);
                    }
                    if(!before.equals(badge.account()))lastImage=0;
                    if("1".equals(badge.get("multi"))){actual=false;inThisVisit=false;}
                    send();
                    if(tapped)activity.pop(note);
                    if("1".equals(badge.get("multi"))){finishPending();return;}
                    JSONArray box=obj.optJSONArray("box");
                    if(picture&&box!=null&&(lastImage==0||tapped||SystemClock.uptimeMillis()-lastImage>=8000)&&
                        !"out".equals(state)&&!"error".equals(state)&&capture(box,op,here))return;
                }catch(Exception ignored){
                    if(strip!=null)strip.update(badge,"页面未就绪",false);
                    if(tapped)activity.pop("页面未就绪，稍后会自动重试");
                }
                finishPending();
            });
        }catch(RuntimeException ignored){checking=false;schedule(1200);finishPending();}
    }
    // Only the already displayed image rectangle in this app, on explicit opt-in. Never copy the whole window.
    private boolean capture(JSONArray coords,int op,String here){
        if(!picture||coords.length()!=4||!web.hasWindowFocus()||!web.isAttachedToWindow())return false;
        try{
            int w=web.getWidth(),h=web.getHeight();
            if(w<=0||h<=0)return false;
            double x=coords.getDouble(0),y=coords.getDouble(1),r=coords.getDouble(2),b=coords.getDouble(3);
            if(!(x>=0&&y>=0&&x<r&&y<b&&r<=1&&b<=1))return false;
            Rect box=new Rect((int)Math.round(x*w),(int)Math.round(y*h),(int)Math.round(r*w),(int)Math.round(b*h));
            if(box.width()<activity.dp(13)||box.width()>activity.dp(156)||box.height()<activity.dp(13)||box.height()>activity.dp(156)
                    ||Math.abs(box.width()-box.height())>box.height()*0.28||box.width()>w*0.48||box.height()>h*0.45)return false;
            Rect area=new Rect();if(!web.getLocalVisibleRect(area)||!area.contains(box))return false;
            int[] at=new int[2];web.getLocationInWindow(at);box.offset(at[0],at[1]);
            final int scrollX=web.getScrollX(),scrollY=web.getScrollY();
            final Bitmap thumbnail=Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888);
            PixelCopy.request(activity.getWindow(),box,thumbnail,code->{
                try{
                    if(code==PixelCopy.SUCCESS&&valid(op,here)&&web.hasWindowFocus()&&web.getScrollX()==scrollX&&web.getScrollY()==scrollY
                        &&web.getWidth()==w&&web.getHeight()==h){
                        int center=thumbnail.getPixel(48,48);
                        boolean changes=false;
                        for(int px=16;px<81;px+=8)for(int py=16;py<81;py+=8)if(thumbnail.getPixel(px,py)!=center)changes=true;
                        if(changes){
                            String img=Badge.encode(thumbnail);
                            if(!img.isEmpty()){
                                long now=System.currentTimeMillis();lastImage=SystemClock.uptimeMillis();
                                badge.put("avatar",img,now);badge.put("source","window",now);displayed="";send();
                            }
                        }
                    }
                }finally{thumbnail.recycle();if(op==serial)finishPending();}
            },timer);
            return true;
        }catch(Exception bad){return false;}
    }
}
