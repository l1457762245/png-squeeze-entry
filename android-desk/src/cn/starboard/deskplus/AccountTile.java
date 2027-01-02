package cn.starboard.deskplus;

import android.graphics.*;
import android.widget.*;
import android.view.*;
import android.text.*;
import java.text.*;
import java.util.*;
import cn.starboard.deskplus.DeskData.Member;

// No WebViews and no network calls in the list. Names and numbers stay attached to their account.
final class AccountTile {
    private static final int INK=0xff1c2640,GRAY=0xff586881,BLUE=0xff355ecb;
    private static final int[] INKS={0xff2b62bf,0xff714fc5,0xff05795c,0xffae4b37,0xffa1357b,0xff13728a,0xff7f5a18};
    private static final int[] TINTS={0xffe0ecff,0xffeee7ff,0xffd9f4e9,0xffffe7dc,0xffffe5f3,0xffdef6fa,0xfffff0cd};
    private final Screen a;
    private final Member person;
    private final SimpleDateFormat clock=new SimpleDateFormat("HH:mm",Locale.CHINA);
    private final SimpleDateFormat dated=new SimpleDateFormat("M/d HH:mm",Locale.CHINA);
    private final TextView state,checked;
    private final View dot;
    private final LinearLayout status;
    final LinearLayout root;
    private final boolean enabled;
    private final String sub;
    static View portrait(Screen a,Member m,int size){
        Bitmap pic=Badge.decode(m.photoData());
        if(pic!=null){
            ImageView iv=new ImageView(a);iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageBitmap(pic);iv.setBackground(a.shape(0xffeef3ff,size>16?16:8,0));iv.setClipToOutline(true);
            return iv;
        }
        int ix=Math.floorMod(m.number-1,INKS.length);
        String letter=m.heading().equals(m.tag())?Sites.GLYPHS[m.site]+m.numberText():m.heading().substring(0,Character.charCount(m.heading().codePointAt(0)));
        TextView t=a.label(letter,letter.length()>1?Math.max(9,size*3/4):size,INKS[ix],true);
        t.setGravity(Gravity.CENTER);t.setBackground(a.shape(TINTS[ix],size>16?16:8,0));return t;
    }
    private TextView tag(String s,int fg,int bg){
        TextView t=a.line(s,11,fg,true);t.setBackground(a.shape(bg,7,0));a.pad(t,6,3,6,3);return t;
    }
    AccountTile(Screen screen,Member m,boolean on,boolean api,boolean offline,Runnable open,Runnable edit,Runnable more,Runnable details){
        a=screen;person=m;enabled=on;
        root=a.stack();root.setBackground(a.touch(0xfaffffff,19,0x99ffffff));a.pad(root,13,12,10,12);root.setFocusable(true);
        root.setOnClickListener(v->open.run());root.setOnLongClickListener(v->{more.run();return true;});
        LinearLayout top=a.row();
        View icon=portrait(a,m,22);icon.setOnClickListener(v->edit.run());icon.setContentDescription("设置 "+m.tag()+" 的名字和头像");icon.setFocusable(true);
        top.addView(icon,a.lp(48,48));a.sep(top,10);
        LinearLayout center=a.stack(),title=a.row();
        TextView name=a.line(m.heading(),18,INK,true);name.setEllipsize(TextUtils.TruncateAt.END);title.addView(name,a.flex());
        if(m.pinned){a.sep(title,3);title.addView(tag("置顶",BLUE,0xffedf3ff));}
        status=a.row();dot=new View(a);status.addView(dot,a.lp(8,8));a.sep(status,4);state=a.line("",12,GRAY,true);status.addView(state);
        a.pad(status,8,4,8,4);a.sep(title,5);title.addView(status);status.setOnClickListener(v->details.run());
        center.addView(title,a.lp(Screen.M,Screen.W));a.gap(center,5);
        LinearLayout line=a.row();
        String titleText=m.title;
        if(titleText.equals(m.heading())||titleText.equals(m.tag())||m.generic())
            titleText=m.heading().equals(m.tag())?(m.site==0&&on?"等待官网显示账号":"点头像设置名字"):"";
        if(!m.hint().isEmpty())titleText=m.hint();
        else if(m.site==0&&on&&"out".equals(m.badge.get("state")))titleText="点此进入 Muse 登录";
        else if(m.hideIdentity)titleText="账号变化 · 点头像确认";
        if(!m.heading().equals(m.tag())){
            line.addView(tag(m.tag(),Sites.COLORS[m.site],Sites.TINTS[m.site]));a.sep(line,6);
        }
        TextView account=a.line(titleText,13,GRAY,false);account.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        if(!titleText.isEmpty())line.addView(account,a.flex());else a.spacer(line);
        if(api)line.addView(tag("API",0xff59419f,0xffeeebff));
        center.addView(line,a.lp(Screen.M,Screen.W));top.addView(center,a.flex());
        TextView options=a.link("⋮",v->more.run());options.setContentDescription("管理 "+m.tag());options.setTextSize(21);options.setTextColor(GRAY);a.pad(options,0,0,0,0);
        top.addView(options,a.lp(31,45));root.addView(top,a.lp(Screen.M,Screen.W));
        if(!m.role.isEmpty()){a.gap(root,5);root.addView(a.line(m.role.replace('\n',' '),13,GRAY,false),a.lp(Screen.M,Screen.W));}
        sub=m.signedIn?"已手标":"";
        checked=a.line("",11,GRAY,false);
        LinearLayout metrics=a.stack();a.pad(metrics,0,8,3,0);
        if(m.site==0||m.percent()>=0||!m.value("extra").isEmpty()||!m.value("reset").isEmpty()){
            LinearLayout r=a.row();
            double p=m.percent();String pct=p<0?"—":m.value("used")+"%";
            if(p>=0){
                FrameLayout track=new FrameLayout(a);track.setBackground(a.shape(0xffe6ebf5,4,0));View fill=new View(a);
                fill.setBackground(a.shape(p>=90?0xffe27c45:0xff0db679,4,0));
                track.addView(fill,new FrameLayout.LayoutParams(Math.round(a.dp(43)*(float)p/100),Screen.M));
                r.addView(track,a.lp(43,5));a.sep(r,6);
            }
            r.addView(a.line((m.manual("used")?"手记 ":m.site==0?"本周已用 ":"已用 ")+pct,13,p<0?GRAY:INK,true),a.flex());
            if(m.site==0){
                TextView vid=tag((m.manual("video")?"手记 · ":"")+"视频 "+(m.value("video").isEmpty()?"—":"余 "+m.value("video")+" 次"),0xff5044ae,0xffefedff);
                vid.setTextSize(12);r.addView(vid);
            }
            metrics.addView(r,a.lp(Screen.M,Screen.W));a.gap(metrics,5);
            LinearLayout b=a.row();String extra=m.value("extra"),reset=m.value("reset");
            if(m.site==0){
                if(extra.isEmpty())extra="额外词元 —";
                else if(!m.manual("extra"))extra="额外 "+extra+" 词元";
            }
            b.addView(a.line((m.manual("extra")?"手记 ":"")+extra,12,extra.isEmpty()||m.value("extra").isEmpty()?GRAY:BLUE,false),a.flex());
            a.sep(b,6);
            TextView day=a.line((m.manual("reset")?"手记 ":"")+(reset.isEmpty()?"重置 —":reset+" 重置"),12,GRAY,false);
            day.setMaxWidth(a.dp(150));b.addView(day);metrics.addView(b,a.lp(Screen.M,Screen.W));a.gap(metrics,6);
        }
        metrics.addView(checked,a.lp(Screen.M,Screen.W));metrics.setOnClickListener(v->details.run());
        root.addView(metrics,a.lp(Screen.M,Screen.W));
        refresh(System.currentTimeMillis(),offline);
    }
    private String when(long now,long t){
        if(t<=0)return "未同步";
        Calendar then=Calendar.getInstance();then.setTimeInMillis(t);Calendar today=Calendar.getInstance();today.setTimeInMillis(now);
        if(then.get(Calendar.YEAR)==today.get(Calendar.YEAR)&&then.get(Calendar.DAY_OF_YEAR)==today.get(Calendar.DAY_OF_YEAR))return clock.format(new Date(t));
        return dated.format(new Date(t));
    }
    void refresh(long now,boolean offline){
        Badge b=person.badge;
        String label=offline?"网络断开":enabled?b.status(now,false):person.opened==0?"待登录":"待确认";
        boolean good="在线".equals(label);
        boolean bad="需登录".equals(label)||"连接失败".equals(label)||offline;
        int color=good?0xff007d51:bad?0xffad4b18:GRAY;
        dot.setBackground(a.shape(good?0xff0cb574:bad?0xffe17532:0xff96a3b8,9,0));
        state.setText(label);state.setTextColor(color);
        status.setBackground(a.shape(good?0xffdef8ed:bad?0xffffede0:0xffeff3f9,12,0));
        String note=enabled?(b.at("state")==0?"未检查":("登录检查 "+when(now,b.at("state")))):"同步未开启";
        if(!sub.isEmpty()&&!good)note+=" · "+sub;
        long min=Long.MAX_VALUE,max=0;
        for(String k:new String[]{"used","video","extra","reset"}){
            long t=person.when(k);if(t>0){min=Math.min(min,t);max=Math.max(max,t);}
        }
        if(max!=0)note+="   "+(min==max?"额度 ":"最早记录 ")+when(now,min);
        else if(person.site==0)note+=enabled?"   打开设置查看用量":"   点此开启同步";
        checked.setText(note);
    }
}
