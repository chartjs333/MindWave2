package org.mindwave.journal;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Non-destructive import of ONE session exported by original EEG Journal v1.5/v1.6.
 * Original ZIP is preserved byte-for-byte as original_export.zip.
 * Derived raw.csv/markers.csv are explicitly separate, not replacements for original data.
 * Source is selected by evidence from session metadata/folder names, never guessed from signal.
 */
public final class LegacySessionImporter {
    private LegacySessionImporter() {}

    public static final class Result {
        public final File directory;
        public final int samples, markerBoundaries;
        public final String source;
        public final boolean absoluteTimestamps;
        Result(File directory,int samples,int markerBoundaries,String source,boolean absoluteTimestamps){
            this.directory=directory;this.samples=samples;this.markerBoundaries=markerBoundaries;
            this.source=source;this.absoluteTimestamps=absoluteTimestamps;
        }
    }
    private static final long MAX_ZIP_BYTES=2L*1024*1024*1024;
    private static final long MAX_UNPACKED_BYTES=3L*1024*1024*1024;
    private static final int MAX_ENTRIES=1000;

    public static Result importZip(InputStream input,File sessionsRoot,String patient) throws IOException {
        if(input==null || sessionsRoot==null)throw new IllegalArgumentException("Input and directory required");
        if(!sessionsRoot.isDirectory() && !sessionsRoot.mkdirs())
            throw new IOException("Cannot create sessions directory");
        String patientName=(patient==null || patient.trim().isEmpty())?"no patient":patient.trim();
        String uid=UUID.randomUUID().toString().replace("-","").substring(0,12);
        File stage=new File(sessionsRoot,".legacy_stage_"+uid);
        if(!stage.mkdir())throw new IOException("Cannot create staging directory");
        try {
            File originalZip=new File(stage,"original_export.zip");
            long zipped=0;
            try(OutputStream out=new BufferedOutputStream(new FileOutputStream(originalZip))){
                byte[] buf=new byte[32768];int n;
                while((n=input.read(buf))!=-1){
                    zipped+=n;if(zipped>MAX_ZIP_BYTES)throw new IOException("ZIP too large");
                    out.write(buf,0,n);
                }
            }
            File unpacked=new File(stage,"unpacked");
            if(!unpacked.mkdir())throw new IOException("Cannot create extraction directory");
            ArrayList<File> rawCandidates=new ArrayList<>();
            long decoded=0;int entries=0;
            String canonical=unpacked.getCanonicalPath()+File.separator;
            try(ZipInputStream zin=new ZipInputStream(new BufferedInputStream(new FileInputStream(originalZip)))){
                ZipEntry item;
                while((item=zin.getNextEntry())!=null){
                    if(++entries>MAX_ENTRIES)throw new IOException("Too many ZIP entries");
                    String name=item.getName().replace('\\','/');
                    if(name.startsWith("/") || name.contains("../") || name.equals("..") ||
                        name.indexOf((char)0)>=0)throw new IOException("Unsafe ZIP entry: "+name);
                    File out=new File(unpacked,name);
                    if(!out.getCanonicalPath().startsWith(canonical))
                        throw new IOException("ZIP path traversal denied");
                    if(item.isDirectory()){
                        if(!out.isDirectory() && !out.mkdirs())throw new IOException("Cannot create ZIP folder");
                    } else {
                        File parent=out.getParentFile();
                        if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Cannot create ZIP parent");
                        try(OutputStream dst=new BufferedOutputStream(new FileOutputStream(out))){
                            byte[] buf=new byte[32768];int n;
                            while((n=zin.read(buf))!=-1){
                                decoded+=n;
                                if(decoded>MAX_UNPACKED_BYTES)throw new IOException("ZIP expands beyond limit");
                                dst.write(buf,0,n);
                            }
                        }
                        if(out.getName().equalsIgnoreCase("raw.csv"))rawCandidates.add(out);
                    }
                    zin.closeEntry();
                }
            }
            if(rawCandidates.size()!=1)
                throw new IOException("Expected exactly one EEG session raw.csv, found "+rawCandidates.size()+
                    ". Export one original session per ZIP.");
            File raw=rawCandidates.get(0);
            File sourceFolder=raw.getParentFile();
            RawInfo info=convertRaw(raw,new File(stage,"raw.csv"),new File(stage,"segments.csv"));
            File originalMarkers=new File(sourceFolder,"markers.csv");
            int nmarkers=convertMarkers(originalMarkers,new File(stage,"markers.csv"),info.samples,info.startMs);
            String source=detectSource(sourceFolder);
            try(BufferedWriter out=new BufferedWriter(new OutputStreamWriter(
                    new FileOutputStream(new File(stage,"metadata.txt")),StandardCharsets.UTF_8))){
                out.write("patient="+patientName.replace("\n"," ")+"\n");
                out.write("purpose=Imported from original EEG Journal\n");
                out.write("source="+source+"\n");
                out.write("legacy_format=EEG_Journal_v1.5_v1.6\n");
                out.write("legacy_timestamps_absolute="+info.absolute+"\n");
                out.write("legacy_samples="+info.samples+"\n");
                out.write("legacy_preserved_archive=original_export.zip\n");
            }
            // Copies of proprietary bands, gaps and annotations are preserved in original_export.zip.
            // Keep a direct top-level copy of bands.csv for future band comparison.
            File originalBands=new File(sourceFolder,"bands.csv");
            if(originalBands.isFile())copy(originalBands,new File(stage,"legacy_bands.csv"));
            deleteTree(unpacked); // archive remains byte-for-byte in original_export.zip
            File target=new File(sessionsRoot,"LEGACY_"+(source.equals("DEMO_SYNTHETIC")?"DEMO_":"EEG_")+uid);
            if(!stage.renameTo(target))throw new IOException("Cannot finalize imported session");
            return new Result(target,info.samples,nmarkers,source,info.absolute);
        }finally {
            if(stage.exists())deleteTree(stage);
        }
    }

