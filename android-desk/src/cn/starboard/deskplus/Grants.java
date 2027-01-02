package cn.starboard.deskplus;
import android.view.*;
import android.widget.*;
import android.graphics.Typeface;
import java.util.*;
import java.text.SimpleDateFormat;
import org.json.*;

final class Grants {
    static final int BLUE=0xff2159cb,PALE=0xffeaf0ff,INK=0xff152344,GRAY=0xff53627a;
    static final String[] labels={"全部","未激活","已激活","已撤销","已过期"};
    static TextView action(Screen a,String s,int fg,int bg,Runnable f){
        TextView t=a.button(s,fg,bg,v->f.run());t.setMinHeight(a.dp(36));t.setTextSize(13);a.pad(t,6,0,6,0);
        t.setBackground(a.touch(bg,10,0));return t;
    }
    static TextView field(Screen a,String s){
        TextView t=a.label(s,15,INK,false);t.setTypeface(Typeface.MONOSPACE);t.setTextIsSelectable(true);t.setSaveEnabled(false);
        t.setLineSpacing(a.dp(1),1);return t;
    }
    static String pair(String code,String pw){return "密钥 "+code+"\n密码 "+pw;}
    static LinearLayout tile(Screen a,JSONObject g,boolean visible,Runnable copy,Runnable restore,Runnable detail){
        String code=g.optString("code"),state=g.optString("status"),note=g.optString("note"),pw=g.optString("password");
        boolean old=!g.optBoolean("archived"),rev="已撤销".equals(state),live="已激活".equals(state),idle="未激活".equals(state);
        SimpleDateFormat stamp=new SimpleDateFormat("yy/MM/dd",Locale.CHINA);
        LinearLayout item=a.stack();item.setBackground(a.shape(0xfaffffff,15,0xffffffff));a.pad(item,12,7,10,7);
        LinearLayout head=a.row();TextView chip=a.line(state,12,live?0xff00744a:idle?BLUE:Screen.WARN,true);
        chip.setBackground(a.shape(live?0xffdff8ec:idle?PALE:0xffffecea,7,0));a.pad(chip,7,3,7,3);
        head.addView(chip);a.sep(head,7);
        head.addView(a.line(note.isEmpty()?"尾号 "+code.substring(16):note,14,INK,true),a.flex());
        TextView info=action(a,"详情  ›",GRAY,0,detail);info.setContentDescription("查看尾号 "+code.substring(16)+" 详情"+(rev?"":"及撤销选项"));
        head.addView(info,a.lp(Screen.W,32));item.addView(head,a.lp(Screen.M,Screen.W));
        TextView id=field(a,"密钥 "+code);item.addView(id,a.lp(Screen.M,Screen.W));a.gap(item,3);
        String pass=!visible?"••••••••••":!pw.isEmpty()?pw:old?"旧版未保存":"暂时无法读取";
        TextView secret=field(a,"密码 "+pass);item.addView(secret,a.lp(Screen.M,Screen.W));
        LinearLayout bottom=a.row();long end=g.optLong("expires");String d=end==0?"永久":stamp.format(new Date(end))+" 到期";
        bottom.addView(a.label("设备 "+g.optInt("used")+"/"+g.optInt("cap")+"  ·  "+d,12,GRAY,false),a.flex());
        if(visible&&!pw.isEmpty())bottom.addView(action(a,"复制整组",BLUE,PALE,copy));
        else if(visible&&old)bottom.addView(action(a,"补存原密码",BLUE,PALE,restore));
        else bottom.addView(action(a,"查看详情",BLUE,PALE,detail));
        a.gap(item,4);item.addView(bottom,a.lp(Screen.M,Screen.W));return item;
    }
}
