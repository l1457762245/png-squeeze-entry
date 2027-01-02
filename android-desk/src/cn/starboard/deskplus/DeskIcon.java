package cn.starboard.deskplus;
import android.view.View;
import android.graphics.*;
import android.content.Context;
final class DeskIcon extends View {
    private final int kind;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    DeskIcon(Context a,int k,int c){super(a);kind=k;p.setColor(c);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
    private Path path(float... xy){Path b=new Path();b.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)b.lineTo(xy[i],xy[i+1]);return b;}
    protected void onDraw(Canvas c){
        float s=Math.min(getWidth()-getPaddingLeft()-getPaddingRight(),getHeight()-getPaddingTop()-getPaddingBottom())/24f;
        c.translate((getWidth()-24*s)/2,(getHeight()-24*s)/2);c.scale(s,s);
        switch(kind){
            case 0:Path b=new Path();b.moveTo(6,19);b.cubicTo(-3,10,6,-2,16,3);b.cubicTo(27,9,19,24,9,20);b.lineTo(4,22);b.close();c.drawPath(b,p);break;
            case 1:c.drawCircle(9,7,4,p);c.drawArc(2,14,16,26,180,180,false,p);c.drawArc(12,4,20,11,290,142,false,p);c.drawArc(11,14,22,26,280,80,false,p);break;
            case 2:c.drawCircle(12,7,4,p);c.drawArc(4,14,20,29,180,180,false,p);break;
            case 3:c.drawPath(path(3,10,20,5,20,18,3,14,3,10),p);c.drawPath(path(7,15,9,19,12,19,11,16),p);break;
            case 4:c.drawRoundRect(3,3,21,21,4,4,p);c.drawPath(path(8,12,11,15,16,9),p);break;
            case 5:c.drawPath(path(3,6,9,6,11,8,21,8,21,19,3,19,3,6),p);break;
            case 6:c.drawLine(12,3,12,21,p);c.drawLine(3,12,21,12,p);break;
            case 7:c.drawCircle(10.5f,10.5f,7,p);c.drawLine(16,16,21,21,p);break;
            case 8:c.drawLine(3,6,21,6,p);c.drawLine(6,12,18,12,p);c.drawLine(9,18,15,18,p);break;
            case 9:c.drawRoundRect(3,9,21,20,2,2,p);c.drawPath(path(4,9,3,6,19,3,20,6,4,9),p);c.drawLine(8,10,10,13,p);c.drawLine(14,10,16,13,p);c.drawLine(3,13,21,13,p);break;
        }
    }
}
