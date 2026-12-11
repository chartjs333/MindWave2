package org.mindwave.journal;

import java.util.*;

/** Exploratory AR(p) order selection with common target segment and BIC. Not diagnostic. */
public final class ArAnalysis {
    public static final class Result {
        public final int order, n;
        public final double bic, residualVariance;
        Result(int order,int n,double bic,double residualVariance){this.order=order;this.n=n;this.bic=bic;this.residualVariance=residualVariance;}
    }
    public static Result select(double[] values, int maxOrder) {
        if(values == null || maxOrder < 1 || maxOrder > 32 || values.length < Math.max(100, 6 * maxOrder))
            throw new IllegalArgumentException("Недостаточно отсчётов или неверный максимальный порядок");
        double[] x=values.clone(); double mean=0;
        for(double v:x){if(!Double.isFinite(v))throw new IllegalArgumentException("Неизвестные или пропущенные отсчёты");mean+=v;}
        mean/=x.length; for(int i=0;i<x.length;i++)x[i]-=mean;
        // All orders are evaluated on the identical y segment to avoid biased BIC.
        int n=x.length-maxOrder; double[] y=new double[n];
        System.arraycopy(x,maxOrder,y,0,n);
        double best=Double.POSITIVE_INFINITY, bestVar=Double.NaN; int bestP=-1;
        for(int p=0;p<=maxOrder;p++){
            int m=p+1; double[][] gram=new double[m][m];double[] rhs=new double[m];
            for(int t=0;t<n;t++){
                double target=y[t];
                for(int a=0;a<m;a++){
                    double za=(a==0?1.0:x[maxOrder+t-a]);rhs[a]+=za*target;
                    for(int b=0;b<=a;b++)gram[a][b]+=za*(b==0?1.0:x[maxOrder+t-b]);
                }
            }
            for(int a=0;a<m;a++)for(int b=a+1;b<m;b++)gram[a][b]=gram[b][a];
            double[] beta=solve(gram,rhs);
            if(beta==null)continue;
            double rss=0;
            for(int t=0;t<n;t++){
                double predicted=beta[0];for(int a=1;a<m;a++)predicted+=beta[a]*x[maxOrder+t-a];
                double e=y[t]-predicted;rss+=e*e;
            }
            double mse=Math.max(rss/n,1e-300);
            double bic=n*Math.log(mse)+m*Math.log(n);
            if(bic<best){best=bic;bestP=p;bestVar=mse;}
        }
        if(bestP<0)throw new IllegalArgumentException("Не удалось оценить AR-модель");
        return new Result(bestP,n,best,bestVar);
    }
    private static double[] solve(double[][] a,double[] b){
        int n=b.length;double[][] m=new double[n][n+1];
        for(int i=0;i<n;i++){System.arraycopy(a[i],0,m[i],0,n);m[i][n]=b[i];}
        for(int k=0;k<n;k++){
            int pivot=k;for(int j=k+1;j<n;j++)if(Math.abs(m[j][k])>Math.abs(m[pivot][k]))pivot=j;
            if(Math.abs(m[pivot][k])<1e-12)return null;
            double[] temp=m[k];m[k]=m[pivot];m[pivot]=temp;
            for(int j=k+1;j<n;j++){
                double factor=m[j][k]/m[k][k];
                for(int t=k;t<=n;t++)m[j][t]-=factor*m[k][t];
            }
        }
        double[] result=new double[n];
        for(int i=n-1;i>=0;i--){double v=m[i][n];for(int j=i+1;j<n;j++)v-=m[i][j]*result[j];result[i]=v/m[i][i];}
        return result;
    }
    private ArAnalysis(){}
}
