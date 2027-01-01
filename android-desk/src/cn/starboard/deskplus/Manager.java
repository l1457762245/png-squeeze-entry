package cn.starboard.deskplus;
import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.content.*;
import android.text.*;
import java.util.*;
import java.text.SimpleDateFormat;
import org.json.*;

public final class Manager extends Screen {
    private LinearLayout form,records,issued,settings;
    private TextView message,options,summary;
    private EditText days,count,note,query;
    private String session="";
    private boolean busy,visible,refreshing;
    private int epoch,offset;
    private final Handler ticker=new Handler(Looper.getMainLooper());
    private final Runnable refresh=new Runnable(){public void run(){
        if(visible&&!session.isEmpty()&&!busy&&records!=null&&!query.hasFocus())list();
        ticker.postDelayed(this,20000);
    }};
    private final Runnable lock=()->{if(!isFinishing()&&!isDestroyed())login("");};
    public void onCreate(Bundle b){super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);setup();login("");}
    protected void onStart(){super.onStart();visible=true;ticker.removeCallbacks(lock);ticker.removeCallbacks(refresh);ticker.postDelayed(refresh,20000);}
    protected void onStop(){super.onStop();visible=false;ticker.removeCallbacks(refresh);ticker.postDelayed(lock,300000);}
    protected void onDestroy(){super.onDestroy();session="";epoch++;ticker.removeCallbacksAndMessages(null);}
    private void start(String name){
        epoch++;busy=false;records=null;root.removeAllViews();ScrollView sv=new ScrollView(this);form=stack();pad(form,18,18,18,32);sv.addView(form);root.addView(sv,stretch());
        LinearLayout header=row();header.addView(link("‹ 返回",v->finish()));TextView title=line(name,21,INK,true);title.setGravity(Gravity.CENTER);
        header.addView(title,flex());header.addView(session.isEmpty()?label("",13,MUTED,false):link("退出",v->logout()),lp(73,46));
        form.addView(header,lp(M,W));gap(form,13);
        message=label("",14,WARN,false);form.addView(message,lp(M,W));gap(form,6);
        form.setFocusableInTouchMode(true);form.requestFocus();
    }
    private LinearLayout card(){
        LinearLayout c=stack();panel(c);pad(c,16,16,16,16);form.addView(c,lp(M,W));gap(form,14);return c;
    }
    private EditText field(LinearLayout box,String title,String hint,int type){
        if(!title.isEmpty()){box.addView(label(title,14,INK,true));gap(box,6);}
        EditText v=input(hint,1,1);v.setInputType(type);v.setSaveEnabled(false);v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);box.addView(v,lp(M,W));gap(box,12);return v;
    }
    private String val(EditText e){return e.getText().toString().trim();}
    private static final int SECRET=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD;
    private interface Success{void apply(JSONObject result)throws Exception;}
    private void call(String path,JSONObject body,Success success){
        if(busy){
            if(!refreshing){pop("正在处理，请稍候");return;}
            epoch++;
        }
        refreshing=path.equals("list");busy=true;final int n=epoch;String auth=session;
        if(!path.equals("list")){message.setTextColor(MUTED);message.setText("处理中…");}
        new Thread(()->{
            JSONObject data=null;Exception problem=null;
            try{data=Auth.call(path,auth,body);}catch(Exception e){problem=e;}
            final Exception failure=problem;final JSONObject answer=data;
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed()||epoch!=n)return;
                refreshing=false;busy=false;message.setText("");message.setTextColor(WARN);
                if(failure!=null){
                    if(failure instanceof Auth.Failure&&((Auth.Failure)failure).status==401&&!auth.isEmpty())login("登录已过期，请重新登录");
                    else {String hint=Auth.error(failure);message.setText(hint);if(!path.equals("list"))pop(hint);}
                    return;
                }
                try{success.apply(answer);}catch(Exception ex){message.setText("数据处理失败，请刷新后再试");}
            });
        }).start();
    }
    private void logout(){
        String t=session;session="";login("");
        new Thread(()->{try{Auth.call("logout",t,Auth.body());}catch(Exception ignored){}}).start();
    }
    private void login(String tip){
        session="";start("管理员登录");message.setText(tip);
        LinearLayout c=card();
        c.addView(label("管理员账号",14,MUTED,false));gap(c,6);c.addView(label("admin",24,INK,true));gap(c,20);
        EditText pass=field(c,"管理员密码","请输入密码",SECRET);
        TextView enter=primary("登录",v->{
            String pw=pass.getText().toString();if(pw.isEmpty()){pass.setError("请输入密码");return;}
            call("login",Auth.body("account","admin","password",pw),j->{
                pass.setText("");
                if(j.optBoolean("setup"))reset(pw);
                else {session=j.getString("token");dashboard();}
            });
        });
        c.addView(enter,lp(M,50));pass.setOnEditorActionListener((v,k,e)->{enter.performClick();return true;});
        gap(c,12);c.addView(label("首次登录后，请设置你自己的管理员密码。",13,MUTED,false));
    }
    private void reset(String old){
        boolean first=session.isEmpty();start(first?"设置新密码":"修改密码");LinearLayout c=card();c.addView(label("管理员  admin",17,INK,true));gap(c,15);
        EditText current=first?null:field(c,"原密码","输入原密码",SECRET);
        EditText next=field(c,"新密码","至少 10 位",SECRET);
        EditText again=field(c,"确认密码","再次输入新密码",SECRET);
        c.addView(primary("保存密码",v->{
            String s=next.getText().toString();
            if(s.length()<10||s.length()>128||!s.equals(s.trim())){next.setError("请用 10 至 128 位，首尾不要留空格");return;}
            if(!s.equals(again.getText().toString())){again.setError("两次输入不一致");return;}
            call(first?"login":"password",Auth.body("account","admin","password",first?old:current.getText().toString(),"newPassword",s),j->{
                if(first){session=j.getString("token");dashboard();}else login("修改成功，请用新密码登录");
            });
        }),lp(M,48));
        c.addView(link("取消",v->{if(first)login("");else dashboard();}),lp(M,46));
    }
    private void dashboard(){
        start("密钥管理");offset=0;LinearLayout box=card();
        LinearLayout title=row();title.addView(label("admin",18,INK,true),flex());title.addView(link("进入工作台",v->{
            try{call("enter",Auth.body("device",Auth.device(this)),j->{Auth.save(this,j);finish();});}catch(Exception ex){pop("无法识别设备");}
        }));box.addView(title,lp(M,W));gap(box,5);
        options=link("永久  ·  1 台设备     修改",v->{settings.setVisibility(settings.getVisibility()==View.GONE?View.VISIBLE:View.GONE);});
        options.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);pad(options,0,0,0,0);box.addView(options,lp(M,W));
        settings=stack();settings.setVisibility(View.GONE);box.addView(settings,lp(M,W));
        days=field(settings,"有效天数","0 表示永久",InputType.TYPE_CLASS_NUMBER);days.setText("0");
        LinearLayout choices=row();for(int x:new int[]{0,7,30,365}){if(x>0)sep(choices,5);TextView b=button(x==0?"永久":x+"天",ACCENT,MINT,v->days.setText(""+x));pad(b,2,0,2,0);choices.addView(b,flex());}
        settings.addView(choices,lp(M,W));gap(settings,12);
        count=field(settings,"设备数量","1 至 50 台",InputType.TYPE_CLASS_NUMBER);count.setText("1");
        note=field(settings,"备注（可选）","如 小王",InputType.TYPE_CLASS_TEXT);note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(48)});
        TextWatcher watcher=new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int x,int y,int z){}
            public void onTextChanged(CharSequence s,int x,int y,int z){}
            public void afterTextChanged(Editable s){options.setText(("0".equals(val(days))?"永久":val(days)+" 天")+"  ·  "+val(count)+" 台设备     修改");}
        };
        days.addTextChangedListener(watcher);count.addTextChangedListener(watcher);
        gap(box,9);box.addView(primary("生成密钥",v->generate()),lp(M,51));issued=stack();box.addView(issued,lp(M,W));
        LinearLayout heading=row();summary=label("发放记录",18,INK,true);heading.addView(summary,flex());
        heading.addView(link("刷新",v->list()));form.addView(heading,lp(M,W));
        query=field(form,"","搜索密钥、尾号或备注",InputType.TYPE_CLASS_TEXT);
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v,i,e)->{offset=0;list();return true;});
        records=stack();form.addView(records,lp(M,W));
        form.addView(link("修改管理员密码",v->reset("")),lp(M,48));list();
    }
    private void generate(){
        int d,n;
        try{d=Integer.parseInt(val(days));n=Integer.parseInt(val(count));if(d<0||d>36500||n<1||n>50)throw new NumberFormatException();}
        catch(NumberFormatException e){pop("天数为 0 至 36500，设备为 1 至 50 台");return;}
        call("create",Auth.body("days",d,"cap",n,"note",val(note)),j->{
            String pair="密钥 "+j.getString("code")+"\n密码 "+j.getString("password");
            issued.removeAllViews();gap(issued,16);
            TextView result=label(pair,15,INK,true);result.setLineSpacing(dp(6),1);result.setTextIsSelectable(true);issued.addView(result,lp(M,W));gap(issued,7);
            issued.addView(label("密码只显示这一次，请及时复制。",13,MUTED,false));gap(issued,11);
            LinearLayout actions=row();actions.addView(button("复制整组",ACCENT,MINT,v->copy(pair)),flex());sep(actions,8);
            actions.addView(button("分享给对方",ACCENT,MINT,v->{
                try{startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,pair),"发送密钥和密码"));}
                catch(Exception e){pop("请点复制整组");}
            }),flex());issued.addView(actions,lp(M,W));
            settings.setVisibility(View.GONE);note.setText("");query.setText("");offset=0;form.requestFocus();list();
        });
    }
    private void list(){
        String q=val(query);
        call("list",Auth.body("offset",offset,"q",q),j->{
            records.removeAllViews();JSONArray rows=j.getJSONArray("items");
            SimpleDateFormat dt=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.CHINA);
            if(rows.length()==0)records.addView(label(q.isEmpty()?"还没有密钥，点上方按钮即可生成。":"没有匹配的记录",14,MUTED,false));
            for(int i=0;i<rows.length();i++){
                JSONObject g=rows.getJSONObject(i);String k=g.getString("code"),state=g.getString("status"),tag=g.optString("note","");
                LinearLayout item=stack();panel(item);pad(item,14,13,14,10);
                LinearLayout top=row();top.addView(line(tag.isEmpty()?"尾号 "+k.substring(16):tag,16,INK,true),flex());
                top.addView(label(state,14,state.equals("已激活")?ACCENT:state.equals("未激活")?MUTED:WARN,true));
                item.addView(top,lp(M,W));gap(item,8);TextView id=label(k,15,INK,false);id.setTextIsSelectable(true);item.addView(id);gap(item,5);
                long until=g.optLong("expires"),first=g.optLong("activated");
                item.addView(label("设备 "+g.getInt("used")+"/"+g.getInt("cap")+"  ·  "+(until==0?"永久":dt.format(new Date(until))+" 到期"),13,MUTED,false));
                if(first>0)item.addView(label("首次激活 "+dt.format(new Date(first)),13,MUTED,false));
                if(g.optInt("revoked")==0)item.addView(button("撤销授权",WARN,0,v->new AlertDialog.Builder(this).setTitle("撤销尾号 "+k.substring(16)+" 的密钥？")
                   .setMessage("所有绑定设备下次验证时将停止使用，撤销后无法恢复。").setNegativeButton("取消",null)
                   .setPositiveButton("确认撤销",(d,x)->call("revoke",Auth.body("id",g.optString("id")),res->list())).show()),lp(M,44));
                records.addView(item,lp(M,W));gap(records,10);
            }
            if(offset>0)records.addView(link("上一页",v->{offset-=50;list();}),lp(M,44));
            if(j.optBoolean("more"))records.addView(link("下一页",v->{offset+=50;list();}),lp(M,44));
        });
    }
}