    private static final class RawInfo {
        final int samples;final long startMs;final boolean absolute;
        RawInfo(int samples,long startMs,boolean absolute){
            this.samples=samples;this.startMs=startMs;this.absolute=absolute;
        }
    }
    private static RawInfo convertRaw(File source,File destination,File segmentsFile) throws IOException {
        int count=0;Long baseMillis=null;boolean absolute=false;
        try(BufferedReader in=new BufferedReader(new InputStreamReader(
                new FileInputStream(source),StandardCharsets.UTF_8));
            BufferedWriter out=new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(destination),StandardCharsets.UTF_8));
            BufferedWriter segments=new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(segmentsFile),StandardCharsets.UTF_8))) {
            String first=in.readLine();
            if(first==null)throw new IOException("Empty legacy raw.csv");
            Map<String,Integer> cols=columns(parseCsv(first));
            int valueCol=require(cols,"raw_eeg"),nominalCol=require(cols,"t_nominal_s");
            int receivedCol=cols.containsKey("t_recv_s")?cols.get("t_recv_s"):nominalCol;
            int utcCol=cols.containsKey("recv_utc")?cols.get("recv_utc"):-1;
            int qualityCol=cols.containsKey("poor_signal")?cols.get("poor_signal"):-1;
            int segmentCol=cols.containsKey("segment_id")?cols.get("segment_id"):-1;
            out.write("index,unix_time_ms,adc,signal_quality\n");
            segments.write("index,segment_id\n");
            String line;
            while((line=in.readLine())!=null){
                if(line.isEmpty())continue;
                List<String> cells=parseCsv(line);
                double eeg=parseDouble(cell(cells,valueCol),Double.NaN);
                if(!Double.isFinite(eeg))throw new IOException("Invalid EEG value at row "+count);
                double elapsed=parseDouble(cell(cells,receivedCol),Double.NaN);
                if(!Double.isFinite(elapsed))elapsed=parseDouble(cell(cells,nominalCol),Double.NaN);
                if(!Double.isFinite(elapsed))throw new IOException("Missing time at row "+count);
                Long utc=utcCol<0?null:parseUtc(cell(cells,utcCol));
                long time;
                if(utc!=null){
                    if(baseMillis==null)baseMillis=utc-Math.round(elapsed*1000);
                    time=utc;absolute=true;
                } else {
                    // Relative fallback: do not silently invent the recording date.
                    time=(baseMillis==null?0:baseMillis)+Math.round(elapsed*1000.0);
                }
                int poor=(int)parseDouble(cell(cells,qualityCol),-1);
                int segment=(int)parseDouble(cell(cells,segmentCol),0);
                out.write(count+","+time+","+eeg+","+poor+"\n");
                segments.write(count+","+segment+"\n");
                count++;
                if(count>50_000_000)throw new IOException("Too many samples for import");
            }
        }
        if(count==0)throw new IOException("No EEG data in legacy raw.csv");
        return new RawInfo(count,baseMillis==null?0:baseMillis,absolute);
    }
    private static int convertMarkers(File source,File dest,int totalSamples,long startMs) throws IOException {
        // Preserve event-time semantics, including undo; original events remain in original_export.zip.
        ArrayList<long[]> boundaries=new ArrayList<>();
        boundaries.add(new long[]{0,0,startMs});
        int endIndex=totalSamples,maxId=0;
        long endTime=startMs;
        if(source.isFile())try(BufferedReader in=new BufferedReader(new InputStreamReader(
                new FileInputStream(source),StandardCharsets.UTF_8))){
            String header=in.readLine();
            if(header!=null){
                Map<String,Integer> cols=columns(parseCsv(header));
                int eventCol=require(cols,"event"), idCol=require(cols,"marker_id");
                int indexCol=require(cols,"next_sample_index");
                int secondsCol=cols.containsKey("t_s")?cols.get("t_s"):-1;
                int utcCol=cols.containsKey("utc")?cols.get("utc"):-1;
                String line;
                while((line=in.readLine())!=null){
                    List<String> row=parseCsv(line);
                    String event=cell(row,eventCol).trim().toLowerCase(Locale.ROOT);
                    int id=(int)parseDouble(cell(row,idCol),0);
                    int at=(int)parseDouble(cell(row,indexCol),0);
                    at=Math.max(0,Math.min(totalSamples,at));
                    Long absolute=utcCol<0?null:parseUtc(cell(row,utcCol));
                    long timestamp=absolute==null?
                        startMs+Math.round(parseDouble(cell(row,secondsCol),0)*1000):absolute;
                    if(event.equals("start")){
                        boundaries.set(0,new long[]{0,at,timestamp});
                    }else if(event.equals("mark")){
                        if(id>0){maxId=Math.max(maxId,id);boundaries.add(new long[]{id,at,timestamp});}
                    } else if(event.equals("undo")){
                        for(int i=boundaries.size()-1;i>=1;i--)
                            if(id==0||boundaries.get(i)[0]==id){boundaries.remove(i);break;}
                    } else if(event.equals("stop")){
                        endIndex=at;endTime=timestamp;
                    }
                }
            }
        }
        long[] stop=new long[]{maxId+1,endIndex,endTime};
        boundaries.add(stop);
        Collections.sort(boundaries,(a,b)->Long.compare(a[1],b[1]));
        try(BufferedWriter out=new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(dest),StandardCharsets.UTF_8))){
            out.write("marker,at_index,unix_time_ms\n");
            for(long[] edge:boundaries)
                out.write(edge[0]+","+edge[1]+","+edge[2]+"\n");
        }
        return boundaries.size();
    }
    private static String detectSource(File originalFolder)throws IOException {
        if(originalFolder.getName().toUpperCase(Locale.ROOT).startsWith("DEMO_"))
            return "DEMO_SYNTHETIC";
        File json=new File(originalFolder,"session.json");
        if(json.isFile()){
            String text=readSmall(json,65536).toUpperCase(Locale.ROOT);
            if(text.contains("DEMO")||text.contains("SYNTHETIC"))return "DEMO_SYNTHETIC";
            if(text.contains("MINDWAVE")||text.contains("NEUROSKY"))return "MINDWAVE_SPP";
        }
        if(originalFolder.getName().toUpperCase(Locale.ROOT).startsWith("EEG_"))
            return "MINDWAVE_SPP";
        return "LEGACY_SOURCE_UNKNOWN";
    }
    private static Map<String,Integer> columns(List<String> heading){
        Map<String,Integer> fields=new HashMap<>();
        for(int i=0;i<heading.size();i++)
            fields.put(heading.get(i).replace("\\uFEFF","").trim(),i);
        return fields;
    }
    private static int require(Map<String,Integer> map,String name)throws IOException{
        Integer index=map.get(name);
        if(index==null)throw new IOException("Missing legacy CSV column "+name);
        return index;
    }
    private static String cell(List<String> list,int index){
        return index<0||index>=list.size()?"":list.get(index);
    }
    private static double parseDouble(String text,double fallback){
        try{return Double.parseDouble(text.trim());}
        catch(Exception ignored){return fallback;}
    }
    private static Long parseUtc(String t){
        if(t==null||t.trim().isEmpty())return null;
        try{return Instant.parse(t.trim()).toEpochMilli();}
        catch(Exception e){
            try{return OffsetDateTime.parse(t.trim()).toInstant().toEpochMilli();}
            catch(Exception ignored){return null;}
        }
    }
    /** CSV quoting supports double escaped quotation marks and comma inside action names. */
    private static List<String> parseCsv(String line){
        ArrayList<String> result=new ArrayList<>();StringBuilder cell=new StringBuilder();
        boolean quoted=false;
        for(int i=0;i<line.length();i++){
            char c=line.charAt(i);
            if(c=='"'){
                if(quoted&&i+1<line.length()&&line.charAt(i+1)=='"'){cell.append('"');i++;}
                else quoted=!quoted;
            } else if(c==','&&!quoted){result.add(cell.toString());cell.setLength(0);}
            else cell.append(c);
        }
        result.add(cell.toString());return result;
    }
    private static String readSmall(File file,int max)throws IOException {
        if(file.length()>max)throw new IOException("Session metadata is unexpectedly large");
        try(Reader r=new InputStreamReader(new FileInputStream(file),StandardCharsets.UTF_8)){
            char[] out=new char[max];int count=r.read(out);
            return count<0?"":new String(out,0,count);
        }
    }
    private static void copy(File a,File b)throws IOException{
        try(InputStream in=new BufferedInputStream(new FileInputStream(a));
            OutputStream out=new BufferedOutputStream(new FileOutputStream(b))){
            byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
        }
    }
    private static void deleteTree(File file){
        if(file.isDirectory()){
            File[] files=file.listFiles();if(files!=null)for(File entry:files)deleteTree(entry);
        }
        file.delete();
    }
}
