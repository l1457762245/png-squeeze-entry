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
import static cn.starboard.deskplus.Grants.*;

public final class Manager extends Screen {
    private LinearLayout form,records,issued,settings;
    private TextView message,summary,hide;
    private final TextView[] counters=new TextView[5],terms=new TextView[5];
    private TextView device;
    private String state="全部",recent="";
    private boolean reveal=true;
    private AlertDialog modal;
    private long unlocked;
    private int selectedDays,capacity=1;
    private ScrollView page;
    private EditText days,note,query;
    private String session="";
    private boolean busy,visible,refreshing;
    private int epoch,offset;
    private final Handler ticker=new Handler(Looper.getMainLooper());
    private final Runnable refresh=new Runnable(){public void run(){
        if(visible&&!session.isEmpty()&&!busy&&records!=null&&!query.hasFocus()&&modal==null)list();
        ticker.postDelayed(this,20000);
    }};
    private final Runnable lock=()->{if(!isFinishing()&&!isDestroyed())logout();};
    public void onCreate(Bundle b){super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);setup();root.setBackground(new Mist());login("");}
    protected void onStart(){super.onStart();visible=true;ticker.removeCallbacks(refresh);ticker.postDelayed(refresh,20000);}
    protected void onStop(){super.onStop();visible=false;ticker.removeCallbacks(refresh);if(!session.isEmpty())logout();else if(busy)login("");}
    protected void onDestroy(){super.onDestroy();end(session);session="";epoch++;ticker.removeCallbacksAndMessages(null);}
    private void start(String name){
        if(modal!=null){modal.dismiss();modal=null;}
        epoch++;busy=false;records=null;refreshing=false;root.removeAllViews();ScrollView sv=new ScrollView(this);page=sv;form=stack();pad(form,12,3,12,22);sv.addView(form);root.addView(sv,stretch());
        LinearLayout header=row();header.addView(link("‹ 返回",v->finish()));TextView title=line(name,18,INK,true);title.setGravity(Gravity.CENTER);
        header.addView(title,flex());header.addView(session.isEmpty()?label("",13,MUTED,false):link("退出",v->logout()),lp(73,46));
        form.addView(header,lp(M,44));
        message=label("",14,WARN,false);form.addView(message,lp(M,W));
        message.setVisibility(View.GONE);
        message.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int x,int y,int z){}public void onTextChanged(CharSequence s,int x,int y,int z){message.setVisibility(s.length()==0?View.GONE:View.VISIBLE);}public void afterTextChanged(Editable s){}});
        form.setFocusableInTouchMode(true);form.requestFocus();
    }
    private LinearLayout card(){
        LinearLayout c=stack();c.setBackground(shape(0xfaffffff,15,0xffffffff));pad(c,12,9,12,10);form.addView(c,lp(M,W));gap(form,5);return c;
    }
    private EditText field(LinearLayout box,String title,String hint,int type){
        if(!title.isEmpty()){box.addView(label(title,14,INK,true));gap(box,6);}
        EditText v=input(hint,1,1);v.setInputType(type);v.setTextSize(15);v.setMinHeight(dp(40));pad(v,11,8,11,8);v.setGravity(Gravity.CENTER_VERTICAL);v.setSaveEnabled(false);v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);box.addView(v,lp(M,W));gap(box,7);return v;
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
    private void end(String token){
        if(!token.isEmpty())new Thread(()->{try{Auth.call("logout",token,Auth.body());}catch(Exception ignored){}}).start();
    }
    private void logout(){
        String t=session;session="";login("");
        end(t);
    }
    private void login(String tip){
        ticker.removeCallbacks(lock);unlocked=0;session="";start("管理员登录");message.setText(tip);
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
        if(unlocked==0){unlocked=SystemClock.elapsedRealtime();ticker.postDelayed(lock,297000);}
        start("密钥管理");offset=0;state="全部";recent="";reveal=true;capacity=1;selectedDays=0;
        LinearLayout bar=row();bar.setBackground(shape(0xafffffff,15,0));pad(bar,3,3,3,3);
        for(int i=0;i<labels.length;i++){
            String filter=labels[i];
            TextView b=label("–\n"+filter,13,GRAY,true);b.setGravity(Gravity.CENTER);b.setLineSpacing(dp(2),1);
            b.setOnClickListener(v->{state=filter;offset=0;list();});counters[i]=b;
            bar.addView(b,new LinearLayout.LayoutParams(0,dp(46),1));
        }
        form.addView(bar,lp(M,W));gap(form,7);
        LinearLayout box=card(),row=row();
        row.addView(line("发放密钥",16,Grants.INK,true),flex());
        row.addView(action(this,"进入工作台",BLUE,PALE,()->{
            try{call("enter",Auth.body("device",Auth.device(this)),j->{Auth.save(this,j);finish();});}catch(Exception ex){pop("无法识别设备");}
        }));box.addView(row,lp(M,W));gap(box,5);
        LinearLayout termsRow=row();String[] options={"永久","7 天","30 天","365 天","自定义"};int[] lens={0,7,30,365,-1};
        for(int i=0;i<lens.length;i++){
            final int k=i;TextView b=action(this,options[i],BLUE,0,()->select(k,lens[k]));
            pad(b,1,0,1,0);terms[i]=b;termsRow.addView(b,flex());
        }
        box.addView(termsRow,lp(M,W));days=input("输入天数，1 到 36500",1,1);days.setInputType(InputType.TYPE_CLASS_NUMBER);
        days.setTextSize(14);pad(days,9,6,9,6);box.addView(days,lp(M,40));select(0,0);
        LinearLayout controls=row();controls.addView(line("设备数",13,GRAY,false));
        controls.addView(action(this,"－",BLUE,0,()->number(capacity-1)),lp(36,38));
        device=action(this,"1",Grants.INK,PALE,this::setCapacity);controls.addView(device,lp(38,36));
        controls.addView(action(this,"＋",BLUE,0,()->number(capacity+1)),lp(36,38));
        spacer(controls);
        controls.addView(action(this,"＋ 备注",BLUE,0,()->settings.setVisibility(settings.getVisibility()==View.GONE?View.VISIBLE:View.GONE)));
        gap(box,4);box.addView(controls,lp(M,W));
        settings=stack();settings.setVisibility(View.GONE);box.addView(settings,lp(M,W));
        note=field(settings,"","对方称呼或用途",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(48)});
        gap(box,4);TextView gen=action(this,"生成密钥",WHITE,BLUE,this::generate);gen.setTextSize(15);box.addView(gen,lp(M,42));
        issued=stack();box.addView(issued,lp(M,W));
        LinearLayout head=row();summary=line("发放记录",16,Grants.INK,true);head.addView(summary,flex());
        hide=action(this,"隐藏密码",BLUE,0,()->{reveal=!reveal;hide.setText(reveal?"隐藏密码":"显示密码");issued.removeAllViews();records.removeAllViews();recent="";list();});
        head.addView(hide);sep(head,6);head.addView(action(this,"刷新",BLUE,0,()->{offset=0;list();}));
        form.addView(head,lp(M,40));
        LinearLayout searchRow=row();query=input("搜索密钥、尾号或备注",1,1);query.setMinHeight(0);query.setTextSize(14);query.setGravity(Gravity.CENTER_VERTICAL);
        query.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);pad(query,10,5,10,5);
        query.setSaveEnabled(false);query.setBackground(shape(0xeaffffff,12,0));searchRow.addView(query,new LinearLayout.LayoutParams(0,dp(39),1));
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v,i,e)->{search();return true;});sep(searchRow,5);searchRow.addView(action(this,"查询",BLUE,0xecffffff,this::search));
        form.addView(searchRow,lp(M,W));gap(form,8);records=stack();form.addView(records,lp(M,W));
        form.addView(label("仅管理员可见 · 离开页面或登录满 5 分钟后锁定",12,GRAY,false));
        form.addView(link("修改管理员密码",v->reset("")),lp(M,46));list();
    }
    private void search(){
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(query.getWindowToken(),0);
        form.requestFocus();offset=0;list();
    }
    private void select(int k,int d){
        selectedDays=d;days.setVisibility(d<0?View.VISIBLE:View.GONE);
        for(int i=0;i<terms.length;i++){
            terms[i].setTextColor(i==k?BLUE:GRAY);terms[i].setBackground(touch(i==k?PALE:0,10,0));terms[i].setSelected(i==k);
        }
    }
    private void number(int n){capacity=Math.max(1,Math.min(50,n));device.setText(""+capacity);}
    private void setCapacity(){
        LinearLayout p=stack();pad(p,20,10,20,0);EditText input=field(p,"","1 至 50",InputType.TYPE_CLASS_NUMBER);input.setText(""+capacity);input.selectAll();
        showDialog(new AlertDialog.Builder(this).setTitle("设备上限").setView(p).setNegativeButton("取消",null).setPositiveButton("确定",(d,w)->{
            try{int n=Integer.parseInt(val(input));if(n<1||n>50)throw new NumberFormatException();number(n);}catch(Exception ex){pop("设备数为 1 至 50 台");}
        }));
    }
    private void showDialog(AlertDialog.Builder b){
        AlertDialog next=b.create();modal=next;next.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        next.setOnDismissListener(d->{if(modal==next)modal=null;});next.show();
    }
    private void share(String pair){
        try{startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,pair),"发送密钥和密码"));}
        catch(Exception e){pop("请点复制整组");}
    }
    private void generate(){
        int d=selectedDays;
        if(d<0)try{d=Integer.parseInt(val(days));if(d<1||d>36500)throw new NumberFormatException();}
        catch(NumberFormatException e){days.setError("请输入 1 至 36500");return;}
        call("create",Auth.body("days",d,"cap",capacity,"note",val(note),"reveal",true),j->{
            recent=j.getString("id");String pair=Grants.pair(j.getString("code"),j.getString("password"));issued.removeAllViews();
            if(reveal){
                gap(issued,7);issued.addView(Grants.field(this,pair),lp(M,W));
                issued.addView(action(this,"复制整组",BLUE,PALE,()->copy(pair)),lp(M,W));
            }
            note.setText("");settings.setVisibility(View.GONE);query.setText("");state="全部";offset=0;form.requestFocus();
            pop("已生成，保存在发放记录中");list();
        });
    }
    private void archive(JSONObject g){
        LinearLayout p=stack();pad(p,20,8,20,0);
        p.addView(label("核对尾号 "+g.optString("code").substring(16)+" 的原发放密码。补存不改变授权状态，也不会占用设备名额。",14,GRAY,false));gap(p,9);
        EditText pw=field(p,"","原来的 10 位密码",SECRET);
        showDialog(new AlertDialog.Builder(this).setTitle("补存原密码").setView(p).setNegativeButton("取消",null)
            .setPositiveButton("核对并保存",(d,w)->{
                String value=val(pw).toUpperCase(Locale.ROOT);pw.setText("");
                call("archive",Auth.body("id",g.optString("id"),"password",value),j->{pop("已补存，授权状态不变");list();});
            }));
    }
    private void details(JSONObject g){
        SimpleDateFormat dt=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.CHINA);
        long until=g.optLong("expires"),first=g.optLong("activated");String code=g.optString("code"),pw=g.optString("password");
        String msg="密钥 "+code+"\n密码 "+(!reveal?"已隐藏":!pw.isEmpty()?pw:!g.optBoolean("archived")?"旧版未保存":"暂时无法读取")+"\n\n设备 "+g.optInt("used")+"/"+g.optInt("cap")+
            "\n生成 "+dt.format(new Date(g.optLong("issued")))+"\n激活 "+(first>0?dt.format(new Date(first)):"尚未激活")+
            "\n有效期 "+(until==0?"永久":dt.format(new Date(until)))+(g.optString("note").isEmpty()?"":"\n备注 "+g.optString("note"));
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(g.optString("status")+" · 尾号 "+code.substring(16)).setMessage(msg).setNegativeButton("关闭",null);
        if(reveal&&!pw.isEmpty()&&g.optInt("revoked")==0&&(until==0||until>System.currentTimeMillis()))b.setPositiveButton("分享整组",(d,w)->share(Grants.pair(code,pw)));
        if(g.optInt("revoked")==0)b.setNeutralButton("撤销授权",(dlg,k)->showDialog(new AlertDialog.Builder(this).setTitle("撤销尾号 "+code.substring(16)+" 的授权？")
            .setMessage("所有绑定设备下次核验时停用。撤销不可恢复，密钥和密码仍可在记录中查看。")
            .setNegativeButton("取消",null).setPositiveButton("确认撤销",(d,w)->call("revoke",Auth.body("id",g.optString("id")),r->{state="已撤销";query.setText("");offset=0;list();}))));
        showDialog(b);
    }
    private void list(){
        final boolean show=reveal;
        call("list",Auth.body("offset",offset,"q",val(query),"state",state,"reveal",show),j->{
            if(show!=reveal)return;
            records.removeAllViews();JSONArray rows=j.getJSONArray("items");JSONObject counts=j.optJSONObject("counts");
            for(int i=0;i<labels.length;i++){
                boolean selected=labels[i].equals(state);
                counters[i].setText((counts==null?"–":""+counts.optInt(labels[i]))+"\n"+labels[i]);
                counters[i].setTextColor(selected?BLUE:GRAY);counters[i].setBackground(touch(selected?WHITE:0,12,0));
            }
            if(rows.length()==0){records.addView(label(counts!=null&&counts.optInt("全部")==0?"还没有密钥，请点上方生成密钥。":"没有匹配的记录",14,GRAY,false));gap(records,12);}
            for(int i=0;i<rows.length();i++){
                JSONObject g=rows.getJSONObject(i);
                if(recent.equals(g.getString("id"))&&(!show||!g.optString("password").isEmpty())){issued.removeAllViews();recent="";}
                records.addView(Grants.tile(this,g,show,()->copy(Grants.pair(g.optString("code"),g.optString("password"))),()->archive(g),()->details(g)),lp(M,W));gap(records,7);
            }
            if(offset>0)records.addView(link("上一页",v->{offset-=50;list();page.smoothScrollTo(0,0);}),lp(M,44));
            if(j.optBoolean("more"))records.addView(link("下一页",v->{offset+=50;list();page.smoothScrollTo(0,0);}),lp(M,44));
        });
    }
}
