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
    final TextView pin;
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
        root=a.row();root.setBackground(a.touch(0xe1ffffff,17,0xd9ffffff));a.pad(root,11,10,10,10);root.setFocusable(true);
        root.setOnClickListener(v->open.run());root.setOnLongClickListener(v->{more.run();return true;});
        FrameLayout photo=new FrameLayout(a);
        View icon=portrait(a,m,19);photo.addView(icon,new FrameLayout.LayoutParams(a.dp(43),a.dp(43),Gravity.CENTER));
        photo.setOnClickListener(v->edit.run());photo.setContentDescription("设置 "+m.tag()+" 的名字和头像");photo.setFocusable(true);
        TextView glyph=a.line(Sites.GLYPHS[m.site],10,Sites.COLORS[m.site],true);glyph.setGravity(Gravity.CENTER);glyph.setBackground(a.shape(0xffffffff,5,0xffe0e8f1));
        photo.addView(glyph,new FrameLayout.LayoutParams(a.dp(17),a.dp(17),Gravity.RIGHT|Gravity.BOTTOM));
        dot=new View(a);photo.addView(dot,new FrameLayout.LayoutParams(a.dp(13),a.dp(13),Gravity.TOP|Gravity.RIGHT));
        root.addView(photo,a.lp(49,50));a.sep(root,8);
        LinearLayout center=a.stack(),title=a.row(),second=a.row();
        String titleText=m.heading(),hint=m.hint();
        if(m.hideIdentity&&hint.isEmpty())hint="账号变化 · 请确认";
        if(!m.hideIdentity&&hint.isEmpty()&&!m.generic()&&!m.title.equals(m.heading()))hint=m.title;
        if(titleText.equals(m.tag())&&!hint.isEmpty()&&!m.hideIdentity){titleText=hint;hint="";}
        if(hint.isEmpty())hint=m.role.isEmpty()?(m.opened==0?"点击登录会话":"点击打开会话"):m.role;
        TextView name=a.line(titleText,16,0xff161a2b,true);name.setEllipsize(TextUtils.TruncateAt.MIDDLE);title.addView(name,a.flex());a.sep(title,4);
        TextView service=tag(m.tag(),Sites.COLORS[m.site],Sites.TINTS[m.site]);a.pad(service,5,2,5,2);service.setTextSize(10.5f);
        service.setOnClickListener(v->more.run());service.setContentDescription("管理 "+m.tag()+(api?" · API 可用":" · 网页"));
        title.addView(service);if(api){a.sep(title,3);title.addView(tag("API",BLUE,0xffebf0ff));}
        center.addView(title,a.lp(Screen.M,Screen.W));a.gap(center,3);
        state=a.line("",11,GRAY,true);state.setOnClickListener(v->details.run());second.addView(state);a.sep(second,6);
        TextView account=a.line(hint,12,GRAY,false);account.setEllipsize(TextUtils.TruncateAt.MIDDLE);second.addView(account,a.flex());
        pin=a.line(m.pinned?"已置顶":"置顶",11,m.pinned?BLUE:GRAY,false);pin.setGravity(Gravity.CENTER_VERTICAL|Gravity.END);
        a.pad(pin,6,0,1,0);pin.setMinWidth(a.dp(35));pin.setOnClickListener(v->more.run());pin.setContentDescription(m.pinned?"取消置顶":"置顶");
        second.addView(pin,a.lp(Screen.W,22));center.addView(second,a.lp(Screen.M,Screen.W));
        sub=m.signedIn?"已手标":"";
        checked=a.line("",11,GRAY,false);
        LinearLayout metrics=a.stack();
        if(m.site==0||m.percent()>=0||!m.value("extra").isEmpty()||!m.value("reset").isEmpty()){
            LinearLayout r=a.row();double p=m.percent();String pct=p<0?"—":m.value("used")+"%";
            if(p>=0){
                FrameLayout track=new FrameLayout(a);track.setBackground(a.shape(0xffe6ebf5,4,0));View fill=new View(a);
                fill.setBackground(a.shape(p>=90?0xffd47639:0xff08b96f,4,0));
                track.addView(fill,new FrameLayout.LayoutParams(Math.round(a.dp(29)*(float)p/100),Screen.M));
                r.addView(track,a.lp(29,4));a.sep(r,5);
            }
            String used=m.manual("used")?"手记 ":m.site==0?"本周已用 ":"已用 ";
            TextView percent=a.line(used+pct,11,GRAY,false);r.addView(percent);a.sep(r,5);
            if(m.site==0){
                r.addView(new DeskIcon(a,9,0xff5956ad),a.lp(14,14));a.sep(r,2);
                TextView vid=a.line((m.manual("video")?"手记 ":"")+"视频 "+(m.value("video").isEmpty()?"—":"余 "+m.value("video")+" 次"),11,0xff5044ae,true);
                r.addView(vid);
            }
            a.spacer(r);metrics.addView(r,a.lp(Screen.M,Screen.W));
            String extra=m.value("extra"),reset=m.value("reset");
            if(!extra.isEmpty()||!reset.isEmpty()){
                LinearLayout b=a.row();String tokens=extra.isEmpty()?"":m.manual("extra")?"手记 "+extra:"额外 "+extra+" 词元";
                b.addView(a.line(tokens,11,BLUE,false),a.flex());a.sep(b,4);
                TextView day=a.line((m.manual("reset")?"手记 ":"")+(reset.isEmpty()?"":reset+" 重置"),11,GRAY,false);
                day.setMaxWidth(a.dp(130));b.addView(day);a.gap(metrics,3);metrics.addView(b,a.lp(Screen.M,Screen.W));
            }
            a.gap(center,3);
        }
        if(m.site==0&&"1".equals(m.badge.get("multi")))metrics.addView(checked,a.lp(Screen.M,Screen.W));else if(m.site!=0||(!m.badge.hasUsage()&&m.percent()<0&&m.value("video").isEmpty()))metrics.addView(checked,a.lp(Screen.M,Screen.W));
        metrics.setOnClickListener(v->details.run());center.addView(metrics,a.lp(Screen.M,Screen.W));root.addView(center,a.flex());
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
        dot.setBackground(a.shape(good?0xff0cb574:bad?0xffe17532:0xff96a3b8,9,Screen.WHITE));
        state.setText(label);state.setTextColor(color);
        dot.setContentDescription(label);
        String note=enabled?(b.at("state")==0?"未检查":("登录检查 "+when(now,b.at("state")))):"同步未开启";
        if(!sub.isEmpty()&&!good)note+=" · "+sub;
        long min=Long.MAX_VALUE,max=0;
        for(String k:new String[]{"used","video","extra","reset"}){
            long t=person.when(k);if(t>0){min=Math.min(min,t);max=Math.max(max,t);}
        }
        if(max!=0)note+="   "+(min==max?"额度 ":"最早记录 ")+when(now,min);
        else if(person.site==0)note+=enabled?"   打开设置查看用量":"   点此开启同步";
        state.setContentDescription(label+" · "+note);
        checked.setText(person.site==0?(enabled?"点用量查看同步方法":"点这里开启同步"):note);
        if("1".equals(b.get("multi")))checked.setText("上次记录 · 请选择当前账号");
        else if(person.site==0&&person.opened==0)checked.setVisibility(View.GONE);
    }
}
