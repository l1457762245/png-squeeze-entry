package cn.starboard.deskplus;

import android.view.*;
import android.widget.*;
import android.graphics.*;
import java.text.SimpleDateFormat;
import java.util.*;

// The website cannot read this native banner or its thumbnail.
final class LiveProfile {
    final LinearLayout view;
    private final Screen a;
    private final TextView session,identity,summary,placeholder;
    private final ImageView picture;
    private final View dot;
    private String last="",detail="";
    private final SimpleDateFormat clock=new SimpleDateFormat("HH:mm:ss",Locale.CHINA);

    LiveProfile(Screen owner) {
        a=owner;
        view=a.row();view.setBackgroundColor(0xfff1f5ff);a.pad(view,12,6,12,6);
        FrameLayout avatar=new FrameLayout(a);avatar.setBackground(a.shape(0xffdfe9ff,13,0));avatar.setClipToOutline(true);
        picture=new ImageView(a);picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        placeholder=a.line("M",19,0xff315cb8,true);placeholder.setGravity(Gravity.CENTER);
        avatar.addView(placeholder,new FrameLayout.LayoutParams(-1,-1));
        avatar.addView(picture,new FrameLayout.LayoutParams(-1,-1));
        view.addView(avatar,a.lp(38,38));a.sep(view,9);
        LinearLayout labels=a.stack(),line=a.row();
        dot=new View(a);line.addView(dot,a.lp(8,8));a.sep(line,5);
        session=a.line("检查中",13,Screen.MUTED,true);line.addView(session);a.sep(line,9);
        identity=a.line("等待官网显示账号",14,Screen.INK,true);
        identity.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        line.addView(identity,a.flex());labels.addView(line,a.lp(-1,-2));a.gap(labels,3);
        summary=a.line("登录后在这里显示识别结果",12,Screen.MUTED,false);
        labels.addView(summary,a.lp(-1,-2));view.addView(labels,a.flex());
        view.setOnClickListener(v->a.info("本机识别结果",detail.isEmpty()?"正在加载网页。":detail));
        view.setFocusable(true);
    }
    private String field(Badge b,String label,String k,String unit){
        String found=b.get(k);
        return label+"   "+(found.isEmpty()?"未读到":found+unit+"  ·  "+clock.format(new Date(b.at(k))))+"\n";
    }
    void update(Badge b,String reason,boolean activeSignal){
        long now=System.currentTimeMillis();
        String text=reason.isEmpty()?b.status(now,false):reason;
        boolean live=activeSignal&&b.recent(now)&&reason.isEmpty();
        if(!live&&"在线".equals(text))text="近期在线";
        if(!live&&"待确认".equals(text))text="未确认";
        int c=live?0xff007b50:"需登录".equals(text)||"连接失败".equals(text)?0xffb25021:Screen.MUTED;
        dot.setBackground(a.shape(live?0xff0cbb7b:c,8,0));session.setText(text);session.setTextColor(c);
        boolean multi="1".equals(b.get("multi"));
        String who=multi?"请选定当前账号":b.account();
        if(who.isEmpty())who=b.get("name").isEmpty()?"尚未读到账号":"AI · "+b.get("name");
        identity.setText(who);
        picture.setVisibility(multi?View.INVISIBLE:View.VISIBLE);
        if(!last.equals(b.get("avatar"))){
            last=b.get("avatar");Bitmap pic=Badge.decode(last);picture.setImageBitmap(pic);
            placeholder.setVisibility(pic==null?View.VISIBLE:View.INVISIBLE);
        }
        placeholder.setVisibility(multi||picture.getDrawable()==null?View.VISIBLE:View.INVISIBLE);
        String line;
        if(!reason.isEmpty())line="仅在 Muse 官网页面自动识别";
        else if(multi)line="多个邮箱无法区分，点开单个账号的资料";
        else if("需登录".equals(text))line="请先在下方登录 Muse";
        else if(b.account().isEmpty()&&b.get("name").isEmpty()&&!b.hasUsage())line="请展开头像菜单，显示账号后自动识别";
        else if(!b.hasUsage())line="打开 Muse 设置后自动检查用量";
        else{
            ArrayList<String> parts=new ArrayList<>();
            if(!b.get("used").isEmpty())parts.add("已用 "+b.get("used")+"%");
            if(!b.get("video").isEmpty())parts.add("视频余 "+b.get("video")+" 次");
            if(!b.get("extra").isEmpty())parts.add("额外 "+b.get("extra"));
            if(parts.isEmpty())parts.add("重置 "+b.get("reset"));
            line=String.join("  ·  ",parts);
        }
        summary.setText(line);
        detail="当前  "+text+"\n"+(multi?"以下是上次记录，等待确认当前账号。\n":"")+"\n"+field(b,"登录邮箱","hint","")+field(b,"Muse 邮箱","agent","")+field(b,"昵称","user","")+field(b,"AI 名字","name","")+
          "头像   "+(last.isEmpty()?"未读到":"已取得 · "+clock.format(new Date(b.at("avatar"))))+"\n"+
          field(b,"已用","used","%")+field(b,"视频剩余","video"," 次")+field(b,"额外词元","extra","")+field(b,"重置","reset","")+
          "\n识别时间以手机为准。网页未显示时会保留该账号上次读到的值。\n\n未读到账号时，可展开官网头像菜单。未读到用量时，打开设置里的用量栏。页面改版或没有文字标签时，可能无法识别。";
    }
}
