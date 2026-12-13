package org.mindwave.journal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Non-clinical, reproducible marker-interval EEG comparison.
 * All AR candidate orders share identical target samples (ArAnalysis.select).
 * Windows never cross host-timestamp gaps, pauses or excluded artifacts.
 */
public final class SignalAnalysis {
    private SignalAnalysis() {}

    public static final class IntervalReport {
        public final int from, to, totalSamples, acceptedWindows, rejectedWindows;
        public final Integer medianOrder, firstAcfZeroLag;
        public final double rms, peakFrequencyHz, effectiveFrequencyResolutionHz;
        public final int[] windowOrders;
        IntervalReport(int from,int to,int totalSamples,int acceptedWindows,int rejectedWindows,
                Integer medianOrder,Integer firstAcfZeroLag,double rms,double peakFrequencyHz,
                double effectiveFrequencyResolutionHz,int[] windowOrders) {
            this.from=from; this.to=to; this.totalSamples=totalSamples;
            this.acceptedWindows=acceptedWindows; this.rejectedWindows=rejectedWindows;
            this.medianOrder=medianOrder; this.firstAcfZeroLag=firstAcfZeroLag;
            this.rms=rms; this.peakFrequencyHz=peakFrequencyHz;
            this.effectiveFrequencyResolutionHz=effectiveFrequencyResolutionHz;
            this.windowOrders=windowOrders;
        }
    }

    public static IntervalReport analyzeInterval(
            double[] eeg, long[] unixTimeMs, boolean[] artifact, int from, int to,
            double sampleRateHz, int windowSamples, int maxArOrder, boolean excludeArtifacts) {
        return analyzeInterval(eeg,unixTimeMs,artifact,null,from,to,sampleRateHz,
                windowSamples,maxArOrder,excludeArtifacts);
    }

    public static IntervalReport analyzeInterval(
            double[] eeg, long[] unixTimeMs, boolean[] artifact, int[] segmentIds, int from, int to,
            double sampleRateHz, int windowSamples, int maxArOrder, boolean excludeArtifacts) {
        if(eeg == null || unixTimeMs == null || eeg.length != unixTimeMs.length ||
           artifact != null && artifact.length != eeg.length ||
           segmentIds != null && segmentIds.length != eeg.length)
            throw new IllegalArgumentException("Arrays have incompatible lengths");
        if(from < 0 || to > eeg.length || from >= to)
            throw new IllegalArgumentException("Invalid marker boundaries");
        if(sampleRateHz <= 0 || windowSamples < Math.max(100,6*maxArOrder) || maxArOrder < 1 ||
           maxArOrder > 32) throw new IllegalArgumentException("Invalid analysis settings");
        long gapLimitMs=Math.max(100L,Math.round(12.0*1000.0/sampleRateHz));
        List<Integer> orderList=new ArrayList<>();
        List<double[]> acceptedSignal=new ArrayList<>();
        int rejected=0;
        int stride=Math.max(1,windowSamples/2);
        // Do not bridge pauses or packet loss. Each continuous run is processed separately.
        int runBegin=from;
        for(int i=from+1;i<=to;i++){
            boolean gap=i==to;
            if(!gap) gap=!Double.isFinite(eeg[i]) ||
                    unixTimeMs[i] < unixTimeMs[i-1] ||
                    unixTimeMs[i]-unixTimeMs[i-1] > gapLimitMs ||
                    (segmentIds!=null && segmentIds[i]!=segmentIds[i-1]);
            if(!gap && excludeArtifacts && artifact != null)
                gap=artifact[i]||artifact[i-1];
            if(!gap) continue;
            int runEnd=i;
            for(int start=runBegin;start+windowSamples<=runEnd;start+=stride) {
                double[] window=Arrays.copyOfRange(eeg,start,start+windowSamples);
                if(!allFinite(window)){rejected++;continue;}
                try{
                    ArAnalysis.Result r=ArAnalysis.select(window,maxArOrder);
                    orderList.add(r.order);
                    acceptedSignal.add(window);
                } catch(IllegalArgumentException err){rejected++;}
            }
            runBegin=i;
        }
        Integer median=null;
        if(!orderList.isEmpty()){
            Collections.sort(orderList);
            median=orderList.get(orderList.size()/2);
        }
        // Use the first accepted continuous window for ACF and spectral peak.
        double rms=Double.NaN, peak=Double.NaN, resolution=Double.NaN;
        Integer zero=null;
        if(!acceptedSignal.isEmpty()){
            double[] x=acceptedSignal.get(0);
            double energy=0;
            for(double v:x)energy+=v*v;
            rms=Math.sqrt(energy/x.length);
            zero=firstNonPositiveAutocorrelationLag(x,Math.min(x.length/2,256));
            Peak p=peakOfSpectrum(x,sampleRateHz);
            peak=p.hz;resolution=p.resolution;
        }
        int[] orders=new int[orderList.size()];
        for(int i=0;i<orders.length;i++)orders[i]=orderList.get(i);
        return new IntervalReport(from,to,to-from,orders.length,rejected,median,zero,rms,peak,resolution,orders);
    }

