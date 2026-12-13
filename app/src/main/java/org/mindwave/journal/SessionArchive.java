package org.mindwave.journal;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Imports sessions produced by the open-source Android prototype (not APK v1.6). */
public final class SessionArchive {
    private SessionArchive(){}

    public static final class Boundary {
        public final int label, sample;
        public final long unixTimeMs;
        Boundary(int label,int sample,long unixTimeMs){
            this.label=label;this.sample=sample;this.unixTimeMs=unixTimeMs;
        }
    }
    public static final class Session {
        public final String id, patient, purpose, source;
        public final double[] eeg;
        public final long[] unixTimeMs;
        public final boolean[] suspectedArtifacts;
        public final int[] segmentIds;
        public final List<Boundary> markers;
        Session(String id,String patient,String purpose,String source,
                double[] eeg,long[] unixTimeMs,boolean[] suspectedArtifacts,int[] segmentIds,
                List<Boundary> markers){
            this.id=id;this.patient=patient;this.purpose=purpose;this.source=source;
            this.eeg=eeg;this.unixTimeMs=unixTimeMs;this.suspectedArtifacts=suspectedArtifacts;
            this.segmentIds=segmentIds;
            this.markers=markers;
        }
        public String intervalName(int index){
            return "M"+markers.get(index).label+"–M"+markers.get(index+1).label;
        }
        public SignalAnalysis.IntervalReport analyze(int index,int windowSec,int maxOrder,boolean exclude){
            if(index<0 || index>=markers.size()-1)throw new IllegalArgumentException("Invalid interval");
            int from=markers.get(index).sample,to=markers.get(index+1).sample;
            return SignalAnalysis.analyzeInterval(eeg,unixTimeMs,suspectedArtifacts,segmentIds,from,to,
                512,windowSec*512,maxOrder,exclude);
        }
    }
    public static String getPatient(File sessionFolder){
        File meta=new File(sessionFolder,"metadata.txt");
        if(!meta.isFile())return "no patient";
        try(BufferedReader r=new BufferedReader(new FileReader(meta))){
            String line;while((line=r.readLine())!=null){
                if(line.startsWith("patient=")){
                    String id=line.substring(8).trim();
                    return id.isEmpty()?"no patient":id;
                }
            }
        }catch(IOException ignored){}
        return "no patient";
    }
    public static List<File> listForPatient(File root,String patient){
        List<File> results=new ArrayList<>();
        File[] entries=root.listFiles();
        if(entries==null)return results;
        String id=(patient==null||patient.trim().isEmpty())?"no patient":patient.trim();
        for(File dir:entries){
            if(dir.isDirectory() && new File(dir,"raw.csv").isFile() &&
                getPatient(dir).equals(id))results.add(dir);
        }
        Collections.sort(results,(a,b)->b.getName().compareTo(a.getName()));
        return results;
    }
    public static Session read(File dir) throws IOException {
        File raw=new File(dir,"raw.csv");
        if(!raw.isFile())throw new IOException("raw.csv отсутствует");
        ArrayList<Double> values=new ArrayList<>();
        ArrayList<Long> times=new ArrayList<>();
        ArrayList<Boolean> flags=new ArrayList<>();
        try(BufferedReader r=new BufferedReader(new FileReader(raw))){
            String line=r.readLine();
            if(line==null || !line.contains("unix_time_ms"))throw new IOException("Неизвестный формат raw.csv");
            while((line=r.readLine())!=null){
                if(line.isEmpty())continue;
                String[] c=line.split(",",-1);
                if(c.length<4)throw new IOException("Повреждённая строка ЭЭГ");
                try{
                    int index=Integer.parseInt(c[0].trim());
                    if(index!=values.size())throw new IOException("Нарушена последовательность отсчётов");
                    long t=Long.parseLong(c[1].trim());
                    double x=Double.parseDouble(c[2].trim());
                    int quality=Integer.parseInt(c[3].trim());
                    values.add(x);times.add(t);
                    flags.add(quality>=50 || Math.abs(x)>12000);
                }catch(NumberFormatException ex){throw new IOException("Нечисловой отсчёт ЭЭГ",ex);}
            }
        }
        int n=values.size();
        double[] eeg=new double[n];long[] t=new long[n];boolean[] a=new boolean[n];
        for(int i=0;i<n;i++){eeg[i]=values.get(i);t[i]=times.get(i);a[i]=flags.get(i);}
        int[] segments=new int[n];
        File segFile=new File(dir,"segments.csv");
        if(segFile.isFile())try(BufferedReader r=new BufferedReader(new FileReader(segFile))){
            r.readLine();
            String line;
            while((line=r.readLine())!=null){
                String[] c=line.split(",",-1);
                if(c.length<2)continue;
                try{
                    int idx=Integer.parseInt(c[0]),segment=Integer.parseInt(c[1]);
                    if(idx>=0&&idx<n)segments[idx]=segment;
                }catch(NumberFormatException ignored){}
            }
        }
        File manual=new File(dir,"manual_artifacts.csv");
        if(manual.isFile())try(BufferedReader r=new BufferedReader(new FileReader(manual))){
            String line;while((line=r.readLine())!=null){
                String[] c=line.split(",",-1);if(c.length<2)continue;
                try {
                    int begin=Integer.parseInt(c[0]),end=Integer.parseInt(c[1]);
                    if(begin<0 || end>n || begin>=end)continue;
                    for(int i=begin;i<end;i++)a[i]=true;
                }catch(NumberFormatException ignored){}
            }
        }
        List<Boundary> marks=new ArrayList<>();
        File markers=new File(dir,"markers.csv");
        if(markers.isFile())try(BufferedReader r=new BufferedReader(new FileReader(markers))){
            r.readLine();
            String line;while((line=r.readLine())!=null){
                String[] c=line.split(",",-1);if(c.length<3)continue;
                try{
                    int id=Integer.parseInt(c[0]),at=Integer.parseInt(c[1]);
                    long tm=Long.parseLong(c[2]);
                    if(at>=0&&at<=n)marks.add(new Boundary(id,at,tm));
                }catch(NumberFormatException ignored){}
            }
        }
        Collections.sort(marks,(m1,m2)->Integer.compare(m1.sample,m2.sample));
        String purpose="",source="UNKNOWN";
        File meta=new File(dir,"metadata.txt");
        if(meta.isFile())try(BufferedReader r=new BufferedReader(new FileReader(meta))){
            String line;while((line=r.readLine())!=null){
                if(line.startsWith("purpose="))purpose=line.substring(8);
                else if(line.startsWith("source="))source=line.substring(7);
            }
        }
        return new Session(dir.getName(),getPatient(dir),purpose,source,eeg,t,a,segments,marks);
    }
}
