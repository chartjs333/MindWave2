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

    @Test(expected=IllegalArgumentException.class)
    public void rejectsMismatchedTimeArrays() {
        SignalAnalysis.analyzeInterval(new double[100],new long[80],null,0,100,512,512,10,false);
    }
}