    public static Integer firstNonPositiveAutocorrelationLag(double[] signal,int maxLag){
        if(signal==null || signal.length<3 || maxLag<1)return null;
        double mean=0;for(double v:signal){if(!Double.isFinite(v))return null;mean+=v;}
        mean/=signal.length;
        double energy=0;for(double v:signal)energy+=(v-mean)*(v-mean);
        if(energy<1e-12)return null;
        for(int k=1;k<=Math.min(maxLag,signal.length-2);k++){
            double covariance=0;
            for(int i=k;i<signal.length;i++)
                covariance+=(signal[i]-mean)*(signal[i-k]-mean);
            if(covariance<=0)return k;
        }
        return null;
    }

    public static final class Peak {
        public final double hz, power, resolution;
        Peak(double hz,double power,double resolution){this.hz=hz;this.power=power;this.resolution=resolution;}
    }

    /** Hann-window periodogram, radix-2 FFT. Resolution is fs/N, NOT an arbitrary display grid. */
    public static Peak peakOfSpectrum(double[] signal, double fs) {
        if(signal == null || signal.length < 16 || fs <= 0)return new Peak(Double.NaN,Double.NaN,Double.NaN);
        int n=1;while(n*2<=signal.length && n<8192)n*=2;
        double[] re=new double[n], im=new double[n];
        double mean=0;for(int i=0;i<n;i++)mean+=signal[i];mean/=n;
        for(int i=0;i<n;i++)re[i]=(signal[i]-mean)*(0.5-0.5*Math.cos(2*Math.PI*i/(n-1)));
        for(int i=1,j=0;i<n;i++){
            int bit=n>>1;for(; (j&bit)!=0;bit>>=1)j^=bit;j^=bit;
            if(i<j){double t=re[i];re[i]=re[j];re[j]=t;}
        }
        for(int len=2;len<=n;len<<=1){
            double angle=-2*Math.PI/len,wr0=Math.cos(angle),wi0=Math.sin(angle);
            for(int i=0;i<n;i+=len){
                double wr=1,wi=0;
                for(int j=0;j<len/2;j++){
                    int a=i+j,b=a+len/2;
                    double tr=wr*re[b]-wi*im[b],ti=wr*im[b]+wi*re[b];
                    re[b]=re[a]-tr;im[b]=im[a]-ti;
                    re[a]+=tr;im[a]+=ti;
                    double tmp=wr*wr0-wi*wi0;wi=wr*wi0+wi*wr0;wr=tmp;
                }
            }
        }
        int bestBin=-1;double bestP=-1;
        // Ignore DC. Below Nyquist, include only EEG-relevant range.
        for(int i=1;i<=n/2;i++){
            double f=i*fs/n;
            if(f>Math.min(fs/2,100))break;
            double p=re[i]*re[i]+im[i]*im[i];
            if(p>bestP){bestP=p;bestBin=i;}
        }
        return bestBin<0?new Peak(Double.NaN,Double.NaN,fs/n):
                new Peak(bestBin*fs/n,bestP,fs/n);
    }

