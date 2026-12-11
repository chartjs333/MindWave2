package org.mindwave.journal;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Two comparable spectra on one shared log-power scale, in uncalibrated ADC²/Hz. */
public final class SpectrumChartView extends View {
    private final SignalAnalysis.Spectrum a,b;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    public SpectrumChartView(Context context,SignalAnalysis.Spectrum a,SignalAnalysis.Spectrum b){
        super(context);this.a=a;this.b=b;
        setContentDescription("Сравнение спектров A и B от нуля до 60 герц");
        setBackgroundColor(Color.WHITE);
    }
    @Override protected void onMeasure(int width,int height){
        int h=(int)(260*getResources().getDisplayMetrics().density);
        setMeasuredDimension(MeasureSpec.getSize(width),h);
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        int w=getWidth(),h=getHeight();if(w<100||h<100)return;
        float left=48,top=55,right=w-12,bottom=h-38;
        double maxLog=-8.0;
        for(SignalAnalysis.Spectrum s:new SignalAnalysis.Spectrum[]{a,b}){
            for(int k=0;k<s.hz.length&&s.hz[k]<=60;k++){
                if(s.hz[k]>0&&s.power[k]>0)
                    maxLog=Math.max(maxLog,Math.log10(s.power[k]));
            }
        }
        double minLog=maxLog-5;
        paint.setStrokeWidth(1);paint.setColor(Color.rgb(220,225,231));paint.setStyle(Paint.Style.STROKE);
        for(int k=0;k<=5;k++){
            float y=top+(bottom-top)*k/5f;c.drawLine(left,y,right,y,paint);
        }
        int[] marks={4,8,13,30,50,60};
        for(int hz:marks){
            float x=left+(right-left)*hz/60f;
            c.drawLine(x,top,x,bottom,paint);
        }
        paint.setStyle(Paint.Style.FILL);paint.setTextSize(24);paint.setColor(Color.DKGRAY);
        c.drawText("FFT · PSD (ADC²/Гц, логарифмическая шкала)",left,27,paint);
        for(int hz:marks){
            float x=left+(right-left)*hz/60f;
            c.drawText(Integer.toString(hz),x-10,bottom+25,paint);
        }
        drawCurve(c,a,Color.rgb(26,105,209),left,top,right,bottom,minLog,maxLog);
        drawCurve(c,b,Color.rgb(232,111,30),left,top,right,bottom,minLog,maxLog);
        paint.setTextSize(25);
        paint.setColor(Color.rgb(26,105,209));c.drawText("A",right-75,40,paint);
        paint.setColor(Color.rgb(232,111,30));c.drawText("B",right-34,40,paint);
    }
    private void drawCurve(Canvas c,SignalAnalysis.Spectrum s,int color,
            float left,float top,float right,float bottom,double minLog,double maxLog){
        paint.setColor(color);paint.setStrokeWidth(2.6f);paint.setStyle(Paint.Style.STROKE);
        Path path=new Path();boolean started=false;
        for(int i=1;i<s.hz.length && s.hz[i]<=60;i++){
            double log=Math.log10(Math.max(1e-12,s.power[i]));
            float px=left+(float)(s.hz[i]/60.0)*(right-left);
            float norm=(float)Math.min(1,Math.max(0,(log-minLog)/(maxLog-minLog)));
            float py=bottom-norm*(bottom-top);
            if(!started){path.moveTo(px,py);started=true;}else path.lineTo(px,py);
        }
        c.drawPath(path,paint);paint.setStyle(Paint.Style.FILL);
    }
}
