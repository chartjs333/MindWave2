package org.mindwave.journal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** Live display of NeuroSky's eight proprietary band-power values (not µV²). */
public final class BandPowerView extends View {
    private static final String[] NAMES={"Delta","Theta","α low","α high","β low","β high","γ low","γ mid"};
    private final int[] values;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    public BandPowerView(Context c,int[] values){super(c);this.values=values;}
    @Override protected void onMeasure(int w,int h){
        setMeasuredDimension(MeasureSpec.getSize(w),
          (int)(310*getResources().getDisplayMetrics().density));
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float width=getWidth(),row=getHeight()/10f;
        paint.setTextSize(27);paint.setColor(Color.DKGRAY);
        canvas.drawText("Мощности 8 полос NeuroSky",8,row*.8f,paint);
        double max=1;for(int value:values)max=Math.max(max,Math.log10(1+Math.max(0,value)));
        for(int i=0;i<8;i++){
            float y=(i+2)*row;
            paint.setColor(Color.DKGRAY);paint.setTextSize(24);
            canvas.drawText(NAMES[i],8,y,paint);
            float barLeft=width*.31f,barWidth=width*.47f;
            paint.setColor(Color.rgb(225,231,238));
            canvas.drawRect(barLeft,y-20,barLeft+barWidth,y-1,paint);
            paint.setColor(Color.rgb(51,111,198));
            float percent=(float)(Math.log10(1+Math.max(0,values[i]))/max);
            canvas.drawRect(barLeft,y-20,barLeft+barWidth*percent,y-1,paint);
            paint.setColor(Color.DKGRAY);paint.setTextSize(21);
            canvas.drawText(Integer.toString(values[i]),width*.8f,y-3,paint);
        }
    }
}
