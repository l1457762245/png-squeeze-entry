package cn.starboard.deskplus;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import android.graphics.*;
import android.util.Base64;
import org.json.*;
import java.util.*;
import java.io.*;
import cn.starboard.deskplus.DeskData.Member;

// Compiled only in the disposable test manifest. No Internet permission and no user data.
public final class CardCheck extends Screen {
    private WebView web;
    private String probe;
    private LiveProfile banner;
    private CardReader reader;
    private int stage;
    private long changedAt;
    private String sample;
    private static void want(boolean ok,String name){if(!ok)throw new AssertionError(name);}
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);setup();
        try{
            StringBuilder text=new StringBuilder();
            try(BufferedReader r=new BufferedReader(new InputStreamReader(getResources().openRawResource(R.raw.card_probe),"UTF-8"))){
                String line;while((line=r.readLine())!=null)text.append(line).append('\n');
            }
            probe=text.toString()+"(0)";
            getIntent().putExtra("picture32",true);
            banner=new LiveProfile(this);root.addView(banner.view,lp(M,W));
            web=new WebView(this);root.addView(web,stretch());
            web.getSettings().setJavaScriptEnabled(true);
            web.getSettings().setBlockNetworkLoads(true);
            reader=new CardReader(this,web,0,banner,this::signal);
            web.setWebViewClient(new WebViewClient(){
                @Override public void onPageFinished(WebView view,String url){
                    android.util.Log.i("CardCheck","offline page ready, first party="+Badge.allowed(0,view.getUrl())+" shown="+view.isShown());
                    reader.loaded();
                }
            });
            sample="<meta name=viewport content='width=device-width'><header><button aria-label='Profile menu'>Sample</button>"
                +"<span data-testid='muse-name'>松果</span><img alt='Muse avatar' src='data:image/svg+xml,%3Csvg xmlns=%22http://www.w3.org/2000/svg%22 width=%2216%22 height=%2216%22%3E%3Ccircle cx=%228%22 cy=%228%22 r=%228%22 fill=%22blue%22/%3E%3C/svg%3E'></header>"
                +"<section><h2>本周用量</h2>本周已用 31% · 额外词元 450 · 视频剩余 0 次 · 1月3日重置</section>";
            web.loadDataWithBaseURL("https://app.muse.ai/","<meta name=viewport content='width=device-width,initial-scale=1'><header><button>Sign in</button></header>","text/html","UTF-8","https://app.muse.ai/");
            web.postDelayed(()->{
                if(stage>=6)return;
                android.util.Log.i("CardCheck","synthetic focus="+web.hasWindowFocus()+" url trusted="+Badge.allowed(0,web.getUrl())+" visible="+web.isShown());
                web.evaluateJavascript(probe,raw->android.util.Log.i("CardCheck","fixture response size="+(raw==null?0:raw.length())));
            },5400);
            web.postDelayed(()->{if(stage<6)fail(new AssertionError("session transition timeout at "+stage));},8700);
        }catch(Throwable x){fail(x);}
    }
    private void replace(String fragment){
        web.evaluateJavascript("document.body.innerHTML="+JSONObject.quote(fragment),null);
    }
    private static boolean textShown(View item,String text){
        if(item instanceof TextView&&text.contentEquals(((TextView)item).getText()))return true;
        if(item instanceof ViewGroup)for(int k=0;k<((ViewGroup)item).getChildCount();k++)if(textShown(((ViewGroup)item).getChildAt(k),text))return true;
        return false;
    }
    private void signal(){
        try{
            Badge b=Badge.load(reader.result().getStringExtra("card"));
            android.util.Log.i("CardCheck","fixture step "+stage+" state="+b.get("state")+" avatar="+!b.get("avatar").isEmpty());
            if(stage==0&&"out".equals(b.get("state"))){
                stage=1;changedAt=SystemClock.uptimeMillis();
                replace("<header><div role='button' aria-label='我的账号'><div style='width:50px;height:50px;background-image:linear-gradient(90deg,red,blue)' role='img' aria-label='Your profile picture'></div><span data-testid='account-email'>river31@example.test</span><span data-testid='muse-email'>orbit44@muse.ai</span></div></header>");
            }else if(stage==1&&"in".equals(b.get("state"))){
                want("riv***31@example.test".equals(b.account()),"foreground masked account");
                want(textShown(banner.view,"在线")&&textShown(banner.view,b.account()),"native top banner");
                want("orb***44@muse.ai".equals(b.get("agent")),"masked separate agent");
                want(Badge.allowed(0,"https://app.muse.ai/")&&!Badge.allowed(0,"https://nested.app.muse.ai/")&&!Badge.allowed(0,"https://app.muse.ai:9443/"),"app host");
                android.util.Log.i("CardCheck","PASS app host and distinct masked login and agent mailboxes");
                long wait=SystemClock.uptimeMillis()-changedAt;
                want(wait<3500,"SPA sign-in delay");
                android.util.Log.i("CardCheck","PASS sign-in without reload and visible identity banner after "+wait+" ms");
                stage=2;
            }
            if(stage==2&&!"".equals(b.get("avatar"))){
                want("window".equals(b.get("source")),"bounded thumbnail");
                Bitmap pic=Badge.decode(b.get("avatar"));want(pic!=null&&pic.getWidth()==96&&Color.red(pic.getPixel(20,48))>Color.blue(pic.getPixel(20,48)),"thumbnail matches synthetic image");
                android.util.Log.i("CardCheck","PASS opted-in image region from local test window");
                stage=3;
                replace("<div role='dialog'><h2>设置</h2><span>本周已用 44%</span><span>视频剩余 6 次</span></div>");
            }else if(stage==3&&"6".equals(b.get("video"))){
                want("44".equals(b.get("used"))&&b.recent(System.currentTimeMillis())&&!b.account().isEmpty(),"partial panel preserved sign-in");
                stage=4;
                replace("<header><div role='button' aria-label='我的账号'><span>river32@example.test</span></div></header>");
            }else if(stage==4&&"riv***32@example.test".equals(b.account())){
                want(!b.hasUsage()&&b.get("avatar").isEmpty()&&b.get("agent").isEmpty(),"stale quota and image removed after switch");
                stage=5;replace("<header><button>登录</button></header>");
                web.postDelayed(()->reader.beforeExit(()->{
                    try{
                        Badge last=Badge.load(reader.result().getStringExtra("card"));
                        want("out".equals(last.get("state"))&&last.account().isEmpty()&&!last.hasUsage(),"final sample before returning to list");
                        stage=6;reader.pause();
                        android.util.Log.i("CardCheck","PASS partial view, account switch and last-moment logout");
                        replace(sample);
                        web.postDelayed(()->web.evaluateJavascript(probe,raw->{
                            try{test(new JSONObject(raw));}catch(Throwable x){fail(x);}
                        }),500);
                    }catch(Throwable bad){fail(bad);}
                }),80);
            }
        }catch(Throwable bad){fail(bad);}
    }
    private void fail(Throwable x){
        stage=99;if(reader!=null)reader.pause();android.util.Log.e("CardCheck","Card assertions",x);root.removeAllViews();
        root.addView(label("FAILED "+x.getClass().getSimpleName()+" "+x.getMessage(),13,WARN,false));
    }
    private void test(JSONObject raw)throws Exception{
        want(Badge.allowed(0,"https://muse.ai/")&&!Badge.allowed(0,"http://muse.ai/")&&!Badge.allowed(0,"https://muse.ai:4430/")&&!Badge.allowed(0,"https://muse.ai.example.test/")&&!Badge.allowed(1,"https://muse.ai/"),"origin");
        long time=System.currentTimeMillis();
        Badge badge=new Badge();
        badge.apply(0,raw,time);
        android.util.Log.i("CardCheck","Offline fixture only: "+badge.get("state")+" "+badge.get("name")+" "+badge.get("used")+" "+badge.get("extra")+" "+badge.get("video")+" "+badge.get("reset"));
        want("松果".equals(badge.get("name"))&&"31".equals(badge.get("used"))&&"450".equals(badge.get("extra"))&&"0".equals(badge.get("video"))&&"1月3日".equals(badge.get("reset")),"WebView fields");
        want(Badge.decode(badge.get("avatar"))!=null,"WebView thumbnail");
        want(badge.recent(time)&&!badge.recent(time-1)&&!badge.recent(time+120000)&&"待确认".equals(badge.status(time+120000,false))&&"网络断开".equals(badge.status(time,true)),"freshness");
        Badge choice=Badge.load(badge.values.toString());
        choice.apply(0,new JSONObject().put("state","unknown").put("multi",true),time+1);
        choice.apply(0,new JSONObject().put("state","in").put("used",98),time+2);
        want(!choice.recent(time+3)&&"31".equals(choice.get("used")),"ambiguous choice must suspend updates");
        choice.apply(0,new JSONObject().put("state","in").put("hint","riv***31@example.test").put("used",13),time+4);
        want(choice.recent(time+5)&&"13".equals(choice.get("used"))&&choice.get("multi").isEmpty(),"confirmed choice resumes updates");
        Badge copy=Badge.load(badge.values.toString());copy.apply(0,new JSONObject().put("state","out"),time+1);
        want("需登录".equals(copy.status(time,false))&&copy.get("avatar").isEmpty()&&copy.get("used").isEmpty()&&copy.get("video").isEmpty()&&copy.get("name").isEmpty(),"logout");
        Badge bad=new Badge();bad.apply(0,new JSONObject().put("state","in").put("used",120).put("video",-1).put("name","not@email.invalid").put("avatar","xxx").put("extra","null").put("reset","code").put("unrelated","ignored"),time);
        want(bad.values.length()==2,"strict format");
        DeskData db=new DeskData(this);
        Member main=null;for(Member m:db.members)if(m.site==0)main=m;
        want(main!=null,"pre-existing slot");
        main.alias="";main.badge=new Badge();
        for(int i=2;i<=7;i++){Member m=db.add(0,db.defaultName(0),"");want(m.number==i,"number "+i);}
        String stable=main.id;
        org.json.JSONArray old=new JSONArray();
        for(Member m:db.members){
            JSONArray row=m.pack();while(row.length()>12)row.remove(12);old.put(row);
        }
        db.sp.edit().putString("roster",old.toString()).commit();
        db=new DeskData(this);main=db.get(stable);
        HashSet<String> nums=new HashSet<>();
        for(Member m:db.members)if(m.site==0)nums.add(m.heading());
        want(nums.size()==7&&nums.contains("Muse 01")&&nums.contains("Muse 07"),"migration");
        main.badge=badge;want("松果".equals(main.heading()),"web name");
        main.alias="星河";main.opened=time;
        want("星河".equals(main.heading()),"local override");main.alias="";
        Member two=null;for(Member m:db.members)if(m.site==0&&m.number==2)two=m;
        two.alias="松果";two.badge=copy;
        want(!two.tag().equals(main.tag())&&two.heading().equals(main.heading())&&two.value("video").isEmpty(),"namesake");
        Collections.reverse(db.members);db.save();db=new DeskData(this);main=db.get(stable);
        want(main.number==1&&main.slot==4&&"松果".equals(main.heading())&&"0".equals(main.value("video")),"slot and field persistence");
        Member check=new Member(new JSONArray(main.pack().toString()));
        check.saveNotes(-1,"","","8",time+100);want("8".equals(check.value("video"))&&check.manual("video"),"manual overlay");
        check.badge.apply(0,new JSONObject().put("state","in").put("video",2),time+200);
        want("2".equals(check.value("video"))&&!check.manual("video")&&check.when("used")==time,"partial updates");
        want(!check.manual("used")&&!check.manual("extra")&&!check.manual("reset")&&check.when("extra")==time&&check.when("reset")==time,"unrelated notes must not refresh website fields");
        want("0".equals(main.value("video")),"separate copies");
        check.saveNotes(40,"","900","4",time+300);
        check.badge.apply(0,new JSONObject().put("state","in").put("used",60),time+400);
        check.saveNotes(40,"","900","1",time+500);
        check=new Member(new JSONArray(check.pack().toString()));
        want("60".equals(check.value("used"))&&check.when("used")==time+400&&!check.manual("used")&&check.when("video")==time+500&&check.when("extra")==time+300,"editing a video count must not resurface old notes");
        check.restoreBadge(copy);
        want(check.hideOldNotes&&check.value("video").isEmpty(),"logout clear");
        Badge a1=Badge.load(badge.values.toString());a1.put("hint","abc***01@example.test",time);
        Badge a2=Badge.load(a1.values.toString());
        a2.apply(0,new JSONObject().put("state","in").put("hint","abc***02@example.test"),time+1000);
        check.badge=a1;check.alias="A";check.restoreBadge(a2);
        want("abc***02@example.test".equals(check.hint())&&check.hideIdentity&&check.value("video").isEmpty()&&check.photoData().isEmpty()&&!check.heading().equals("A"),"account switch");
        root.removeAllViews();web.destroy();
        ScrollView list=new ScrollView(this);LinearLayout grid=stack();pad(grid,12,10,12,10);list.addView(grid);root.addView(list,stretch());
        grid.addView(label("PASS 7 slots / 3.4",14,INK,true));gap(grid,6);
        for(int i=1;i<=7;i++)for(Member m:db.members)if(m.site==0&&m.number==i){
            AccountTile card=new AccountTile(this,m,true,false,false,()->{},()->{},()->{},()->{});
            grid.addView(card.root,lp(M,W));gap(grid,8);
        }
        checkAdmin();
        grid.post(()->{
            try{
                int[] texts={0};
                checkVisible(grid,texts);want(texts[0]>10,"layout checks");
                android.util.Log.i("CardCheck","PASS 7 slots migration, duplicate names, display, logout, recency, origin, network, overrides, WebView and avatar");
            }catch(Throwable x){fail(x);}
        });
    }
    private void checkAdmin()throws Exception{
        String fake=UUID.randomUUID().toString().replace("-","").substring(0,20).toUpperCase(Locale.ROOT);
        String secret=UUID.randomUUID().toString().replace("-","").substring(0,10).toUpperCase(Locale.ROOT);
        for(String state:new String[]{"未激活","已激活","已撤销","已过期"})for(boolean visible:new boolean[]{true,false}){
            JSONObject row=new JSONObject().put("code",fake).put("password",secret).put("archived",true).put("status",state).put("cap",50).put("used",12);
            LinearLayout tile=Grants.tile(this,row,visible,()->{},()->{},()->{});
            int width=dp(296);
            tile.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
            tile.layout(0,0,width,tile.getMeasuredHeight());
            TextView code=null,pass=null;
            for(int i=0;i<tile.getChildCount();i++){
                View v=tile.getChildAt(i);
                if(!(v instanceof TextView))continue;
                String label=((TextView)v).getText().toString();
                if(label.startsWith("密钥 "))code=(TextView)v;
                if(label.startsWith("密码 "))pass=(TextView)v;
            }
            want(code!=null&&pass!=null,"both labels");
            want(code.getText().toString().endsWith(fake)&&code.getLayout()!=null&&code.getLayout().getEllipsisCount(0)==0,"license text");
            want(pass.getText().toString().contains(secret)==visible&&pass.getLayout()!=null&&pass.getLayout().getEllipsisCount(0)==0,"secret visibility");
            want(tile.getMeasuredHeight()<dp(175),"record height");
            want(((TextView)((ViewGroup)tile.getChildAt(0)).getChildAt(0)).getText().toString().equals(state),"state");
        }
        android.util.Log.i("CardCheck","PASS compact admin records at 320dp screen width, four states, full pair, hide and height");
    }
    private void checkVisible(View v,int[] seen){
        if(v instanceof TextView){
            TextView t=(TextView)v;String s=t.getText().toString();
            if(Arrays.asList("松果","在线","需登录","待确认","Muse 01","Muse 02","视频 余 0 次","本周已用 31%","额外 450 词元","1月3日 重置").contains(s)){
                want(t.getWidth()>0&&t.getLayout()!=null&&t.getLayout().getEllipsisCount(0)==0,"clipped "+s);seen[0]++;
            }
        }
        if(v instanceof ViewGroup){
            ViewGroup box=(ViewGroup)v;for(int i=0;i<box.getChildCount();i++)checkVisible(box.getChildAt(i),seen);
        }
    }
}
