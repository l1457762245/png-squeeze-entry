package cn.starboard.deskplus;

import android.content.Intent;
import android.os.*;
import android.webkit.WebView;
import java.io.*;
import org.json.JSONObject;

final class CardReader {
    private final Browser activity;
    private final WebView web;
    private final int site;
    private final Badge badge;
    private final String script;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final Runnable tick=()->check(false);
    private boolean resumed,ready,checking;
    private int serial;
    private boolean signedOut;
    CardReader(Browser owner, WebView webView,int provider){
        activity=owner;web=webView;site=provider;
        badge=Badge.load(owner.getIntent().getStringExtra("previousCard"));
        String code="";
        try(BufferedReader r=new BufferedReader(new InputStreamReader(owner.getResources().openRawResource(R.raw.card_probe),"UTF-8"))){
            StringBuilder b=new StringBuilder();String line;
            while((line=r.readLine())!=null)b.append(line).append('\n');
            code=b.toString()+"("+site+")";
        }catch(Exception ignored){}
        script=code;
        resume();
    }
    void resume(){resumed=true;schedule(450);}
    void pause(){resumed=false;cancel();}
    void cancel(){timer.removeCallbacks(tick);serial++;checking=false;}
    void loading(){
        cancel();ready=false;
        if(!"out".equals(badge.get("state")))badge.state("unknown",System.currentTimeMillis());
        send();
    }
    void loaded(){
        ready=true;schedule(400);
    }
    void failed(){
        cancel();ready=false;badge.state("error",System.currentTimeMillis());send();
    }
    private void schedule(int ms){
        timer.removeCallbacks(tick);
        if(ready&&resumed&&!activity.isFinishing()&&Badge.allowed(site,web.getUrl()))timer.postDelayed(tick,ms);
    }
    Intent result(){
        return new Intent().putExtra("member",activity.getIntent().getStringExtra("id"))
                .putExtra("card",badge.values.toString()).putExtra("signedOut",signedOut);
    }
    private void send(){activity.setResult(android.app.Activity.RESULT_OK,result());}
    private void hint(String s){
        if(site==0 && (s.contains("未见额度")||s.contains("未确认")))
            activity.info(s,"在 Muse 里打开菜单 → 设置，让用量出现在屏幕上，再点「同步」。视频次数要在官网显示剩余次数的页面同步。识别不到时，可返回点头像补充名字与头像，点用量区手动记录。");
        else activity.pop(s);
    }
    void check(boolean tapped){
        if(!resumed||activity.isFinishing()||activity.isDestroyed())return;
        if(!ready||script.isEmpty()||!Badge.allowed(site,web.getUrl())){
            if(tapped)activity.pop("请等官网加载完成，登录跳转页不做同步");
            return;
        }
        if(checking&&!tapped)return;
        final int op=++serial;checking=true;
        final String here=web.getUrl();
        try{
            web.evaluateJavascript(script,raw->{
                if(!resumed||op!=serial||activity.isFinishing()||activity.isDestroyed())return;
                checking=false;schedule(5000);
                if(!here.equals(web.getUrl())||!Badge.allowed(site,web.getUrl()))return;
                String note="未确认登录";
                try{
                    if(raw!=null && raw.length()<=26000 && raw.startsWith("{")){
                        JSONObject obj=new JSONObject(raw);
                        if("out".equals(obj.optString("state")))signedOut=true;
                        note=badge.apply(site,obj,System.currentTimeMillis());send();
                    }
                }catch(Exception ignored){}
                if(tapped)hint(note);
            });
        }catch(RuntimeException ignored){checking=false;if(tapped)activity.pop("页面暂时无法读取");}
    }
}
