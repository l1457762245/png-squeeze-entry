package cn.starboard.deskplus;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;

abstract class Screen extends Activity {
    static final int INK=0xff122c37, MUTED=0xff526975, ACCENT=0xff006b61, MINT=0xffd9f4eb, PAPER=0xfff3f6f7,
        LINE=0xffdce5e8, WHITE=0xffffffff, WARN=0xffae3a30, DARK=0xff0b3440;
    static final int W=-2,M=-1;
    LinearLayout root;

    int dp(int v){return v<0?v:Math.round(v*getResources().getDisplayMetrics().density);}
    LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(dp(w),dp(h));}
    LinearLayout.LayoutParams flex(){return new LinearLayout.LayoutParams(0,W,1);}
    LinearLayout.LayoutParams stretch(){return new LinearLayout.LayoutParams(M,0,1);}
    LinearLayout column(){return new LinearLayout(this);}
    LinearLayout stack(){LinearLayout v=column();v.setOrientation(LinearLayout.VERTICAL);return v;}
    LinearLayout row(){LinearLayout v=column();v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);v.setBaselineAligned(false);return v;}
    void pad(View v,int a,int b,int c,int d){v.setPadding(dp(a),dp(b),dp(c),dp(d));}
    void gap(LinearLayout v,int h){v.addView(new Space(this),lp(1,h));}
    void sep(LinearLayout v,int w){v.addView(new Space(this),lp(w,1));}
    void spacer(LinearLayout v){v.addView(new Space(this),flex());}
    GradientDrawable shape(int color,int radius,int outline) {
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));
        if(outline!=0)g.setStroke(Math.max(1,dp(1)),outline);
        return g;
    }
    Drawable touch(int color,int radius,int outline){
        return new RippleDrawable(ColorStateList.valueOf(0x25189789),shape(color,radius,outline),shape(WHITE,radius,0));
    }
    void panel(View v){v.setBackground(shape(WHITE,18,LINE));}
    TextView label(String s,int size,int color,boolean bold){
        TextView v=new TextView(this);
        v.setText(s);v.setTextSize(size);v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);v.setIncludeFontPadding(false);
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL),Typeface.BOLD);
        return v;
    }
    TextView line(String s,int size,int color,boolean bold){
        TextView v=label(s,size,color,bold);v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);return v;
    }
    TextView button(String s,int fg,int bg,View.OnClickListener listener){
        TextView v=line(s,14,fg,true);v.setGravity(Gravity.CENTER);v.setBackground(touch(bg,13,0));
        pad(v,12,0,12,0);v.setMinHeight(dp(44));v.setOnClickListener(listener);v.setFocusable(true);
        return v;
    }
    TextView primary(String s,View.OnClickListener f){return button(s,WHITE,ACCENT,f);}
    TextView link(String s,View.OnClickListener f){return button(s,ACCENT,0,f);}
    EditText input(String hint,int min,int max) {
        EditText v=new EditText(this);v.setHint(hint);v.setTextSize(16);v.setTextColor(INK);
        v.setHintTextColor(0xff677d86);v.setBackground(shape(0xfff7fafb,13,LINE));pad(v,12,12,12,12);
        v.setMinLines(min);v.setMaxLines(max);v.setGravity(Gravity.TOP|Gravity.START);
        v.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES|
                (max>1?InputType.TYPE_TEXT_FLAG_MULTI_LINE:0));v.setMinHeight(dp(48));
        if(max==1)v.setSingleLine();return v;
    }
    void setup(){
        root=stack();root.setBackgroundColor(PAPER);
        if(Build.VERSION.SDK_INT>=30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,ins)->{
                Insets bars=ins.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        setContentView(root);
    }
    void pop(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    void info(String title,String body){new AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton("知道了",null).show();}
    void copy(String body){
        android.content.ClipboardManager m=getSystemService(android.content.ClipboardManager.class);
        ClipData c=ClipData.newPlainText("工作台指令",body);
        if(Build.VERSION.SDK_INT>=33){
            PersistableBundle b=new PersistableBundle();
            b.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE,true);
            c.getDescription().setExtras(b);
        }
        m.setPrimaryClip(c);
        if(Build.VERSION.SDK_INT<33)pop("已复制，在对话框长按粘贴");
    }
    // The small navigation glyphs use dp coordinates and do not depend on emoji fonts.
    final class NavIcon extends View {
        int kind,color;
        NavIcon(int k,int c){super(Screen.this);kind=k;color=c;}
        @Override protected void onDraw(Canvas canvas){
            float f=getWidth()/24f;canvas.scale(f,f);
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(color);p.setStrokeWidth(2);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            p.setStyle(Paint.Style.STROKE);
            if(kind==0){
                for(int x:new int[]{3,14})for(int y:new int[]{3,14})canvas.drawRoundRect(x,y,x+7,y+7,2,2,p);
            }else if(kind==1){
                canvas.drawCircle(12,5,3,p);canvas.drawCircle(5,19,3,p);canvas.drawCircle(19,19,3,p);
                canvas.drawLine(12,8,12,12,p);canvas.drawLine(5,12,19,12,p);
                canvas.drawLine(5,12,5,16,p);canvas.drawLine(19,12,19,16,p);
            }else{
                canvas.drawRoundRect(4,3,20,21,3,3,p);
                canvas.drawLine(8,12,11,15,p);canvas.drawLine(11,15,16,9,p);
            }
        }
    }
}
