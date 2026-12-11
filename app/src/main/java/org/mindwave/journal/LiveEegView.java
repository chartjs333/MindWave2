package org.mindwave.journal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import java.util.List;

/** Raw EEG preview, colour coded by marker. Break lines at timestamp gaps. */
public final class LiveEegView extends View {
    private final List<Double> samples;
    private final List<Long> times;
    private final List<Integer> marks;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final int[] COLORS={
        Color.rgb(39,146,89), Color.rgb(232,121,31), Color.rgb(27,111,219),
        Color.rgb(136,74,196),Color.rgb(200,153,10),Color.rgb(3,156,149)
    };
    public LiveEegView(Context context,List<Double> samples,List<Long> times,List<Integer> marks){
        super(context);this.samples=samples;this.times=times;this.marks=marks;
        setBackgroundColor(Color.rgb(250,251,253));
    }
    @Override protected void onMeasure(int width,int height){
        int h=(int)(240*getResources().getDisplayMetrics().density);
        setMeasuredDimension(MeasureSpec.getSize(width),h);
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        int w=getWidth(),h=getHeight();
        paint.setColor(Color.LTGRAY);paint.setStrokeWidth(1);
        for(int j=1;j<4;j++)canvas.drawLine(0,h*j/4f,w,h*j/4f,paint);
        int n=samples.size();if(n<2)return;
        int begin=Math.max(0,n-2048),len=n-begin;
        double max=1;
        for(int i=begin;i<n;i++)max=Math.max(max,Math.abs(samples.get(i)));
        float center=h/2f, amp=(h*.44f)/(float)max;
        int m=0;for(int j=0;j<marks.size();j++)if(marks.get(j)<=begin)m=j+1;
        for(int i=begin+1;i<n;i++){
            while(m<marks.size()&&i>=marks.get(m))m++;
            if(i<times.size() && i-1<times.size() &&
                (times.get(i)-times.get(i-1)>100 || times.get(i)<times.get(i-1)))continue;
            paint.setColor(COLORS[m % COLORS.length]);paint.setStrokeWidth(2);
            float x1=(i-1-begin)*w/(float)len, x2=(i-begin)*w/(float)len;
            float y1=center-(float)(samples.get(i-1)*amp);
            float y2=center-(float)(samples.get(i)*amp);
            canvas.drawLine(x1,y1,x2,y2,paint);
        }
        paint.setColor(Color.DKGRAY);paint.setTextSize(28);
        canvas.drawText("Raw EEG · "+n+" samples · ADC",12,30,paint);
        for(int j=0;j<marks.size();j++){
            int at=marks.get(j);
            if(at>=begin && at<n){
                float x=(at-begin)*w/(float)len;
                paint.setStrokeWidth(1);paint.setColor(Color.GRAY);
                canvas.drawLine(x,40,x,h-12,paint);
                paint.setTextSize(22);canvas.drawText("M"+(j+1),x+3,56+(j%3)*23,paint);
            }
        }
    }
}