    public static final class Spectrum {
        public final double[] hz, power;
        public final double binWidthHz;
        Spectrum(double[] hz,double[] power,double binWidthHz){
            this.hz=hz;this.power=power;this.binWidthHz=binWidthHz;
        }
    }
    /** One-sided Hann periodogram in uncalibrated ADC^2/Hz. */
    public static Spectrum powerSpectrum(double[] signal,double fs){
        if(signal==null || signal.length<16 || fs<=0)
            throw new IllegalArgumentException("Invalid FFT arguments");
        int n=1;while(n*2<=signal.length && n<8192)n*=2;
        double[] re=new double[n],im=new double[n];
        double mean=0;for(int i=0;i<n;i++)mean+=signal[i];mean/=n;
        double sumW2=0;
        for(int i=0;i<n;i++){
            double w=.5-.5*Math.cos(2*Math.PI*i/(n-1));
            re[i]=(signal[i]-mean)*w;sumW2+=w*w;
        }
        for(int i=1,j=0;i<n;i++){
            int bit=n>>1;
            while((j&bit)!=0){j^=bit;bit>>=1;}
            j^=bit;
            if(i<j){double v=re[i];re[i]=re[j];re[j]=v;}
        }
        for(int len=2;len<=n;len<<=1){
            double angle=-2*Math.PI/len,cs=Math.cos(angle),sn=Math.sin(angle);
            for(int i=0;i<n;i+=len){
                double wr=1,wi=0;
                for(int j=0;j<len/2;j++){
                    int a=i+j,b=a+len/2;
                    double tr=wr*re[b]-wi*im[b],ti=wr*im[b]+wi*re[b];
                    re[b]=re[a]-tr;im[b]=im[a]-ti;
                    re[a]+=tr;im[a]+=ti;
                    double nr=wr*cs-wi*sn;
                    wi=wr*sn+wi*cs;wr=nr;
                }
            }
        }
        double[] hz=new double[n/2+1],power=new double[n/2+1];
        for(int k=0;k<=n/2;k++){
            hz[k]=fs*k/n;
            power[k]=(re[k]*re[k]+im[k]*im[k])/(fs*sumW2);
            if(k>0&&k<n/2)power[k]*=2;
        }
        return new Spectrum(hz,power,fs/n);
    }
    /** Choose first continuous clean window; never stitch across a pause or artifact. */
    public static Spectrum spectrumOfInterval(double[] x,long[] timeMs,boolean[] bad,
        int from,int to,double fs,int windowSamples,boolean exclude) {
        return spectrumOfInterval(x,timeMs,bad,null,from,to,fs,windowSamples,exclude);
    }

    public static Spectrum spectrumOfInterval(double[] x,long[] timeMs,boolean[] bad,int[] segmentIds,
        int from,int to,double fs,int windowSamples,boolean exclude) {
        if(x==null||timeMs==null||timeMs.length!=x.length||
            segmentIds!=null&&segmentIds.length!=x.length||from<0||to>x.length||from>=to)
            throw new IllegalArgumentException("Invalid spectrum interval");
        long limit=Math.max(100L,Math.round(12000.0/fs));
        int start=from;
        while(start+windowSamples<=to){
            boolean valid=true;int failed=start;
            for(int j=start;j<start+windowSamples;j++){
                if(!Double.isFinite(x[j])||(exclude&&bad!=null&&bad[j])){
                    valid=false;failed=j+1;break;
                }
                if(j>start&&(timeMs[j]<timeMs[j-1]||timeMs[j]-timeMs[j-1]>limit||
                    segmentIds!=null&&segmentIds[j]!=segmentIds[j-1])){
                    valid=false;failed=j;break;
                }
            }
            if(valid)return powerSpectrum(Arrays.copyOfRange(x,start,start+windowSamples),fs);
            start=Math.max(start+1,failed);
        }
        return null;
    }

    private static boolean allFinite(double[] a){
        for(double v:a)if(!Double.isFinite(v))return false;
        return true;
    }
}
