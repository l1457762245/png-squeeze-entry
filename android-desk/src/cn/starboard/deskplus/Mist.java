package cn.starboard.deskplus;
import android.graphics.*;
import android.graphics.drawable.Drawable;

final class Mist extends Drawable {
    private final Paint paper=new Paint(Paint.DITHER_FLAG),rose=new Paint(Paint.DITHER_FLAG),sky=new Paint(Paint.DITHER_FLAG);
    protected void onBoundsChange(Rect r){
        float w=Math.max(r.width(),1),h=Math.max(r.height(),1);
        paper.setShader(new LinearGradient(0,0,w*.4f,h,new int[]{0xffdfe7ff,0xfff4effc,0xffedf3ff},null,Shader.TileMode.CLAMP));
        rose.setShader(new RadialGradient(w*.84f,h*.34f,w*.59f,0x77ffceeb,0x00ffceeb,Shader.TileMode.CLAMP));
        sky.setShader(new RadialGradient(w*.68f,h*.99f,w*.5f,0xbadaf6ff,0x00daf6ff,Shader.TileMode.CLAMP));
    }
    public void draw(Canvas c){for(Paint p:new Paint[]{paper,rose,sky})c.drawRect(getBounds(),p);}
    public int getOpacity(){return PixelFormat.OPAQUE;}
    public void setAlpha(int a){paper.setAlpha(a);}
    public void setColorFilter(ColorFilter f){paper.setColorFilter(f);}
}
