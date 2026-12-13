package org.mindwave.journal;

import org.junit.Test;
import java.util.Random;
import static org.junit.Assert.*;

public class SignalAnalysisTest {
    @Test public void detectsKnownFourierPeak() {
        int n=2048;double[] x=new double[n];
        for(int i=0;i<n;i++) x[i]=20*Math.sin(2*Math.PI*12*i/512.0);
        SignalAnalysis.Peak p=SignalAnalysis.peakOfSpectrum(x,512);
        assertEquals(12.0,p.hz,0.26);
        assertEquals(0.25,p.resolution,1e-9);
        assertNotNull(SignalAnalysis.firstNonPositiveAutocorrelationLag(x,256));
    }

    @Test public void refusesWindowsAcrossTimeGap() {
        int n=2048;double[] x=new double[n];long[] t=new long[n];
        for(int i=0;i<n;i++){
            x[i]=Math.sin(2*Math.PI*10*i/512.0);
            t[i]=Math.round(i*1000.0/512.0)+(i>=1024?3000:0);
        }
        SignalAnalysis.IntervalReport r=SignalAnalysis.analyzeInterval(x,t,null,0,n,512,1024,12,false);
        assertEquals(2,r.acceptedWindows);
        assertEquals(2,r.windowOrders.length);
    }

    @Test public void excludedArtifactsBreakWindows() {
        int n=2048;double[] x=new double[n];long[] t=new long[n];boolean[] artifact=new boolean[n];
        for(int i=0;i<n;i++){
            x[i]=20*Math.sin(2*Math.PI*12*i/512.0);
            t[i]=Math.round(i*1000.0/512.0);
        }
        for(int i=1023;i<1100;i++)artifact[i]=true;
        SignalAnalysis.IntervalReport clean=SignalAnalysis.analyzeInterval(x,t,artifact,0,n,512,512,8,true);
        SignalAnalysis.IntervalReport all=SignalAnalysis.analyzeInterval(x,t,artifact,0,n,512,512,8,false);
        assertTrue(all.acceptedWindows>clean.acceptedWindows);
        assertEquals(7,all.acceptedWindows);
    }

    @Test public void arOneNoiseIsRecognized() {
        Random r=new Random(42);double[] x=new double[4096];
        for(int i=1;i<x.length;i++)x[i]=0.85*x[i-1]+r.nextGaussian();
        ArAnalysis.Result out=ArAnalysis.select(x,10);
        assertEquals(1,out.order);
    }

    @Test public void spectrumRespectsGapAndKnownFrequencies() {
        int n=4096;double[] x=new double[n];long[] ts=new long[n];
        for(int i=0;i<n;i++){
            x[i]=Math.sin(2*Math.PI*(i<2048?8:14)*i/512);
            ts[i]=Math.round(i*1000.0/512)+(i>=2048?5000:0);
        }
        SignalAnalysis.Spectrum a=SignalAnalysis.spectrumOfInterval(x,ts,null,0,2048,512,2048,false);
        SignalAnalysis.Spectrum b=SignalAnalysis.spectrumOfInterval(x,ts,null,2048,4096,512,2048,false);
        assertNotNull(a);assertNotNull(b);
        int peakA=1,peakB=1;
        for(int i=2;i<a.power.length && a.hz[i]<=40;i++){
            if(a.power[i]>a.power[peakA])peakA=i;
            if(b.power[i]>b.power[peakB])peakB=i;
        }
        assertEquals(8,a.hz[peakA],0.26);
        assertEquals(14,b.hz[peakB],0.26);
        assertEquals(0.25,a.binWidthHz,1e-9);
        assertNull(SignalAnalysis.spectrumOfInterval(x,ts,null,1024,3072,512,2048,false));
    }

    @Test public void doesNotJoinDifferentSegmentIdsEvenWithoutTimestampGap() {
        int n=1536;double[] eeg=new double[n];long[] t=new long[n];int[] segments=new int[n];
        for(int i=0;i<n;i++){
            eeg[i]=15*Math.sin(2*Math.PI*9*i/512.0);
            t[i]=1765400000000L+Math.round(i*1000.0/512.0);
            segments[i]=i<512?1:(i<1024?2:3);
        }
        SignalAnalysis.IntervalReport a=SignalAnalysis.analyzeInterval(
            eeg,t,null,segments,0,n,512,512,8,false);
        SignalAnalysis.IntervalReport b=SignalAnalysis.analyzeInterval(
            eeg,t,null,0,n,512,512,8,false);
        assertEquals(3,a.acceptedWindows);
        assertEquals(5,b.acceptedWindows);
        assertNull(SignalAnalysis.spectrumOfInterval(
            eeg,t,null,segments,320,900,512,512,false));
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsMismatchedTimeArrays() {
        SignalAnalysis.analyzeInterval(new double[100],new long[80],null,0,100,512,512,10,false);
    }
}
