package cn.starboard.deskplus;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;

public abstract class Browser extends Screen {
    // These fields are process local. Android registers every slot in a separate process.
    private static String bound;
    private static int living;
    private int site;
    private WebView web;
    private CardReader reader;
    private LiveProfile banner;
    private TextView domain,notice,webName;
    private String typedName,selectedPhoto,photoAccount;
    private boolean selecting;
    private TextView pickButton;
    private ProgressBar progress;
    private ValueCallback<Uri[]> pick;
    private boolean hasError,leaving;
    private static final int PICK=614;
    private final Handler authorizationTimer=new Handler(Looper.getMainLooper());
    private boolean active,checking,initialized;
    private int generation;
    private final Runnable poll=()->verifyAccess();
    private void verifyAccess(){
        if(!active||checking||isFinishing())return;
        checking=true;int g=++generation;
        new Thread(()->{
            String error=Auth.validate(this,Auth.load(this));
            runOnUiThread(()->{
                if(g!=generation||isFinishing()||isDestroyed())return;
                checking=false;
                if(!active)return;
                if(!error.isEmpty()){pop(error);closePage();return;}
                if(!initialized){initialized=true;startAuthorized();}else if(reader!=null)reader.resume();
                authorizationTimer.removeCallbacks(poll);authorizationTimer.postDelayed(poll,60000);
            });
        }).start();
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);living++;setup();
        TextView pending=label("正在验证授权…",16,INK,true);pad(pending,20,24,20,24);root.addView(pending);
    }
    private void startAuthorized(){
        Intent req=getIntent();
        site=req.getIntExtra("site",-1);String id=req.getStringExtra("id");int slot=req.getIntExtra("slot",-1);
        if(site<0||site>=Sites.HOME.length||id==null||!id.matches("[a-f0-9]{32}")||
           !getClass().getSimpleName().equals("P"+slot)||
           !Application.getProcessName().equals(getPackageName()+":p"+slot)) {finish();return;}
        if(Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(false);
        try{
            if(bound==null){
                WebView.setDataDirectorySuffix("desk_"+id);
                bound=id;
            }
            if(!id.equals(bound)){
                pop("上个账号正在关闭，请稍候重试");finish();return;
            }
            setup();toolbar(req);
            if(site==0&&req.getBooleanExtra("cardRead",false)){
                banner=new LiveProfile(this);root.addView(banner.view,lp(M,W));
            }
            web=new WebView(this);
            root.addView(web,stretch());
            configure();
            if(req.getBooleanExtra("cardRead",false))reader=new CardReader(this,web,site,banner,this::saveSignals);
            web.loadUrl(Sites.HOME[site]);
        } catch(RuntimeException|LinkageError e) {
            new AlertDialog.Builder(this).setTitle("未能启动独立网页")
              .setMessage("请检查手机的 Android System WebView 是否可用并更新。为了避免串号，已停止加载。")
              .setPositiveButton("返回",(d,k)->finish()).setCancelable(false).show();
        }
    }

    private void toolbar(Intent req){
        LinearLayout top=row();pad(top,7,4,6,4);top.setBackgroundColor(WHITE);
        TextView swap=button("‹  切换",ACCENT,MINT,v->returnToList());pad(swap,10,0,10,0);
        top.addView(swap,lp(W,42));sep(top,10);
        LinearLayout name=stack();
        webName=line(req.getStringExtra("title"),16,INK,true);name.addView(webName,lp(M,W));gap(name,3);
        name.setOnClickListener(v->setLocalName());name.setContentDescription("设置当前 AI 名字");name.setFocusable(true);
        domain=line(Sites.host(Sites.HOME[site]),12,MUTED,false);domain.setEllipsize(android.text.TextUtils.TruncateAt.START);
        name.addView(domain,lp(M,W));top.addView(name,flex());
        if(req.getBooleanExtra("cardRead",false)){
            TextView check=link("同步",v->{if(reader!=null)reader.check(true);});
            pad(check,8,0,8,0);top.addView(check);
        }
        if(site==0&&req.getBooleanExtra("cardRead",false)){
            pickButton=link("选取",v->{if(selecting)stopPick();else chooseField();});pad(pickButton,7,0,7,0);top.addView(pickButton);
        }else{
        TextView refresh=link("刷新",v->{if(web!=null){if(hasError)home();else web.reload();}});
        pad(refresh,7,0,7,0);top.addView(refresh);}
        TextView more=link("⋮",v->menu());more.setTextSize(23);more.setContentDescription("网页选项");pad(more,0,0,0,0);
        top.addView(more,lp(40,46));root.addView(top,lp(M,W));
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);root.addView(progress,lp(M,3));
        notice=label("",13,ACCENT,false);pad(notice,15,10,15,10);notice.setBackgroundColor(MINT);
        notice.setOnClickListener(v->notice.setVisibility(View.GONE));
        notice.setVisibility(View.GONE);root.addView(notice,lp(M,W));
        if(req.getBooleanExtra("paste",false))message("指令已复制，长按输入框粘贴并发送。点此收起。",false);
    }
    private Intent returned(){
        Intent i=reader==null?new Intent().putExtra("member",getIntent().getStringExtra("id")):reader.result();
        boolean signedOut=false;
        if(i.hasExtra("card"))signedOut="out".equals(Badge.load(i.getStringExtra("card")).get("state"));
        if(typedName!=null&&!signedOut)i.putExtra("typedName",typedName);
        if(selectedPhoto!=null&&reader!=null&&!signedOut&&(photoAccount.isEmpty()||photoAccount.equals(reader.known())))i.putExtra("pickedPhoto",selectedPhoto);
        return i;
    }
    void saveSignals(){
        setResult(RESULT_OK,returned());
    }
    private void chooseField(){
        if(reader==null||web==null||!Badge.allowed(site,web.getUrl())||hasError){pop("请先回到 Muse 官网的个人菜单");return;}
        new AlertDialog.Builder(this).setTitle("从当前网页选取").setItems(new String[]{"点选头像","点选账号邮箱（自动打码）","点选 AI 名字","直接输入 AI 名字"},(d,i)->{
            if(i==3)setLocalName();else startPick(i,42);
        }).show();
    }
    private void stopPick(){
        if(!selecting)return;
        selecting=false;if(web!=null)web.setOnTouchListener(null);if(pickButton!=null)pickButton.setText("选取");
    }
    private void startPick(int which,int size){
        if(web==null||!Badge.allowed(site,web.getUrl()))return;
        final String here=web.getUrl();selecting=true;pickButton.setText("取消");
        pop(which==0?"请点头像正中，只截取头像周围小块，预览后再保存":which==1?"请点个人菜单内的邮箱":"请点网页上的 AI 名字");
        web.setOnTouchListener((target,event)->{
            if(event.getActionMasked()==MotionEvent.ACTION_CANCEL){stopPick();return true;}
            if(event.getActionMasked()!=MotionEvent.ACTION_UP)return true;
            stopPick();if(web==null||!active||!here.equals(web.getUrl())||!web.hasWindowFocus())return true;
            int x=Math.round(event.getX()),y=Math.round(event.getY()),w=web.getWidth(),h=web.getHeight();
            if(x<0||y<0||x>=w||y>=h)return true;
            if(which==0){crop(here,x,y,size);return true;}
            reader.lookup(x/(float)w,y/(float)h,which==1,value->{
                if(value.isEmpty()){pop("这里没有可选文字，请点官网菜单里的单独一行");return;}
                new AlertDialog.Builder(this).setTitle(which==1?"把这个账号显示到首页？":"使用这个 AI 名字？")
                    .setMessage(value+"\n\n仅保存在本机，不改变在线状态。").setNegativeButton("取消",null)
                    .setPositiveButton("保存",(d,i)->{
                        if(web==null||!here.equals(web.getUrl()))return;
                        if(which==1){
                            if(!reader.remember(value)){pop("请先登录并展开个人资料");return;}
                        }else{typedName=value;webName.setText(value+" · "+getIntent().getStringExtra("slotName"));saveSignals();}
                        pop("已保存，点切换查看账号卡片");
                    }).show();
            });
            return true;
        });
    }
    private void crop(String here,int x,int y,int size){
        if(size<24||size>80||web==null||!Badge.allowed(site,here)||!here.equals(web.getUrl())||!web.hasWindowFocus())return;
        android.graphics.Rect visible=new android.graphics.Rect();
        int side=dp(size);
        if(!web.getLocalVisibleRect(visible)||visible.width()<side*2||visible.height()<side*2){pop("请先关闭键盘，再选头像");return;}
        int left=Math.max(visible.left,Math.min(visible.right-side,x-side/2));
        int top=Math.max(visible.top,Math.min(visible.bottom-side,y-side/2));
        android.graphics.Rect box=new android.graphics.Rect(left,top,left+side,top+side);
        if(!visible.contains(box))return;
        final int sx=web.getScrollX(),sy=web.getScrollY();int[] pos=new int[2];web.getLocationInWindow(pos);box.offset(pos[0],pos[1]);
        android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(96,96,android.graphics.Bitmap.Config.ARGB_8888);
        try{
            PixelCopy.request(getWindow(),box,image,res->{
                if(!active||isFinishing()||isDestroyed()||web==null||!here.equals(web.getUrl())||!web.hasWindowFocus()||web.getScrollX()!=sx||web.getScrollY()!=sy)return;
                if(res!=PixelCopy.SUCCESS){pop("该页面无法取图，请换一个头像位置");return;}
                LinearLayout content=stack();content.setGravity(Gravity.CENTER);pad(content,18,15,18,6);
                ImageView photo=new ImageView(this);photo.setImageBitmap(image);content.addView(photo,lp(88,88));gap(content,9);
                content.addView(label("请确认画面中只有头像。保存后优先显示这张照片。",13,MUTED,false));
                LinearLayout options=row();
                final AlertDialog dlg=new AlertDialog.Builder(this).setTitle("头像预览").setView(content)
                  .setPositiveButton("保存到本机",(d,i)->{
                      if(web==null||!here.equals(web.getUrl()))return;
                      String result=Badge.encode(image);if(result.isEmpty()){pop("取图失败，请重新选择");return;}
                      selectedPhoto=result;photoAccount=reader.known();saveSignals();pop("已保存，点切换查看");
                  }).setNeutralButton("重新点选",(d,i)->startPick(0,size)).setNegativeButton("取消",null).create();
                for(int n:new int[]{28,42,60,78}){
                    options.addView(Grants.action(this,n==28?"小":n==42?"中":n==60?"大":"更大",Grants.BLUE,n==size?Grants.PALE:0,()->{
                        dlg.dismiss();web.postDelayed(()->crop(here,x,y,n),220);
                    }),flex());
                }
                gap(content,8);content.addView(options,lp(M,W));dlg.show();
            },new Handler(Looper.getMainLooper()));
        }catch(RuntimeException ex){pop("暂时无法取图，请重试");}
    }
    private void setLocalName(){
        EditText input=input("这位 AI 叫什么",1,1);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});
        input.setText(typedName==null?getIntent().getStringExtra("alias"):typedName);input.selectAll();
        LinearLayout box=stack();pad(box,22,12,22,8);box.addView(input,lp(M,W));gap(box,9);
        box.addView(label("名字只保存在本机，首页、群聊和任务一起更新。留空恢复自动识别。",13,MUTED,false));
        new AlertDialog.Builder(this).setTitle("设置 AI 名字").setView(box).setNegativeButton("取消",null)
            .setPositiveButton("保存",(d,k)->{
                typedName=input.getText().toString().trim();
                webName.setText(typedName.isEmpty()?getIntent().getStringExtra("slotName"):typedName+" · "+getIntent().getStringExtra("slotName"));
                saveSignals();pop("点「切换」返回列表查看");
            }).show();
    }
    private void home(){if(web!=null)web.loadUrl(Sites.HOME[site]);}
    private void message(String s,boolean bad){
        notice.setText(s);notice.setTextColor(bad?WARN:ACCENT);notice.setBackgroundColor(bad?0xffffeee9:MINT);
        notice.setVisibility(View.VISIBLE);
    }
    private void menu(){
        boolean confirmed=getIntent().getBooleanExtra("confirmed",false);
        String[] choices={"返回平台首页","查看当前域名","外部打开官网","登录遇到问题",confirmed?"取消登录标记并返回":"我已登录，标记并返回","设置当前 AI 名字","刷新网页"};
        new AlertDialog.Builder(this).setTitle(Sites.NAMES[site]).setItems(choices,(d,i)->{
            if(i==0)home();
            else if(i==1)info("当前页面域名",domain.getText().toString());
            else if(i==2)external();
            else if(i==5)setLocalName();else if(i==6&&web!=null)web.reload();
            else if(i==4){
                Intent response=returned();
                setResult(RESULT_OK,response.putExtra("confirmed",!confirmed).putExtra("member",getIntent().getStringExtra("id")));closePage();
            }
            else info("登录提示","若网站提供邮箱或手机号登录，请优先使用。部分网站限制内置浏览器或第三方快捷登录。\n\n如果必须使用外部浏览器，请注意它的登录状态与本卡片分开。若加载失败，检查网络以及 VPN 的分应用设置。");
        }).show();
    }
    private void external(){
        new AlertDialog.Builder(this).setTitle("外部登录单独保存")
            .setMessage("将打开 "+Sites.host(Sites.HOME[site])+" 的首页。外部浏览器或官方应用可能已登录另一个账号，其登录状态不会同步回工作台。")
            .setNegativeButton("取消",null).setPositiveButton("继续",(d,k)->{
                try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(Sites.HOME[site])).addCategory(Intent.CATEGORY_BROWSABLE));}
                catch(ActivityNotFoundException e){pop("没有可用的浏览器");}
            }).show();
    }
    private void reject(String url) {
        String host=Sites.host(url);
        if(host.equals("accounts.google.com"))message("Google 登录需要外部浏览器。可返回选择官网提供的其他登录方式。",true);
        else if(host.isEmpty())message("未打开外部应用或非 HTTPS 链接。可从右上角菜单打开官网。",true);
        else message("已停止跳转到 "+host+"。请用右上角菜单在外部打开官网。",true);
    }
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    private void configure(){
        WebSettings s=web.getSettings();
        s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setGeolocationEnabled(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);
        s.setSafeBrowsingEnabled(true);s.setBuiltInZoomControls(true);s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);s.setLoadWithOverviewMode(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest req){
                String target=req.getUrl().toString();
                if(!req.isForMainFrame())return !"https".equalsIgnoreCase(req.getUrl().getScheme());
                if(Sites.allowed(site,target))return false;
                reject(target);return true;
            }
            @Override public void onPageStarted(WebView view,String url,android.graphics.Bitmap icon){
                stopPick();if(reader!=null)reader.loading();
                if(!Sites.allowed(site,url)){
                    view.stopLoading();domain.setText("已停止跳转");reject(url);return;
                }
                if(hasError)notice.setVisibility(View.GONE);
                hasError=false;domain.setText(Sites.host(url));
                progress.setVisibility(View.VISIBLE);
            }
            @Override public void onPageCommitVisible(WebView view,String url){
                if(reader!=null&&!hasError&&Sites.allowed(site,url))reader.loaded();
            }
            @Override public void doUpdateVisitedHistory(WebView view,String url,boolean reload){
                if(reader!=null&&!hasError&&Sites.allowed(site,url))reader.loaded();
            }
            @Override public void onPageFinished(WebView view,String url){
                if(!hasError&&Sites.allowed(site,url)){
                    domain.setText(Sites.host(url));
                    if(reader!=null)reader.loaded();
                }
                progress.setVisibility(View.INVISIBLE);
            }
            @Override public void onReceivedError(WebView view,WebResourceRequest req,WebResourceError error){
                if(req.isForMainFrame()){
                    if(reader!=null)reader.failed();
                    hasError=true;domain.setText("未连接");progress.setVisibility(View.INVISIBLE);
                    message("网页加载失败。请检查网络或 VPN 分应用设置，再点刷新。",true);
                }
            }
            @Override public void onReceivedSslError(WebView view,SslErrorHandler handler,android.net.http.SslError err){
                handler.cancel();if(reader!=null)reader.failed();hasError=true;domain.setText("验证失败");
                message("连接证书未通过验证，已停止加载。请检查网络和系统时间。",true);
            }
            @Override public boolean onRenderProcessGone(WebView view,RenderProcessGoneDetail detail){
                if(reader!=null){reader.failed();reader.pause();reader=null;}root.removeView(view);view.destroy();web=null;pop("网页已关闭，请重新打开账号");finish();return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public void onProgressChanged(WebView view,int pc){
                progress.setProgress(pc);if(pc==100)progress.setVisibility(View.INVISIBLE);
            }
            @Override public boolean onShowFileChooser(WebView view,ValueCallback<Uri[]> result,FileChooserParams params){
                if(pick!=null){result.onReceiveValue(null);return true;}
                Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,params.getMode()==FileChooserParams.MODE_OPEN_MULTIPLE);
                pick=result;
                try{startActivityForResult(intent,PICK);}
                catch(ActivityNotFoundException ex){pick=null;result.onReceiveValue(null);pop("手机没有文件选择器");}
                return true;
            }
        });
        web.setDownloadListener((url,ua,cd,mime,len)->message("此处不接管下载。请使用右上角菜单在外部打开官网后下载。",false));
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=PICK||pick==null)return;
        ArrayList<Uri> list=new ArrayList<>();
        if(result==RESULT_OK&&data!=null){
            ClipData clips=data.getClipData();
            if(clips!=null){
                for(int i=0;i<clips.getItemCount();i++)allowContent(list,clips.getItemAt(i).getUri());
            }else allowContent(list,data.getData());
        }
        ValueCallback<Uri[]> callback=pick;pick=null;
        callback.onReceiveValue(list.isEmpty()?null:list.toArray(new Uri[0]));
    }
    private static void allowContent(ArrayList<Uri> list,Uri uri){
        if(uri!=null&&"content".equals(uri.getScheme()))list.add(uri);
    }
    private void closePage(){if(!leaving){leaving=true;finish();}}
    private void returnToList(){
        if(leaving)return;
        if(reader==null){closePage();return;}
        reader.beforeExit(this::closePage);
    }
    @Override public void onBackPressed(){if(selecting){stopPick();return;}if(web!=null&&web.canGoBack())web.goBack();else returnToList();}
    @Override protected void onPause(){
        stopPick();active=false;checking=false;generation++;authorizationTimer.removeCallbacks(poll);
        if(reader!=null)reader.pause();
        if(web!=null){web.onPause();CookieManager.getInstance().flush();}
        super.onPause();
    }
    @Override protected void onResume(){super.onResume();active=true;if(web!=null)web.onResume();verifyAccess();}
    @Override protected void onDestroy(){
        if(pick!=null){pick.onReceiveValue(null);pick=null;}
        if(reader!=null)reader.pause();
        if(web!=null){web.stopLoading();root.removeView(web);web.destroy();web=null;}
        super.onDestroy();
        living--;
        if(isFinishing()&&living==0){
            // Release the idle renderer. Never kill the dashboard or a newly reopened activity.
            new Handler(Looper.getMainLooper()).postDelayed(()->{
                if(living==0&&Application.getProcessName().matches(".*:p[0-9]+"))
                    android.os.Process.killProcess(android.os.Process.myPid());
            },900);
        }
    }

    static void eraseRetired(Context ctx,String id){
        if(id==null||!id.matches("[a-f0-9]{32}"))return;
        File data=ctx.getDataDir(),cache=ctx.getCacheDir();
        // Best-effort cleanup only. A deleted random directory ID is never reused.
        new Handler(Looper.getMainLooper()).postDelayed(()->new Thread(()->{
            deleteTree(new File(data,"app_webview_desk_"+id));
            deleteTree(new File(cache,"WebView_desk_"+id));
        }).start(),1700);
    }
    private static void deleteTree(File f){
        try {
            if(!Files.isSymbolicLink(f.toPath())&&f.isDirectory()){
                File[] children=f.listFiles();if(children!=null)for(File part:children)deleteTree(part);
            }
            f.delete();
        }catch(SecurityException ignored){}
    }
}
