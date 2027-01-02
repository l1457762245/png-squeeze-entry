package cn.starboard.deskplus;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.text.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONObject;
import static cn.starboard.deskplus.DeskData.*;

public final class Main extends Screen {
    private DeskData db;
    private int tab;
    private boolean history,opening;
    private boolean authorized,active,busy;
    private int epoch;
    private final Handler authTimer=new Handler(Looper.getMainLooper());
    private final Runnable poll=()->checkSaved();
    private LinearLayout body;
    private ScrollView scroll;
    private int homeY;
    private final SimpleDateFormat stamp=new SimpleDateFormat("MM/dd HH:mm",Locale.CHINA);

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        setup();
        try { db=new DeskData(this); }
        catch(Exception e) {
            new AlertDialog.Builder(this).setTitle("无法读取本机账号信息")
                .setMessage("已停止打开网页，以免误用其他账号。请先保留应用数据。")
                .setPositiveButton("关闭",(d,w)->finish()).setCancelable(false).show();return;
        }
        sort=db.sp.getInt("order26",0);if(state!=null)choosing=state.getString("choosing","");if(state!=null) {room=state.getString("room","");filter=state.getString("filter","全部");tab=state.getInt("tab");history=state.getBoolean("history");homeY=state.getInt("homeY");}
        activation(Auth.load(this).isEmpty()?"":"正在检查授权…");
    }
    private TextView versionButton(){
        TextView version=button("版本 3.4",ACCENT,0,v->startActivity(new Intent(this,Manager.class)));
        version.setTextSize(14);version.setContentDescription("版本 3.4 · 管理员登录");
        return version;
    }
    private TextView authHint;
    private void activation(String note){
        pipes.clear();useApi=false;redraw.removeCallbacksAndMessages(null);authTimer.removeCallbacks(poll);
        authorized=false;root.removeAllViews();scroll=null;search=null;
        root.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xffd6f1e9,0xfff3f7f8,0xffeff2f6}));
        ScrollView sv=new ScrollView(this);sv.setFillViewport(true);
        LinearLayout box=stack();pad(box,21,22,21,24);box.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout top=row();ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.mark);
        logo.setBackground(shape(DARK,14,0));top.addView(logo,lp(44,44));sep(top,12);
        top.addView(line("AI 工作台",21,DARK,true),flex());top.addView(versionButton());box.addView(top,lp(M,W));gap(box,30);
        LinearLayout card=stack();panel(card);pad(card,19,23,19,16);
        card.addView(label("激活工作台",23,INK,true));gap(card,7);
        card.addView(label("输入管理员发给你的密钥和密码",14,MUTED,false));gap(card,24);
        card.addView(label("密钥",14,INK,true));gap(card,7);
        EditText code=input("输入 20 位密钥",1,1);code.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        code.setTextSize(15);code.setSingleLine(true);code.setSaveEnabled(false);code.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        card.addView(code,lp(M,W));gap(card,17);card.addView(label("密码",14,INK,true));gap(card,7);
        EditText password=input("输入对应密码",1,1);password.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setSaveEnabled(false);password.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        card.addView(password,lp(M,W));gap(card,5);
        code.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable src){String text=src.toString();
            java.util.regex.Matcher pair=java.util.regex.Pattern.compile("(?i)^(?:密钥[：: ]*)?([A-Z0-9]{20})[\\s,，]+(?:密码[：: ]*)?([A-Z0-9]{10})$").matcher(text.trim());
            if(pair.matches()){password.setText(pair.group(2));code.setText(pair.group(1).toUpperCase(Locale.ROOT));code.setSelection(code.length());}
        }});
        authHint=label(note,13,WARN,false);card.addView(authHint,lp(M,W));gap(card,11);
        TextView activate=primary("激活",v->{
            if(busy)return;
            String k=code.getText().toString().replaceAll("[\\s-]","").toUpperCase(Locale.ROOT);
            String pw=password.getText().toString().trim();
            if(!k.matches("[A-HJ-NP-Z2-9]{20}")){code.setError("请检查 20 位密钥");code.requestFocus();return;}
            if(pw.isEmpty()){password.setError("请填写密码");password.requestFocus();return;}
            if(root.getWindowToken()!=null)getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
            authHint.setText("正在激活…");verify(k,pw);
        });
        password.setOnEditorActionListener((v,key,e)->{activate.performClick();return true;});
        card.addView(activate,lp(M,50));gap(card,13);
        TextView tips=label("整组粘贴到密钥栏，密码会自动填好。",13,MUTED,false);tips.setGravity(Gravity.CENTER);
        card.addView(tips,lp(M,W));gap(card,4);box.addView(card,lp(M,W));gap(box,13);
        if(!Auth.load(this).isEmpty())box.addView(link("重新连接",v->checkSaved()),lp(M,44));
        box.addView(link("管理员登录",v->startActivity(new Intent(this,Manager.class))),lp(M,46));
        box.setFocusableInTouchMode(true);sv.addView(box);root.addView(sv,stretch());box.requestFocus();
    }
    private void checkSaved(){
        if(!active||busy||db==null)return;
        if(!Auth.load(this).isEmpty())verify("","");
        else if(authorized)activation("");
    }
    private void verify(String key,String pass){
        if(busy)return;busy=true;int gen=++epoch;
        new Thread(()->{
            String err="";JSONObject receipt=null;
            try{
                if(key.isEmpty())err=Auth.validate(this,Auth.load(this));
                else receipt=Auth.call("activate","",Auth.body("code",key,"password",pass,"device",Auth.device(this)));
            }catch(Exception e){err=Auth.error(e);}
            final String message=err;final JSONObject grant=receipt;
            runOnUiThread(()->{
                if(gen!=epoch||!active||isFinishing()||isDestroyed())return;
                busy=false;
                if(!message.isEmpty()){
                    if(authorized)activation(message);else if(authHint!=null)authHint.setText(message);
                    return;
                }
                if(grant!=null)try{Auth.save(this,grant);}catch(Exception e){authHint.setText("无法保存激活状态，请重试");return;}
                if(!authorized){authorized=true;authHint=null;show(tab);}
                authTimer.removeCallbacks(poll);authTimer.postDelayed(poll,60000);
            });
        }).start();
    }
    @Override public void onSaveInstanceState(Bundle b){
        if(scroll!=null&&tab==0)homeY=scroll.getScrollY();
        b.putString("choosing",choosing);b.putString("room",room);b.putString("filter",filter);b.putInt("homeY",homeY);b.putInt("tab",tab);b.putBoolean("history",history);super.onSaveInstanceState(b);
    }
    @Override public void onResume(){super.onResume();opening=false;active=true;checkSaved();cardClock.run();}
    @Override public void onPause(){active=false;authTimer.removeCallbacks(cardClock);authTimer.removeCallbacks(poll);epoch++;busy=false;super.onPause();}
    @Override public void onBackPressed(){if(authorized&&db!=null&&tab!=0)home();else if(authorized&&search!=null&&!query.isEmpty())search.setText("");else super.onBackPressed();}

    private static final int BLUE=0xff325ed2, NIGHT=0xff193465, SOFT=0xffe0f2ea, INDIGO=0xff4c5096;
    private String filter="全部",query="",room="";
    private int sort=0;
    private LinearLayout results,chatFeed;
    private EditText search;
    private final HashMap<String,Direct> pipes=new HashMap<>();
    private final java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(3);
    private final Handler redraw=new Handler(Looper.getMainLooper());
    private void openGroup(Group g){editingGroup="";room=g.id;show(3);}
    private void home(){room="";editingGroup="";useApi=false;show(0);}
    private void show(int page){
        if(!authorized)return;
        if(scroll!=null&&tab==0)homeY=scroll.getScrollY();
        if(root.getWindowToken()!=null)getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
        if(page==3&&db.group(room)==null)page=0;
        redraw.removeCallbacksAndMessages(null);tab=page;root.removeAllViews();search=null;results=null;chatFeed=null;
        root.setBackground(new Mist());
        if(tab==3){roomView(db.group(room));return;}
        LinearLayout header=row();pad(header,14,7,12,7);
        if(tab==0){
            LinearLayout brand=row();
            brand.addView(line("工作台",18,0xff131929,true));sep(brand,4);
            TextView version=versionButton();version.setText("3.4");version.setTextColor(BLUE);version.setTextSize(12);
            version.setMinHeight(0);pad(version,0,0,0,0);brand.addView(version,lp(28,36));
            brand.setOnClickListener(v->version.performClick());header.addView(brand,flex());
            header.addView(tool(3,"分配任务",()->show(1)),lp(32,33));sep(header,6);
            header.addView(tool(4,"任务列表",()->show(2)),lp(32,33));sep(header,6);
            header.addView(tool(5,"群聊列表",()->{filter="群聊";query="";homeY=0;scroll.scrollTo(0,0);show(0);}),lp(32,33));sep(header,6);
            LinearLayout order=row();order.setGravity(Gravity.CENTER);order.setBackground(touch(0x75cfe0ff,22,0xffabbfea));
            order.addView(new DeskIcon(this,8,BLUE),lp(14,14));sep(order,4);
            String[] sorts={"最近","名称","用量"};
            TextView by=line(sorts[sort],13,BLUE,true);order.addView(by);order.setContentDescription("排列顺序");
            order.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("排列顺序").setItems(new String[]{"最近打开在前","按名称排列","按已用比例从低到高"},(d,i)->{
                sort=i;db.sp.edit().putInt("order26",i).apply();render();by.setText(sorts[sort]);scroll.scrollTo(0,0);
            }).show());header.addView(order,lp(65,34));sep(header,6);
            header.addView(tool(6,"添加账号或建群",this::addMenu),lp(35,35));
        }else{
            if(tab==1||tab==2)header.addView(link("‹ 返回",v->home()));
            header.addView(line(tab==4?"联系人":tab==5?"我":tab==1?"任务分工":"任务记录",19,NIGHT,true),flex());
            if(tab==4)header.addView(tool(6,"添加账号或建群",this::addMenu),lp(36,36));
            else header.addView(versionButton());
        }
        root.addView(header,lp(M,W));
        if(tab==0)toolsRow();
        scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(true);
        body=stack();body.setFocusableInTouchMode(true);pad(body,12,3,12,9);
        scroll.addView(body,new ScrollView.LayoutParams(M,W));root.addView(scroll,stretch());
        if(tab==0)accounts();else if(tab==1)compose();else if(tab==2)tasks();else if(tab==4)contacts();else personal();
        LinearLayout nav=row();pad(nav,12,6,12,7);nav.setBackgroundColor(0xcefbfdff);
        int[] tabs={0,4,5};String[] names={"消息","联系人","我"};
        for(int i=0;i<3;i++){
            final int dest=tabs[i];boolean current=dest==(tab==1||tab==2?0:tab);int color=current?BLUE:0xff55687c;
            LinearLayout b=stack();b.setGravity(Gravity.CENTER);b.setBackground(touch(current?WHITE:0,15,0));
            b.addView(new DeskIcon(this,i,color),lp(22,22));gap(b,3);TextView navName=line(names[i],12,color,current);navName.setGravity(Gravity.CENTER);b.addView(navName,lp(M,W));b.setFocusable(true);
            b.setOnClickListener(v->{if(tab==dest)scroll.smoothScrollTo(0,0);else show(dest);});
            nav.addView(b,new LinearLayout.LayoutParams(0,dp(50),1));
        }
        root.addView(nav,lp(M,W));body.requestFocus();
        if(tab==0&&homeY>0)scroll.post(()->{if(tab==0)scroll.scrollTo(0,homeY);});
    }
    private View tool(int k,String desc,Runnable action){
        DeskIcon b=new DeskIcon(this,k,k==6?0xff121c32:0xff566580);b.setContentDescription(desc);b.setFocusable(true);
        pad(b,8,8,8,8);b.setBackground(touch(0xeaffffff,k==6?22:9,0x99ffffff));b.setOnClickListener(v->action.run());return b;
    }
    private void addMenu(){
        new AlertDialog.Builder(this).setTitle("添加").setItems(new String[]{"添加账号","创建群聊","分配任务","查看任务"},(d,i)->{
            if(i==0)addSite();else if(i==1)editGroup(null);else show(i-1);
        }).show();
    }
    private void option(String title,String detail,Runnable go){
        LinearLayout line=row();pad(line,13,12,12,12);line.setBackground(touch(0xeaffffff,15,0xbbffffff));
        line.addView(line(title,15,Grants.INK,true),flex());line.addView(line(detail,12,MUTED,false));sep(line,8);line.addView(line("›",19,MUTED,false));
        line.setOnClickListener(v->go.run());body.addView(line,lp(M,W));gap(body,7);
    }
    private void personal(){
        option("密钥管理","管理员登录 · 发码记录",()->startActivity(new Intent(this,Manager.class)));
        option("工作台授权","已激活",this::licenseMenu);
        option("账号同步",autoCards()?"已开启":"未开启",()->syncChoice(()->show(5),true));
        option("分配任务","选择成员",()->show(1));option("任务列表",db.pending()+" 项待办",()->show(2));
        option("使用说明","版本 3.4",this::help);
    }
    private void contacts(){
        option("创建群聊",db.groups.size()+" 个群聊",()->editGroup(null));
        for(int i=0;i<Sites.NAMES.length;i++){
            final int k=i;int n=0;for(Member m:db.members)if(m.site==i)n++;
            LinearLayout top=row();top.addView(line(Sites.NAMES[i]+"  ·  "+n,14,NIGHT,true),flex());
            top.addView(Grants.action(this,"＋ 添加",BLUE,0,()->edit(k,null)));body.addView(top,lp(M,W));
            for(Member m:db.members)if(m.site==i){
                LinearLayout each=row();each.setBackground(touch(0xe6ffffff,13,0));pad(each,10,7,6,7);
                View photo=AccountTile.portrait(this,m,18);photo.setOnClickListener(v->identity(m));each.addView(photo,lp(37,37));sep(each,10);
                LinearLayout names=stack();names.addView(line(m.display(),15,Grants.INK,true));
                if(!m.hint().isEmpty()){gap(names,3);names.addView(line(m.hint(),12,MUTED,false));}
                each.addView(names,flex());each.addView(Grants.action(this,"管理",BLUE,0,()->memberMenu(m)));
                each.setOnClickListener(v->open(m,null));body.addView(each,lp(M,W));gap(body,5);
            }
        }
    }
    private void title(String s,String note){
        gap(body,9);body.addView(label(s,23,INK,true));gap(body,6);
        TextView hint=label(note,13,MUTED,false);hint.setLineSpacing(dp(2),1);body.addView(hint,lp(M,W));gap(body,16);
    }
    private View avatar(Member m,int size){
        if(!m.photoData().isEmpty()||m.site==0)return AccountTile.portrait(this,m,size);
        TextView v=label(Sites.GLYPHS[m.site],size,Sites.COLORS[m.site],true);
        v.setGravity(Gravity.CENTER);v.setBackground(shape(Sites.TINTS[m.site],size>16?15:10,0));return v;
    }
    private TextView pill(String text,int color,int bg){
        TextView v=line(text,11,color,true);v.setBackground(shape(bg,8,0));pad(v,7,4,7,4);return v;
    }
    private TextWatcher changes(java.util.function.Consumer<String> fn){return new TextWatcher(){
        public void beforeTextChanged(CharSequence a,int b,int c,int d){}
        public void afterTextChanged(Editable s){}
        public void onTextChanged(CharSequence a,int b,int c,int d){fn.accept(a.toString());}
    };}
    private void toolsRow(){
        LinearLayout r=row();r.setBackground(shape(0xbeffffff,17,0x99ffffff));pad(r,12,0,10,0);
        r.addView(new DeskIcon(this,7,0xff8391a5),lp(16,16));sep(r,6);
        search=input("搜索对话、账号或群聊",1,1);search.setTextSize(14);search.setMinHeight(0);search.setBackgroundColor(0);search.setText(query);
        pad(search,0,0,0,0);search.setGravity(Gravity.CENTER_VERTICAL);
        search.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);search.setSaveEnabled(false);
        search.setOnEditorActionListener((v,k,e)->{getSystemService(InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(),0);return true;});
        search.addTextChangedListener(changes(t->{query=t;redraw.removeCallbacksAndMessages(null);redraw.postDelayed(()->{if(tab==0&&authorized){render();scroll.scrollTo(0,0);}},130);}));
        r.addView(search,new LinearLayout.LayoutParams(0,dp(40),1));LinearLayout.LayoutParams margins=lp(M,W);
        margins.setMargins(dp(12),0,dp(12),dp(8));root.addView(r,margins);
        HorizontalScrollView bar=new HorizontalScrollView(this);bar.setHorizontalScrollBarEnabled(false);
        bar.setBackground(shape(0xabffffff,19,0xbbffffff));bar.setClipToOutline(true);
        LinearLayout chips=row();pad(chips,6,4,6,4);
        ArrayList<String> tags=new ArrayList<>(Arrays.asList("全部","群聊","Muse","在线"));for(int si=1;si<Sites.NAMES.length;si++)tags.add(Sites.NAMES[si]);tags.add("已标登录");
        for(String name:tags){
            boolean active=filter.equals(name);
            TextView chip=button(name,active?BLUE:MUTED,active?WHITE:0,v->{
                filter=name;for(int k=0;k<chips.getChildCount();k++){
                    View child=chips.getChildAt(k);if(child instanceof TextView){boolean on=child==v;((TextView)child).setTextColor(on?BLUE:MUTED);child.setBackground(touch(on?WHITE:0,13,0));}}
                render();scroll.scrollTo(0,0);bar.smoothScrollTo(v.getLeft()-(bar.getWidth()-v.getWidth())/2,0);
            });
            chip.setTextSize(13);chip.setBackground(touch(active?WHITE:0,13,0));pad(chip,12,0,12,0);chips.addView(chip,lp(W,32));sep(chips,4);
            if(active)bar.post(()->bar.scrollTo(chip.getLeft()-(bar.getWidth()-chip.getWidth())/2,0));
        }
        bar.addView(chips);root.addView(bar,margins);
    }
    private void accounts(){
        results=stack();body.addView(results,lp(M,W));render();
    }
    private void licenseMenu(){
        new AlertDialog.Builder(this).setTitle("工作台授权").setMessage("已激活。退出授权只会移除工作台登录凭证，保留本机群聊及网页账号。")
        .setPositiveButton("退出授权",(d,w)->{authTimer.removeCallbacks(poll);epoch++;busy=false;Auth.file(this).delete();activation("");})
        .setNeutralButton("管理密钥",(d,w)->startActivity(new Intent(this,Manager.class))).setNegativeButton("关闭",null).show();
    }
    private static boolean pin(Object o){return o instanceof Group?((Group)o).pinned:((Member)o).pinned;}
    private static long moment(Object o){return o instanceof Group?((Group)o).updated:((Member)o).opened;}
    private static String nameOf(Object o){return o instanceof Group?((Group)o).name:((Member)o).title;}
    private static int usage(Object o){return o instanceof Group||((Member)o).percent()<0?10100:(int)Math.round(((Member)o).percent()*100);}
    private boolean matches(String text){return text.toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT));}
    private boolean findInGroup(Group g){
        if(matches(g.name+" "+g.draft))return true;
        for(String id:g.roles.keySet()){Member m=db.get(id);if(m!=null&&matches(m.display()+" "+m.title+" "+g.roles.get(id)))return true;}
        for(Job j:db.jobs)if(j.group.equals(g.id)&&matches(j.body+" "+j.reply))return true;
        return false;
    }
    private void render(){
        if(authorized&&(tab==4||tab==5)){show(tab);return;}if(results==null||!authorized||tab!=0)return;results.removeAllViews();cards.clear();networkDown=Badge.disconnected(this);ArrayList<Object> items=new ArrayList<>();
        if(filter.equals("Muse")||filter.equals("在线")){
            lastCount=0;for(Member m:db.members)if((filter.equals("在线")||m.site==0)&&!networkDown&&autoCards()&&m.badge.recent(System.currentTimeMillis()))lastCount++;
        }
        if(filter.equals("全部")||filter.equals("群聊"))for(Group g:db.groups)if(findInGroup(g))items.add(g);
        for(Member m:db.members){
            if(!(filter.equals("全部")||filter.equals(Sites.NAMES[m.site])||(filter.equals("在线")&&autoCards()&&!networkDown&&m.badge.recent(System.currentTimeMillis()))||(filter.equals("已标登录")&&m.signedIn)))continue;
            boolean ok=matches(m.heading()+" "+m.tag()+" "+m.hint()+" "+m.title+" "+Sites.NAMES[m.site]+" "+m.role);
            if(!ok)for(Job j:db.jobs)if(j.owner.equals(m.id)&&matches(j.body+" "+j.reply)){ok=true;break;}
            if(ok)items.add(m);
        }
        items.sort((a,b)->{
            int c=Boolean.compare(pin(b),pin(a));if(c!=0)return c;
            if(sort==1)return nameOf(a).compareToIgnoreCase(nameOf(b));
            if(sort==2&&usage(a)!=usage(b))return Integer.compare(usage(a),usage(b));
            return Long.compare(moment(b),moment(a));
        });
        for(Object item:items){if(item instanceof Group)groupCard((Group)item);else memberCard((Member)item);gap(results,8);}
        if(items.isEmpty()){
            LinearLayout empty=stack();empty.setGravity(Gravity.CENTER);pad(empty,12,32,12,24);panel(empty);
            String msg=filter.equals("在线")?"暂无近期确认在线的账号":!query.trim().isEmpty()?"没有匹配的会话":filter.equals("群聊")?"还没有群聊":filter.equals("已标登录")?"尚未标记登录账号":"还没有对应的账号";
            empty.addView(label(msg,17,INK,true));gap(empty,12);
            if(!query.isEmpty())empty.addView(link("清空搜索",v->search.setText("")));
            else if(filter.equals("在线"))empty.addView(link("查看全部账号",v->{filter="全部";show(0);}));
            else if(filter.equals("群聊"))empty.addView(primary("创建第一个群聊",v->editGroup(null)));
            else if(filter.equals("已标登录"))empty.addView(link("查看标记方法",v->info("标记登录","在官网登录后，点网页右上角 ⋮，选择「我已登录，标记并返回」。")));
            else empty.addView(primary("添加账号",v->addSite()));
            results.addView(empty,lp(M,W));
        }
    }
    private final ArrayList<AccountTile> cards=new ArrayList<>();
    private final Runnable cardClock=new Runnable(){
        public void run(){
            if(!active)return;
            if(authorized&&tab==0){
                long now=System.currentTimeMillis();boolean down=Badge.disconnected(Main.this);
                for(AccountTile tile:cards)tile.refresh(now,down);
                if(filter.equals("在线")||filter.equals("Muse")){
                    int n=0;for(Member m:db.members)if((filter.equals("在线")||m.site==0)&&!down&&autoCards()&&m.badge.recent(now))n++;
                    if(n!=lastCount)render();
                }
            }
            authTimer.postDelayed(this,10000);
        }
    };
    private boolean autoCards(){return db.sp.getBoolean("read31",false);}
    private boolean networkDown;
    private int lastCount;
    private int photoCode=487;
    private String choosing="";
    private void memberCard(Member m){
        AccountTile card=new AccountTile(this,m,autoCards(),pipes.containsKey(m.id),networkDown,
            ()->open(m,null),()->identity(m),()->memberMenu(m),()->cardDetails(m));
        card.pin.setOnClickListener(v->{m.pinned=!m.pinned;db.save();render();});cards.add(card);results.addView(card.root,lp(M,W));
    }
    private void identity(Member m){
        LinearLayout f=formBox();
        f.addView(label("AI 名字",14,INK,true));gap(f,6);
        EditText ai=field26(f,"如 小白、松果",m.alias,24);
        f.addView(label("留空时优先用网页明确提供的 AI 名字。没有名字时显示备注或固定编号。",13,MUTED,false));gap(f,9);
        f.addView(label("账号备注",14,INK,true));gap(f,6);
        EditText title=field26(f,"自定义备注，不要填密码",m.title,72);
        LinearLayout images=row();View pic=AccountTile.portrait(this,m,23);
        images.addView(pic,lp(48,48));sep(images,9);
        CheckBox reset=new CheckBox(this);reset.setText("恢复自动头像");reset.setTextColor(INK);reset.setTextSize(14);
        if(!m.photo.isEmpty())images.addView(reset,flex());else images.addView(label("下方可从相册选一张头像",13,MUTED,false),flex());
        f.addView(images,lp(M,W));gap(f,6);
        ScrollView sv=new ScrollView(this);sv.addView(f);
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle(m.tag()+"  ·  名字和头像").setView(sv)
          .setNeutralButton("选头像",null).setNegativeButton("取消",null).setPositiveButton("保存",null).create();
        dlg.setOnShowListener(x->{
            for(int which:new int[]{-1,-3})dlg.getButton(which).setOnClickListener(v->{
                if(!authorized||m!=db.get(m.id))return;
                String name=title.getText().toString().trim();
                if(name.isEmpty()||db.taken(name,m)){title.setError("请填未使用的账号备注");return;}
                m.hideIdentity=false;m.alias=ai.getText().toString().trim();m.title=name;if(reset.isChecked())m.photo="";
                db.save();dlg.dismiss();render();
                if(which==-3){
                    try{
                        choosing=m.id;
                        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),photoCode);
                    }catch(ActivityNotFoundException e){choosing="";pop("未找到系统图片选择器");}
                }
            });
        });dlg.show();
    }
    private void cardDetails(Member m){
        StringBuilder t=new StringBuilder();
        t.append(m.tag()).append("  ·  ").append(m.hideIdentity?"待重新确认":m.title).append("\n");
        if(!m.hint().isEmpty())t.append("网页账号  ").append(m.hint()).append("\n");
        if(!m.badge.get("agent").isEmpty()&&!m.hint().equals(m.badge.get("agent")))t.append("Muse 邮箱  ").append(m.badge.get("agent")).append("\n");
        if("1".equals(m.badge.get("multi")))t.append("同时出现多个账号，已暂停更新。请点开当前账号的资料。\n");
        if(m.hideIdentity)t.append("检测到账号变化，原名字和头像已隐藏。点头像重新确认。\n");
        if(!m.badge.get("name").isEmpty())t.append("网页 AI 名字  ").append(m.badge.get("name")).append("\n");
        String last=m.badge.get("state");
        t.append(m.badge.at("state")>0?("上次检查  "+stamp.format(new Date(m.badge.at("state")))+"  "+("in".equals(last)?"已登录":"out".equals(last)?"需登录":"error".equals(last)?"未连接":"待确认")):"还没有检查记录");
        t.append("\n绿点表示两分钟内在官网确认过登录。灰点表示待确认，橙点表示需要登录或连接异常。手动标记不会点亮绿灯。");
        if(m.site==0){
            t.append("\n\n");
            String[] keys={"used","video","extra","reset"},labels={"本周已用","视频剩余","额外词元","重置时间"};
            for(int i=0;i<keys.length;i++){
                String k=keys[i],v=m.value(k);
                t.append(labels[i]).append("  ");
                if(v.isEmpty())t.append("未读取");
                else t.append(v).append(i==0?"%":i==1?" 次":"").append(m.manual(k)?"   手记 ":"   网页 ").append(stamp.format(new Date(m.when(k))));
                t.append("\n");
            }
            t.append("\n打开 Muse，登录后看顶部账号栏。头像菜单或设置里显示的账号和用量会自动检查。视频次数需在网页明确显示时才能读取。缺失项会保留上次记录。");
        }
        t.append("\n\n只检查当前打开的网页。换账号请新建账号位，避免混用旧记录。");
        new AlertDialog.Builder(this).setTitle(m.heading()).setMessage(t.toString())
            .setPositiveButton(autoCards()?"打开官网":"开启同步",(d,w)->{if(autoCards())open(m,null);else syncChoice(()->open(m,null),false);})
            .setNeutralButton("手动记录",(d,w)->quota(m)).setNegativeButton("关闭",null).show();
    }
    private void syncChoice(Runnable after,boolean closing){
        if(closing&&autoCards()){
            new AlertDialog.Builder(this).setTitle("关闭所有账号同步？")
                .setMessage("将清除本机从网页识别的名字、头像、登录状态和用量。手动设置、网页登录和群聊会保留。")
                .setNegativeButton("取消",null).setPositiveButton("关闭并清除",(d,i)->{
                    for(Member m:db.members)m.badge=new Badge();db.sp.edit().putBoolean("read31",false).apply();
                    db.save();render();
                }).show();return;
        }
        new AlertDialog.Builder(this).setTitle("在本机同步账号卡片")
          .setMessage("只在当前打开的官方网址检查登录标志。Muse 还会尝试识别页面上可见的 AI 名字、头像、打码邮箱、每周用量、视频次数和额外词元。\n\n登录后查看顶部的账号和状态。打开 Muse 菜单 → 设置查看额度，页面出现数字时自动检查，点「切换」回列表。识别不到的项目可点头像或用量区补充。\n\n这些信息只保存在手机，不上传给授权服务。可从账号菜单关闭并清除。")
          .setPositiveButton("开启同步",(d,i)->{db.sp.edit().putBoolean("read31",true).apply();render();after.run();})
          .setNegativeButton("仅手动",(d,i)->{db.sp.edit().putBoolean("read31",false).apply();render();after.run();}).show();
    }
    private void memberMenu(Member m){
        new AlertDialog.Builder(this).setTitle(m.heading()+" · "+m.tag()).setItems(new String[]{
            "AI 名字和头像","登录和用量详情","手动记录用量",m.pinned?"取消置顶":"置顶会话","账号备注和分工","加入群聊","API 设置",
            m.signedIn?"取消登录标记":"手动标记已登录",autoCards()?"关闭所有账号同步":"开启账号同步","清除本卡网页记录",db.sp.getBoolean("picture32",false)?"关闭本机头像截取":"启用本机头像截取","移除账号"},(d,i)->{
            switch(i){
                case 0:identity(m);break;
                case 1:cardDetails(m);break;
                case 2:quota(m);break;
                case 3:m.pinned=!m.pinned;db.save();render();break;
                case 4:edit(m.site,m);break;
                case 5:join(m);break;
                case 6:apiSettings(m);break;
                case 7:m.signedIn=!m.signedIn;db.save();render();break;
                case 8:syncChoice(()->{},true);break;
                case 9:new AlertDialog.Builder(this).setTitle("清除 "+m.tag()+" 的同步记录？").setMessage("网页登录和手动设置会保留。")
                    .setNegativeButton("取消",null).setPositiveButton("清除",(dd,k)->{m.badge=new Badge();db.save();render();}).show();break;
                case 10:
                    if(db.sp.getBoolean("picture32",false)){
                        db.sp.edit().putBoolean("picture32",false).apply();
                        for(Member person:db.members)if("window".equals(person.badge.get("source"))){
                            person.badge.values.remove("avatar");person.badge.values.remove("avatarAt");person.badge.values.remove("source");
                        }
                        db.save();render();pop("已关闭并清除截取的头像");
                    }else{
                        db.sp.edit().remove("picture32").apply();pop("下次打开已启用同步的 Muse 时可选择允许");
                    }break;
                default:remove(m);
            }
        }).show();
    }
    private EditText field26(LinearLayout box,String hint,String value,int length){
        EditText e=input(hint,1,1);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(length)});e.setText(value);e.setSaveEnabled(false);
        box.addView(e,lp(M,W));gap(box,10);return e;
    }
    private void form(String heading,LinearLayout contents,String ok,RunnableWithDialog callback){
        ScrollView sv=new ScrollView(this);sv.addView(contents);
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle(heading).setView(sv).setNegativeButton("取消",null).setPositiveButton(ok,null).create();
        dlg.setOnShowListener(x->dlg.getButton(-1).setOnClickListener(v->{if(authorized)callback.run(dlg);}));dlg.show();
    }
    private interface RunnableWithDialog{void run(AlertDialog dlg);}
    private LinearLayout formBox(){LinearLayout x=stack();pad(x,21,14,21,4);return x;}
    private void quota(Member m){
        LinearLayout f=formBox();f.addView(label("按平台显示手动记录。数据有更新时，优先显示最近一次。",13,MUTED,false));gap(f,12);
        if(m.hideOldNotes){f.addView(label("原手记已隐藏。请核对账号，再保存新记录。",13,WARN,false));gap(f,8);}
        EditText used=field26(f,"已使用百分比（0 到 100）",m.hideOldNotes||m.used<0?"":String.valueOf(m.used),3);used.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText reset=field26(f,"重置日期，如 1 月 3 日",m.hideOldNotes?"":m.reset,20);
        EditText extra=field26(f,m.site==0?"额外词元，如 1 亿词元":"额外用量或剩余次数（选填）",m.hideOldNotes?"":m.extra,70);
        EditText videos=field26(f,"剩余视频次数（可填 0）",m.hideOldNotes?"":m.videos,6);videos.setInputType(InputType.TYPE_CLASS_NUMBER);
        if(m.site!=0)videos.setVisibility(View.GONE);
        if(m.noted>0)f.addView(label("上次记录 "+stamp.format(new Date(m.noted)),12,MUTED,false));
        form("用量手记",f,"保存",d->{int n=-1;
            if(used.length()>0)try{n=Integer.parseInt(used.getText().toString());if(n<0||n>100)throw new Exception();}catch(Exception ex){used.setError("请填 0 至 100");return;}
            if(!videos.getText().toString().matches("[0-9]{0,6}")){videos.setError("请填写次数");return;}
            m.saveNotes(n,reset.getText().toString().trim(),extra.getText().toString().trim(),videos.getText().toString(),System.currentTimeMillis());db.save();d.dismiss();render();});
    }

    private String groupPreview(Group g) {
        if(!g.draft.trim().isEmpty())return "草稿 · "+g.draft;
        Job last=null;
        for(Job j:db.jobs)if(g.id.equals(j.group)&&(last==null||Math.max(j.time,j.replied)>Math.max(last.time,last.replied)))last=j;
        if(last!=null){Member who=db.get(last.owner);
            return last.reply.isEmpty()?"我 · "+last.summary:(who==null?"成员":who.display())+" · "+last.reply;}
        StringBuilder b=new StringBuilder();for(String id:g.roles.keySet()){Member a=db.get(id);if(a!=null){if(b.length()>0)b.append("、");b.append(a.display());}}
        return b.length()==0?"点击添加成员":b.toString();
    }
    private View collage(Group g){
        LinearLayout grid=stack();grid.setGravity(Gravity.CENTER);grid.setBackground(shape(0xffe1edeb,13,0));
        ArrayList<String> ids=new ArrayList<>(g.roles.keySet());
        for(int i=0;i<2;i++){LinearLayout r=row();for(int j=0;j<2;j++){int q=i*2+j;
            Member m=q<ids.size()?db.get(ids.get(q)):null;
            View icon=m!=null?avatar(m,11):line("·",13,MUTED,false);if(icon instanceof TextView)((TextView)icon).setGravity(Gravity.CENTER);
            r.addView(icon,lp(20,20));if(j==0)sep(r,1);}
            grid.addView(r);if(i==0)gap(grid,1);}
        return grid;
    }
    private void groupCard(Group g){
        LinearLayout tile=row();tile.setBackground(touch(0xdaffffff,17,0xd0ffffff));pad(tile,12,12,10,12);tile.setFocusable(true);
        tile.setOnClickListener(v->openGroup(g));tile.setOnLongClickListener(v->{groupMenu(g);return true;});
        tile.addView(collage(g),lp(44,44));sep(tile,10);
        LinearLayout x=stack(),a=row();a.addView(line(g.name,16,Grants.INK,true),flex());sep(a,4);
        a.addView(pill("群("+g.roles.size()+")",ACCENT,MINT));sep(a,6);
        a.addView(line(new SimpleDateFormat("HH:mm",Locale.CHINA).format(new Date(g.updated)),12,MUTED,false));
        x.addView(a,lp(M,W));gap(x,3);LinearLayout lower=row();
        lower.addView(line(groupPreview(g),13,MUTED,false),flex());
        TextView pin=Grants.action(this,g.pinned?"已置顶":"置顶",g.pinned?BLUE:MUTED,0,()->{g.pinned=!g.pinned;db.save();render();});pin.setTextSize(11);
        lower.addView(pin,lp(W,27));x.addView(lower,lp(M,W));
        tile.addView(x,flex());results.addView(tile,lp(M,W));
    }
    private void join(Member m){
        ArrayList<String> options=new ArrayList<>();options.add("创建新群聊");
        ArrayList<Group> choices=new ArrayList<>();
        for(Group g:db.groups)if(!g.roles.containsKey(m.id)){options.add(g.name);choices.add(g);}
        new AlertDialog.Builder(this).setTitle("将 "+m.display()+" 加入群聊").setItems(options.toArray(new String[0]),(d,i)->{
            if(i==0)editGroup(null,m);else{Group g=choices.get(i-1);g.roles.put(m.id,m.role);g.updated=System.currentTimeMillis();db.save();openGroup(g);}
        }).show();
    }
    private void editGroup(Group group){editGroup(group,null);}
    private void editGroup(Group group,Member preselect){
        if(db.members.isEmpty()){pop("请先添加账号");addSite();return;}
        LinearLayout box=formBox();
        EditText name=field26(box,"群名称，如 短视频创作组",group==null?"":group.name,36);
        TextView count=label("",14,ACCENT,true);box.addView(count);gap(box,7);
        box.addView(label("勾选成员后，可分别填写群内分工。",13,MUTED,false));gap(box,12);
        LinkedHashMap<Member,CheckBox> chosen=new LinkedHashMap<>();HashMap<Member,EditText> duties=new HashMap<>();
        Runnable update=()->{int n=0;for(CheckBox ck:chosen.values())if(ck.isChecked())n++;count.setText("已选 "+n+" 个账号");};
        for(Member a:db.members){
            CheckBox ck=new CheckBox(this);ck.setText(a.display());ck.setTextColor(INK);ck.setTextSize(15);ck.setMinHeight(dp(44));
            ck.setChecked(group==null?a==preselect:group.roles.containsKey(a.id));box.addView(ck,lp(M,W));chosen.put(a,ck);
            EditText role=field26(box,"分工，如 查资料、写稿、审校",group!=null&&group.roles.containsKey(a.id)?group.roles.get(a.id):a.role,120);
            role.setVisibility(ck.isChecked()?View.VISIBLE:View.GONE);duties.put(a,role);
            ck.setOnCheckedChangeListener((v,on)->{role.setVisibility(on?View.VISIBLE:View.GONE);update.run();});
        }update.run();
        form(group==null?"创建群聊":"群名、成员与分工",box,group==null?"创建":"保存",d->{
            String title=name.getText().toString().trim();if(title.isEmpty()){name.setError("请输入群名");return;}
            for(Group item:db.groups)if(group!=item&&item.name.equalsIgnoreCase(title)){name.setError("群名已存在");return;}
            LinkedHashMap<String,String> roles=new LinkedHashMap<>();for(Member a:db.members)if(chosen.get(a).isChecked())roles.put(a.id,duties.get(a).getText().toString().trim());
            if(roles.isEmpty()){pop("至少选择一个参与账号");return;}
            Group g=group==null?new Group(title):group;g.name=title;g.roles.clear();g.roles.putAll(roles);g.updated=System.currentTimeMillis();
            if(group==null)db.groups.add(0,g);db.save();d.dismiss();query="";filter="群聊";openGroup(g);
        });
    }
    private void groupMenu(Group g){
        new AlertDialog.Builder(this).setTitle(g.name).setItems(new String[]{"管理成员与分工",g.pinned?"取消置顶":"置顶群聊","配置成员 API","解散本机群聊"},(d,i)->{
            if(i==0)editGroup(g);else if(i==1){g.pinned=!g.pinned;db.save();if(tab==0||tab==4)render();else pop(g.pinned?"已置顶":"已取消置顶");}
            else if(i==2)pickApi(g);else new AlertDialog.Builder(this).setTitle("解散「"+g.name+"」？").setMessage("删除群和群草稿，成员账号不变。已生成的任务和回复仍保留在任务板。")
             .setNegativeButton("取消",null).setPositiveButton("解散",(dd,k)->{db.deleteGroup(g);home();}).show();
        }).show();
    }
    private final LinkedHashMap<String,String> targets=new LinkedHashMap<>();
    private String editingGroup="";
    private boolean useApi=false;
    private TextView counter,mode,go;
    private EditText composeBox;
    private void roomView(Group g){
        if(!g.id.equals(editingGroup)){editingGroup=g.id;targets.clear();targets.putAll(g.roles);useApi=false;}
        else{targets.keySet().retainAll(g.roles.keySet());}
        LinearLayout bar=row();pad(bar,6,6,6,6);
        TextView back=link("‹ 会话",v->home());bar.addView(back);LinearLayout names=stack();names.addView(line(g.name,18,INK,true),lp(M,W));gap(names,3);
        names.addView(line(g.roles.size()+" 个成员 · 查看分工",12,ACCENT,false));names.setOnClickListener(v->editGroup(g));bar.addView(names,flex());
        TextView menu=link("⋮",v->groupMenu(g));menu.setTextSize(23);menu.setContentDescription("群设置");bar.addView(menu,lp(44,48));root.addView(bar,lp(M,W));
        HorizontalScrollView strip=new HorizontalScrollView(this);strip.setHorizontalScrollBarEnabled(false);LinearLayout r=row();pad(r,14,2,10,10);
        for(String id:g.roles.keySet()){
            Member a=db.get(id);if(a==null)continue;
            LinearLayout tag=row();tag.setBackground(touch(WHITE,15,0));pad(tag,6,5,11,5);tag.addView(avatar(a,14),lp(30,30));sep(tag,7);
            LinearLayout sub=stack();TextView n=line(a.heading(),13,INK,true);n.setMaxWidth(dp(125));sub.addView(n,lp(W,W));gap(sub,2);
            String duty=g.roles.get(id);TextView desc=line(duty.isEmpty()?a.tag():a.tag()+" · "+duty,11,MUTED,false);desc.setMaxWidth(dp(125));sub.addView(desc,lp(W,W));tag.addView(sub,lp(W,W));
            tag.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(a.display()).setItems(new String[]{"打开此账号网页","只分配给此账号","群内分工","API 设置"},(d,i)->{
                if(i==0)open(a,null);else if(i==1){targets.clear();targets.put(a.id,g.roles.get(a.id));updateComposer();composeBox.requestFocus();}
                else if(i==2)editGroup(g);else apiSettings(a);
            }).show());r.addView(tag);sep(r,7);
        }
        r.addView(button("＋ 成员",ACCENT,WHITE,v->editGroup(g)));strip.addView(r);root.addView(strip,lp(M,W));
        scroll=new ScrollView(this);scroll.setFillViewport(true);chatFeed=stack();body=chatFeed;body.setFocusableInTouchMode(true);pad(body,14,7,14,12);
        scroll.addView(chatFeed,new ScrollView.LayoutParams(M,W));root.addView(scroll,stretch());
        LinearLayout composer=stack();composer.setBackgroundColor(WHITE);pad(composer,14,2,14,12);
        LinearLayout ops=row();counter=link("",v->recipients(g));pad(counter,3,0,3,0);counter.setGravity(Gravity.CENTER_VERTICAL);
        mode=button("网页模式",BLUE,MINT,v->chooseMode(g));pad(mode,10,0,10,0);
        ops.addView(counter,flex());ops.addView(mode,lp(W,37));composer.addView(ops,lp(M,W));gap(composer,4);
        LinearLayout entry=row();composeBox=input("给群成员分配任务…",1,4);composeBox.setText(g.draft);composeBox.setSelection(g.draft.length());composeBox.setSaveEnabled(false);composeBox.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8000)});
        composeBox.addTextChangedListener(changes(text->db.saveGroupDraft(g,text)));
        entry.addView(composeBox,flex());sep(entry,8);go=primary("分配",v->post(g));entry.addView(go,lp(W,48));
        composer.addView(entry,lp(M,W));root.addView(composer,lp(M,W));updateComposer();body.requestFocus();feed(g,true);
    }
    private void updateComposer(){
        if(tab!=3||counter==null)return;
        counter.setText("收件人  "+targets.size()+" 人  ·  调整分工");
        mode.setText(useApi?"API 群发 ﹀":"网页模式 ﹀");go.setText(useApi?"发送":"分配");
    }
    private void recipients(Group g){
        LinearLayout box=formBox();box.addView(label("仅本次任务生效。可给每个人补充不同要求。",13,MUTED,false));gap(box,8);
        LinkedHashMap<Member,CheckBox> choose=new LinkedHashMap<>();HashMap<Member,EditText> roles=new HashMap<>();
        LinearLayout head=row();head.addView(link("全选",v->{for(CheckBox ck:choose.values())ck.setChecked(true);}));
        head.addView(link("清空",v->{for(CheckBox ck:choose.values())ck.setChecked(false);}));box.addView(head);
        for(String id:g.roles.keySet()){
            Member a=db.get(id);if(a==null)continue;CheckBox ck=new CheckBox(this);ck.setText(a.display()+" · "+(pipes.containsKey(id)?"API 已配置":"网页"));ck.setTextColor(INK);ck.setMinHeight(dp(42));ck.setChecked(targets.containsKey(id));box.addView(ck);choose.put(a,ck);
            EditText role=field26(box,"本次分工（选填）",targets.getOrDefault(id,g.roles.get(id)),200);roles.put(a,role);role.setVisibility(ck.isChecked()?View.VISIBLE:View.GONE);
            ck.setOnCheckedChangeListener((v,on)->role.setVisibility(on?View.VISIBLE:View.GONE));
        }
        form("选择收件人",box,"确定",d->{LinkedHashMap<String,String> picked=new LinkedHashMap<>();
            for(Member a:choose.keySet())if(choose.get(a).isChecked())picked.put(a.id,roles.get(a).getText().toString().trim());
            if(picked.isEmpty()){pop("请至少选择一人");return;}targets.clear();targets.putAll(picked);d.dismiss();updateComposer();
        });
    }

    private void apiSettings(Member m){
        if(m.site==0){info("Muse 使用网页","此版本没有连接 Muse 对话 API。可在群内分配任务后打开网页发送。");return;}
        LinearLayout f=formBox();Direct old=pipes.get(m.id);
        String where=Direct.NAMES[m.site];
        f.addView(label("接口直连 "+where+"。请使用你自己的 API 密钥。仅留在本次工作台会话内，不与网页登录互通。模型调用可能收费。",13,MUTED,false));gap(f,14);
        EditText model=field26(f,m.site==2?"模型 ID 或接入点 ID":"模型 ID",old==null?"":old.model,160);
        model.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        EditText secret=field26(f,"粘贴 API Key","",600);secret.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);secret.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle(m.display()+" · "+where).setView(f)
            .setPositiveButton("仅本次使用",null).setNegativeButton("取消",null)
            .setNeutralButton("清除配置",(d,w)->{pipes.remove(m.id);if(tab==0||tab==4)render();if(tab==3&&db.group(room)!=null)show(3);}).create();
        dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dlg.setOnShowListener(u->dlg.getButton(-1).setOnClickListener(v->{
            try{
                Direct api=new Direct(m.site,model.getText().toString(),secret.getText().toString());
                if(!authorized)return;
                pipes.put(m.id,api);secret.setText("");dlg.dismiss();pop("已暂存，尚未调用");
                if(tab==0||tab==4)render();if(tab==3&&db.group(room)!=null)show(3);
            }catch(IllegalArgumentException bad){secret.setError("请核对模型 ID 和密钥");}
        }));dlg.show();
    }
    private void pickApi(Group g){
        ArrayList<Member> members=new ArrayList<>();ArrayList<String> names=new ArrayList<>();
        for(String id:g.roles.keySet()){
            Member a=db.get(id);if(a==null)continue;members.add(a);
            names.add(a.display()+" · "+(a.site==0?"仅网页":pipes.containsKey(id)?"已配置":Direct.NAMES[a.site]));
        }
        if(names.isEmpty()){pop("请先加入账号");return;}
        new AlertDialog.Builder(this).setTitle("成员 API 设置").setItems(names.toArray(new String[0]),(d,i)->apiSettings(members.get(i))).setNegativeButton("关闭",null).show();
    }
    private void chooseMode(Group g){
        new AlertDialog.Builder(this).setTitle("本次发送方式").setItems(new String[]{"网页模式 · 逐个粘贴发送","API 群发 · 可能收费","配置成员 API"},(d,i)->{
            if(i==2){pickApi(g);return;}useApi=i==1;updateComposer();
        }).show();
    }
    private void post(Group g){
        if(!authorized||tab!=3||!room.equals(g.id))return;
        String content=composeBox.getText().toString().trim();if(content.isEmpty()){composeBox.setError("请先写下任务");return;}
        if(targets.isEmpty()){pop("请选择收件人");return;}
        LinkedHashMap<String,String> selected=new LinkedHashMap<>(targets);
        if(db.jobs.size()+selected.size()>200){info("任务数量已达上限","请到任务板清理已完成任务。");return;}
        LinkedHashMap<String,Direct> route=new LinkedHashMap<>();
        if(useApi)for(String id:selected.keySet())if(pipes.containsKey(id))route.put(id,pipes.get(id));
        if(!useApi){dispatch(g,content,selected,route);return;}
        if(route.isEmpty()){
            new AlertDialog.Builder(this).setTitle("收件人均未配置 API").setMessage("没有发送。可配置密钥，或改用网页手动发送。")
                .setPositiveButton("配置 API",(d,w)->pickApi(g)).setNegativeButton("取消",null).setNeutralButton("切回网页",(d,w)->{useApi=false;updateComposer();}).show();return;
        }
        StringBuilder review=new StringBuilder("每个接口仅收到本次指令和各自分工，不含其他人的回复。可能产生费用。\n");
        for(String id:selected.keySet()){Member m=db.get(id);Direct dest=route.get(id);
            review.append("\n").append(m.display()).append(" · ").append(dest==null?"网页待手动发送":Direct.NAMES[m.site]+" / "+dest.model);
            if(!selected.get(id).isEmpty())review.append("\n").append(selected.get(id));}
        review.append("\n\n").append(content);
        new AlertDialog.Builder(this).setTitle("确认调用 "+route.size()+" 个 API？").setMessage(review)
            .setNegativeButton("取消",null).setPositiveButton("确认发送",(d,w)->dispatch(g,content,selected,route)).show();
    }
    private void dispatch(Group g,String content,LinkedHashMap<String,String> selected,Map<String,Direct> route){
        if(!authorized||tab!=3||!room.equals(g.id)||!active)return;
        int n=db.assign(g,content,selected);if(n==0){pop("请检查成员和任务数");return;}
        List<Job> created=new ArrayList<>(db.jobs.subList(0,n));
        for(Job j:created){Direct api=route.get(j.owner);if(api!=null){j.api=Direct.NAMES[api.site]+" / "+api.model;j.waiting=true;}}
        db.save();composeBox.setText("");useApi=false;targets.clear();targets.putAll(g.roles);updateComposer();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(composeBox.getWindowToken(),0);
        feed(g,true);
        for(Job j:created){Direct api=route.get(j.owner);if(api==null)continue;
            pool.submit(()->{
                Direct.Result response=api.send(j.body);
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing()||!db.jobs.contains(j))return;
                    j.waiting=false;j.error=response.error;j.reply=response.text;j.done=!response.text.isEmpty();
                    j.replied=System.currentTimeMillis();g.updated=j.replied;db.save();
                    if(!authorized)return;
                    if(tab==3&&room.equals(g.id))feed(g,false);else if(tab==0||tab==4)render();else if(tab==2)show(2);
                });
            });
        }
    }
    private void feed(Group g,boolean bottom){
        if(chatFeed==null||tab!=3||!authorized)return;
        int at=scroll.getScrollY();boolean tail=bottom||chatFeed.getHeight()-scroll.getHeight()-at<dp(125);chatFeed.removeAllViews();
        LinkedHashMap<Long,List<Job>> batches=new LinkedHashMap<>();
        for(Job j:db.jobs)if(g.id.equals(j.group))batches.computeIfAbsent(j.time,k->new ArrayList<>()).add(j);
        if(batches.isEmpty()){
            LinearLayout start=stack();panel(start);pad(start,20,22,20,22);
            start.addView(label("给群成员分配任务",19,INK,true));gap(start,10);
            TextView hint=label("在下方输入任务，点「收件人」分配角色。网页模式需到各自网页粘贴发送，回复可粘贴回群。",14,MUTED,false);
            hint.setLineSpacing(dp(3),1);start.addView(hint);gap(start,10);
            start.addView(link("管理成员与分工",v->editGroup(g)));chatFeed.addView(start,lp(M,W));
        }
        List<Long> times=new ArrayList<>(batches.keySet());Collections.reverse(times);
        for(Long t:times){List<Job> list=batches.get(t);int complete=0;for(Job j:list)if(j.done)complete++;
            TextView time=label(stamp.format(new Date(t))+"    ·    完成 "+complete+"/"+list.size(),12,MUTED,false);time.setGravity(Gravity.CENTER);gap(chatFeed,8);chatFeed.addView(time,lp(M,W));gap(chatFeed,10);
            LinearLayout outgoing=row();outgoing.setGravity(Gravity.END);TextView prompt=label(list.get(0).summary,15,WHITE,false);prompt.setLineSpacing(dp(3),1);
            prompt.setTextIsSelectable(true);prompt.setBackground(shape(BLUE,17,0));pad(prompt,14,12,14,12);
            prompt.setMaxWidth(dp(Math.max(230,getResources().getConfiguration().screenWidthDp-70)));
            outgoing.addView(prompt,lp(W,W));chatFeed.addView(outgoing,lp(M,W));gap(chatFeed,11);
            for(Job j:list)jobBubble(g,j);
        }
        LinearLayout current=chatFeed;scroll.post(()->{if(tab==3&&chatFeed==current)scroll.scrollTo(0,tail?current.getHeight():at);});
    }
    private void jobBubble(Group g,Job j){
        Member m=db.get(j.owner);if(m==null)return;LinearLayout bubble=stack();panel(bubble);pad(bubble,13,12,13,10);
        LinearLayout top=row();top.addView(avatar(m,16),lp(33,33));sep(top,9);top.addView(line(m.display(),15,INK,true),flex());
        String state=j.waiting?"API 请求中":j.done?"已完成":!j.error.isEmpty()?"需核对":j.manualSent?"已标发送":"待网页发送";
        top.addView(pill(state,j.done?ACCENT:MUTED,j.done?MINT:PAPER));bubble.addView(top,lp(M,W));
        if(!j.assignment.isEmpty()){gap(bubble,7);bubble.addView(label("分工 · "+j.assignment,14,INDIGO,true));}
        if(!j.api.isEmpty()){gap(bubble,5);bubble.addView(label(j.api,12,MUTED,false));}
        if(!j.error.isEmpty()){gap(bubble,8);bubble.addView(label(j.error,13,WARN,false));}
        if(!j.reply.isEmpty()){
            gap(bubble,8);TextView text=label(j.reply,15,INK,false);text.setLineSpacing(dp(3),1);text.setMaxLines(8);text.setEllipsize(TextUtils.TruncateAt.END);
            text.setOnClickListener(v->replyDetails(j,m));bubble.addView(text,lp(M,W));gap(bubble,5);
            LinearLayout commands=row();commands.addView(link("查看回复",v->replyDetails(j,m)));commands.addView(link("引用到群",v->quote(m,j)));bubble.addView(commands);
        }else if(!j.waiting){
            gap(bubble,9);LinearLayout commands=row();
            TextView send=button("复制并打开",BLUE,MINT,v->open(m,j.body));pad(send,8,0,8,0);send.setHorizontallyScrolling(false);commands.addView(send,new LinearLayout.LayoutParams(0,dp(44),1));
            TextView collect=link("贴回回复",v->record(g,j,m));pad(collect,5,0,5,0);collect.setHorizontallyScrolling(false);commands.addView(collect,new LinearLayout.LayoutParams(0,dp(44),1));
            TextView more=link("⋮",v->manualMenu(g,j,m));more.setContentDescription("任务选项");more.setTextSize(20);pad(more,0,0,0,0);commands.addView(more,lp(38,42));
            bubble.addView(commands,lp(M,W));
        }
        chatFeed.addView(bubble,lp(M,W));gap(chatFeed,9);
    }
    private void manualMenu(Group g,Job j,Member m){
        new AlertDialog.Builder(this).setTitle(m.display()).setItems(new String[]{"查看完整指令",j.manualSent?"取消发送标记":"我已发送",j.done?"恢复待办":"标为完成"},(d,i)->{
            if(i==0){info("完整指令",j.body);return;}
            if(i==1)j.manualSent=!j.manualSent;else j.done=!j.done;db.save();feed(g,false);
        }).show();
    }
    private void record(Group g,Job j,Member m){
        LinearLayout f=formBox();EditText field=input("粘贴你从官网复制的回复",4,10);field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32000)});f.addView(field,lp(M,W));
        form(m.display()+" · 记录回复",f,"保存并完成",d->{String answer=field.getText().toString().trim();if(answer.isEmpty()){field.setError("请先粘贴回复");return;}
            j.reply=answer;j.replied=System.currentTimeMillis();j.done=true;j.manualSent=true;j.error="";j.api="";g.updated=j.replied;db.save();d.dismiss();feed(g,false);});
    }
    private void quote(Member m,Job j){
        String text=composeBox.getText().toString();String addition=(text.isEmpty()?"":"\n")+"引用 "+m.display()+" 的回复\n"+j.reply+"\n";
        if(text.length()+addition.length()>8000){info("超出输入长度","请查看完整回复，选择需要的文字，再粘贴到群里。");return;}
        composeBox.append(addition);composeBox.requestFocus();composeBox.setSelection(composeBox.length());
    }
    private void replyDetails(Job j,Member m){
        TextView txt=label(j.reply,15,INK,false);txt.setTextIsSelectable(true);pad(txt,21,12,21,12);txt.setLineSpacing(dp(3),1);
        ScrollView sv=new ScrollView(this);sv.addView(txt);
        new AlertDialog.Builder(this).setTitle(m.display()+" · "+(j.api.isEmpty()?"手动回贴":"API 回复")).setView(sv).setPositiveButton("复制回复",(d,w)->copy(j.reply)).setNegativeButton("关闭",null).show();
    }
    private void open(Member m,String bodyText){
        if(opening||!authorized)return;
        if(m.opened==0&&!db.sp.getBoolean("notice",false)){
            new AlertDialog.Builder(this).setTitle("在官网完成登录")
                .setMessage("每个卡片对应独立的网页空间。核对顶部域名后，在网站内登录。\n\n工作台不会自动登录、读取密码或代发消息。登录状态由网站决定。部分第三方登录可能要求使用系统浏览器。")
                .setPositiveButton("打开官网",(d,k)->{db.sp.edit().putBoolean("notice",true).apply();open(m,bodyText);})
                .setNegativeButton("取消",null).show();return;
        }
        if(!db.sp.contains("read31")){syncChoice(()->open(m,bodyText),false);return;}
        if(m.site==0&&autoCards()&&!db.sp.contains("picture32")){
            new AlertDialog.Builder(this).setTitle("登录后自动显示账号和头像")
              .setMessage("工作台会在当前打开的 Muse 页面检查登录、账号和用量。邮箱在网页内打码。\n\n有些头像无法直接读取。允许时，应用会在本机从自己的网页窗口截取已识别的头像小区域，不取整屏，不上传。可随时在账号菜单关闭。")
              .setPositiveButton("允许取头像",(d,i)->{db.sp.edit().putBoolean("picture32",true).apply();open(m,bodyText);})
              .setNegativeButton("仅网页识别",(d,i)->{db.sp.edit().putBoolean("picture32",false).apply();open(m,bodyText);}).show();return;
        }
        opening=true;
        if(bodyText!=null)copy(bodyText);
        Intent dest=new Intent().setClassName(this,Slots.class.getName()+"$P"+m.slot);
        dest.putExtra("id",m.id).putExtra("title",m.display()).putExtra("site",m.site).putExtra("slot",m.slot)
            .putExtra("paste",bodyText!=null);
        try {
            dest.putExtra("confirmed",m.signedIn).putExtra("cardRead",autoCards());
            dest.putExtra("alias",m.hideIdentity?"":m.alias).putExtra("slotName",m.tag());
            dest.putExtra("picture32",m.site==0&&db.sp.getBoolean("picture32",false));
            if(autoCards())dest.putExtra("previousCard",m.badge.values.toString());
            startActivityForResult(dest,440);
            boolean first=m.opened==0;
            m.opened=System.currentTimeMillis();db.save();
            if(tab==0||tab==4)render();
        } catch(RuntimeException e){opening=false;pop("该账号暂时无法打开，请重试");}
    }
    @Override protected void onDestroy(){
        redraw.removeCallbacksAndMessages(null);authTimer.removeCallbacksAndMessages(null);pipes.clear();pool.shutdownNow();super.onDestroy();
    }
    @Override protected void onActivityResult(int request,int status,Intent data){
        super.onActivityResult(request,status,data);
        if(request==photoCode&&db!=null){
            Member m=db.get(choosing);choosing="";
            if(status==RESULT_OK&&data!=null&&m!=null){
                android.net.Uri uri=data.getData();
                pool.execute(()->{
                    String pic=Badge.pick(this,uri);
                    runOnUiThread(()->{
                        if(isDestroyed()||isFinishing()||db.get(m.id)!=m)return;
                        if(pic.isEmpty()){pop("图片无法读取，请换一张");return;}
                        m.hideIdentity=false;m.photo=pic;db.save();render();pop("头像已保存在本机");
                    });
                });
            }
            return;
        }
        if(request==440&&db!=null){
            if(status==RESULT_OK&&data!=null){
                Member a=db.get(data.getStringExtra("member"));
                if(a!=null){
                    if(autoCards()&&data.hasExtra("card")){
                        Badge badge=Badge.load(data.getStringExtra("card"));
                        if(data.getBooleanExtra("signedOut",false)){
                            a.signedIn=false;a.hideOldNotes=true;
                            if(!a.hint().isEmpty()&&!a.hint().equals(badge.account()))a.hideIdentity=true;
                        }
                        a.restoreBadge(badge);
                    }
                    if(data.hasExtra("pickedPhoto")){
                        String photo=data.getStringExtra("pickedPhoto");
                        if(photo!=null&&Badge.decode(photo)!=null){a.photo=photo;a.hideIdentity=false;}
                    }
                    if(data.hasExtra("typedName")){
                        String chosen=data.getStringExtra("typedName");
                        if(chosen!=null&&chosen.length()<=24){a.alias=chosen;a.hideIdentity=false;}
                    }
                    if(data.hasExtra("confirmed")){
                        a.signedIn=data.getBooleanExtra("confirmed",false);pop(a.signedIn?"已在本机标记登录":"已清除登录标记");
                    }
                    db.save();
                }
            }
            if(tab==0||tab==4)render();
        }
    }
    private void addSite(){
        if(db.free()<0){info("账号已满","最多同时保留 "+Slots.COUNT+" 个账号位。请先移除不用的账号位。");return;}
        new AlertDialog.Builder(this).setTitle("选择要添加的平台")
            .setItems(Sites.NAMES,(d,i)->edit(i,null)).setNegativeButton("取消",null).show();
    }
    private void edit(int site,Member old){
        boolean fresh=old==null;
        LinearLayout form=stack();pad(form,22,12,22,4);
        form.addView(label(Sites.NAMES[site]+"  ·  "+Sites.host(Sites.HOME[site]),14,ACCENT,true));gap(form,16);
        form.addView(label("AI 名字（选填）",14,MUTED,false));gap(form,6);
        EditText ai=field26(form,"如 小白、松果",fresh?"":old.alias,24);
        form.addView(label("账号备注",14,MUTED,false));gap(form,6);
        EditText name=input("给账号起个名字",1,1);name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(72)});
        String initial=fresh?db.defaultName(site):old.title;name.setText(initial);name.selectAll();
        form.addView(name,lp(M,W));gap(form,14);form.addView(label("分工（选填）",14,MUTED,false));gap(form,6);
        EditText role=input("例如：写脚本、查资料、复核",1,2);role.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        if(!fresh)role.setText(old.role);form.addView(role,lp(M,W));gap(form,9);
        form.addView(label(fresh?"请勿填写密码或验证码。":"改名不改变登录。切换身份请新建账号位。",12,MUTED,false));
        ScrollView sv=new ScrollView(this);sv.addView(form);
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(fresh?"添加账号":"管理账号").setView(sv)
            .setPositiveButton(fresh?"添加并打开":"保存",null).setNegativeButton("取消",null);
        if(!fresh)b.setNeutralButton("移除",(d,k)->remove(old));
        AlertDialog dia=b.create();
        dia.setOnShowListener(x->{
            if(!fresh)dia.getButton(-3).setTextColor(WARN);
            dia.getButton(-1).setOnClickListener(v->{
                String title=name.getText().toString().trim(),duty=role.getText().toString().trim();
                if(title.isEmpty()||db.taken(title,old)){name.setError("请填写一个没有用过的备注名");return;}
                Member m=old;
                if(fresh){m=db.add(site,title,duty);if(m==null){pop("添加失败");return;}}
                else {m.title=title;m.role=duty;}
                m.hideIdentity=false;m.alias=ai.getText().toString().trim();db.save();dia.dismiss();
                if(fresh){
                    filter="全部";query="";show(0);open(m,null);
                }else show(tab);
            });
        });dia.show();
    }
    private void remove(Member m){
        new AlertDialog.Builder(this).setTitle("移除「"+m.display()+"」？")
          .setMessage("请先在官网退出这个账号。移除后，本机账号位、其群成员身份和对应任务与回复会被删除，无法从工作台再进入该空间。不会注销网站账号。")
          .setNegativeButton("取消",null).setPositiveButton("移除",(d,k)->{
              db.remove(m);pipes.remove(m.id);show(tab);Browser.eraseRetired(this,m.id);
          }).show();
    }

    private void compose(){
        title("统一指令","写一次任务，再选参与的账号。每份指令会附上对应分工。");
        final EditText draft=input("今天想让大家一起做什么？",4,8);
        draft.setBackground(shape(WHITE,15,LINE));draft.setText(db.draft);
        draft.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8000)});
        draft.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){db.draft(s.toString());}
            public void afterTextChanged(Editable s){}
        });
        body.addView(draft,lp(M,W));
        LinearLayout cap=row();cap.addView(label("自动保存到本机",12,MUTED,false),flex());
        cap.addView(link("清空",v->{if(draft.length()>0)new AlertDialog.Builder(this).setTitle("清空指令草稿？")
            .setNegativeButton("取消",null).setPositiveButton("清空",(d,k)->draft.setText("")).show();}));body.addView(cap);
        TextView go=primary("",v->{
            if(db.draft.trim().isEmpty()){draft.setError("请先写下任务");draft.requestFocus();return;}
            if(db.chosen.isEmpty()){pop("至少选一个账号");return;}
            if(db.jobs.size()+db.chosen.size()>200){info("任务板已满","请先清理部分已完成任务。最多保留 200 份任务单。");return;}
            db.distribute();history=false;show(2);pop("任务单已生成，尚未发送");
        });
        LinearLayout head=row();TextView selected=label("",16,INK,true);head.addView(selected,flex());
        TextView all=link("",null);head.addView(all);body.addView(head,lp(M,W));
        gap(body,2);
        Runnable update=()->{
            int n=db.chosen.size();
            selected.setText("参与账号  "+n+" / "+db.members.size());all.setText(n==db.members.size()?"取消全选":"全选");
            go.setText(n==0?"选择参与账号":"生成 "+n+" 份任务单");
        };
        update.run();
        all.setOnClickListener(v->{
            if(db.chosen.size()==db.members.size())db.chosen.clear();
            else for(Member m:db.members)db.chosen.add(m.id);
            db.save();show(1);
        });
        for(Member m:db.members){
            LinearLayout person=row();person.setBackground(touch(WHITE,13,LINE));pad(person,5,5,5,5);
            CheckBox ck=new CheckBox(this);ck.setChecked(db.chosen.contains(m.id));ck.setContentDescription("选择 "+m.display());
            ck.setOnCheckedChangeListener((v,yes)->{
                if(yes)db.chosen.add(m.id);else db.chosen.remove(m.id);db.save();update.run();
            });
            person.addView(ck,lp(40,42));person.addView(avatar(m,16),lp(32,32));sep(person,9);
            LinearLayout lines=stack();lines.addView(line(m.display(),15,INK,true));gap(lines,3);
            lines.addView(line(m.role.isEmpty()?"使用原指令":m.role,12,MUTED,false));person.addView(lines,flex());
            person.addView(link("分工",v->edit(m.site,m)));person.setOnClickListener(v->ck.toggle());
            body.addView(person,lp(M,62));gap(body,7);
        }
        if(db.members.isEmpty())body.addView(label("请先添加一个账号。",14,MUTED,false));
        LinearLayout bottom=stack();pad(bottom,16,7,16,10);bottom.addView(go,lp(M,47));
        gap(bottom,5);TextView hint=label("仅生成本机任务单，打开官网后手动发送。",12,MUTED,false);
        hint.setGravity(Gravity.CENTER);bottom.addView(hint,lp(M,W));root.addView(bottom,lp(M,W));
    }

    private void tasks(){
        title("任务板","复制并打开后，在对应网页粘贴发送。确认完成后手动勾选。");
        LinearLayout tabs=row();
        for(int i=0;i<2;i++){
            final boolean h=i==1;boolean a=h==history;
            String text=h?"已完成  "+(db.jobs.size()-db.pending()):"待办  "+db.pending();
            TextView b=button(text,a?WHITE:MUTED,a?DARK:WHITE,v->{history=h;show(2);});
            tabs.addView(b,new LinearLayout.LayoutParams(0,dp(42),1));if(!h)sep(tabs,7);
        }
        body.addView(tabs,lp(M,W));gap(body,14);
        int shown=0;
        for(Job j:db.jobs){
            if(j.done!=history)continue;
            Member m=db.get(j.owner);if(m==null)continue;shown++;
            LinearLayout card=stack();panel(card);pad(card,13,11,13,9);
            LinearLayout heading=row();heading.addView(avatar(m,16),lp(31,31));sep(heading,8);
            heading.addView(line(m.display(),15,INK,true),flex());heading.addView(line(stamp.format(new Date(j.time)),12,MUTED,false));
            TextView more=link("⋮",v->jobMenu(j,m));more.setTextSize(20);pad(more,5,0,2,0);
            more.setContentDescription("管理任务");heading.addView(more,lp(29,38));
            card.addView(heading);gap(card,8);
            Group linked=db.group(j.group);
            if(linked!=null){card.addView(link("群聊 · "+linked.name,v->openGroup(linked)));gap(card,4);}
            if(!j.reply.isEmpty())card.addView(link("查看回复",v->replyDetails(j,m)));
            if(!j.error.isEmpty())card.addView(label(j.error,13,WARN,false));
            TextView excerpt=label(j.body,15,INK,false);excerpt.setMaxLines(4);excerpt.setEllipsize(TextUtils.TruncateAt.END);
            excerpt.setLineSpacing(dp(3),1);excerpt.setOnClickListener(v->jobMenu(j,m));card.addView(excerpt,lp(M,W));gap(card,12);
            LinearLayout acts=row();
            if(j.waiting){card.addView(label("API 请求中",13,ACCENT,true));body.addView(card,lp(M,W));gap(body,8);continue;}
            acts.addView(button(history?"恢复待办":"标完成",MUTED,PAPER,v->{j.done=!j.done;db.save();show(2);}));
            spacer(acts);acts.addView(primary("复制并打开",v->open(m,j.body)));card.addView(acts,lp(M,W));
            body.addView(card,lp(M,W));gap(body,11);
        }
        if(shown==0){
            LinearLayout empty=stack();panel(empty);pad(empty,20,32,20,26);
            empty.setGravity(Gravity.CENTER);empty.addView(new NavIcon(2,ACCENT),lp(36,36));gap(empty,14);
            empty.addView(label(history?"还没有已完成的任务":"暂时没有待办任务",17,INK,true));gap(empty,14);
            empty.addView(primary("去分配任务",v->show(1)));body.addView(empty,lp(M,W));
        } else if(history){
            body.addView(link("清空已完成任务",v->new AlertDialog.Builder(this).setTitle("删除所有已完成的任务单及对应群内回复？")
                 .setNegativeButton("取消",null).setPositiveButton("删除",(d,k)->{
                  db.jobs.removeIf(j->j.done);db.save();show(2);}).show()),lp(M,48));
        }
    }
    private void jobMenu(Job j,Member m){
        new AlertDialog.Builder(this).setTitle(m.display()).setMessage(j.body)
            .setPositiveButton("复制",(d,k)->copy(j.body))
            .setNeutralButton("删除",(d,k)->new AlertDialog.Builder(this).setTitle("删除这份任务单及其群内回复？")
                .setNegativeButton("取消",null).setPositiveButton("删除",(a,b)->{db.jobs.remove(j);db.save();show(2);}).show())
            .setNegativeButton("关闭",null).show();
    }

    private void help(){
        info("使用说明  ·  3.4","1　独立登录\n首页卡片是账号位置。首次点开时，在官网核对域名、登录。点左侧头像可以改名字和照片，在网页顶部点名字也能直接改名。点「选取」可从当前网页手选头像或账号。开启卡片同步后只检查当前打开的官网。绿点表示两分钟内确认过登录，灰点表示待确认，橙点提示需要登录或网络异常。点额度查时间和手动记录。长按可更改备注，最多添加 32 个位置。网站可能要求重新验证。\n\n"+
            "2　轻量切换\n只加载当前网页，切换前请先保存网页里未发送的文字。VPN 分应用时请检查是否包含 AI 工作台。本应用不提供网络代理。\n\n"+
            "3　分配任务\n点首页右上角喇叭或「我 → 分配任务」写指令、选择成员，可单独设置职责。到「任务」点「复制并打开」，长按网页输入框粘贴并自己发送。群聊网页模式需逐个确认发送和回贴回复。API 模式仅向已配置的成员发送本次任务和对应分工，按平台计费。\n\n"+
            "4　登录受限\n部分第三方登录不支持内置网页。可使用网站提供的邮箱登录，或从网页菜单打开外部浏览器。外部登录不与卡片共享。\n\n"+
            "5　隐私与费用\n工作台不读取 AI 网页密码，授权时只向验证服务提交密钥、激活密码和设备标识摘要。API 可选，密钥只暂存在内存。账号备注、网页数据、任务及草稿存在本机。复制时指令进入系统剪贴板。请勿在备注、指令中填写密码或验证码。平台费用和额度按各自规则执行。");
    }
}
