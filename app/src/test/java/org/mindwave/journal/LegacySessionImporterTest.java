package org.mindwave.journal;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.junit.Assert.*;

public final class LegacySessionImporterTest {
    @Rule public TemporaryFolder temporary=new TemporaryFolder();

    @Test public void importsOriginalFormatWithoutErasingOriginal() throws Exception {
        ByteArrayOutputStream encoded=new ByteArrayOutputStream();
        try(ZipOutputStream zip=new ZipOutputStream(encoded)){
            StringBuilder eeg=new StringBuilder(
                "sample_index,t_nominal_s,t_recv_s,raw_eeg,poor_signal,decode_errors,action_id,action_name,state_id,state_name,zone_occurrence,zone_id,recv_utc,segment_id\n");
            for(int i=0;i<1400;i++){
                int segment=(i<700?1:2);
                double sec=i/512.0+(i>=700?2:0);
                eeg.append(i).append(',').append(i/512.0).append(',').append(sec)
                    .append(',').append(20*Math.sin(i*.13)).append(",0,0,0,none,0,none,1,1,")
                    .append(java.time.Instant.ofEpochMilli(1765400000000L+Math.round(sec*1000.0)))
                    .append(',').append(segment).append('\n');
            }
            put(zip,"EEG_20261211_100000/raw.csv",eeg.toString());
            put(zip,"EEG_20261211_100000/markers.csv",
                "event,marker_id,t_s,next_sample_index,band_packets_received,utc,color\n"+
                "start,0,0,0,0,2026-12-11T10:00:00Z,0\n"+
                "mark,1,0.5,256,0,2026-12-11T10:00:00.5Z,0\n"+
                "mark,2,1.1,560,1,2026-12-11T10:00:01.1Z,0\n"+
                "undo,2,1.2,570,1,2026-12-11T10:00:01.2Z,0\n"+
                "mark,3,1.4,720,1,2026-12-11T10:00:01.4Z,0\n"+
                "stop,4,4.8,1400,1,2026-12-11T10:00:04.8Z,0\n");
            put(zip,"EEG_20261211_100000/session.json", "{\"source\":\"MindWave Mobile 2\"}");
            put(zip,"EEG_20261211_100000/bands.csv","t_recv_s,delta\n0.1,40\n");
        }
        byte[] original=encoded.toByteArray();
        File storage=temporary.newFolder("sessions");
        LegacySessionImporter.Result result=LegacySessionImporter.importZip(
            new ByteArrayInputStream(original),storage,"P-0021");
        assertEquals(1400,result.samples);
        assertEquals(4,result.markerBoundaries); // start, M1, M3, stop
        assertTrue(result.absoluteTimestamps);
        assertEquals("MINDWAVE_SPP",result.source);
        assertArrayEquals(original,Files.readAllBytes(new File(result.directory,
            "original_export.zip").toPath()));
        SessionArchive.Session loaded=SessionArchive.read(result.directory);
        assertEquals("P-0021",loaded.patient);
        assertEquals(1400,loaded.eeg.length);
        assertEquals(4,loaded.markers.size());
        assertEquals(0,loaded.markers.get(0).sample);
        assertEquals(256,loaded.markers.get(1).sample);
        assertEquals(720,loaded.markers.get(2).sample);
        assertEquals(1400,loaded.markers.get(3).sample);
    }

    @Test public void rejectsZipSlipAndKeepsNoSession()throws Exception{
        ByteArrayOutputStream blob=new ByteArrayOutputStream();
        try(ZipOutputStream zip=new ZipOutputStream(blob)){
            put(zip,"../outside/raw.csv","fake");
        }
        File home=temporary.newFolder("bad");
        try{
            LegacySessionImporter.importZip(new ByteArrayInputStream(blob.toByteArray()),home,"no patient");
            fail("ZIP path traversal was not rejected");
        }catch(IOException expected){assertTrue(expected.getMessage().contains("ZIP"));}
        assertEquals(0,home.list().length);
    }

    private static void put(ZipOutputStream out,String name,String value)throws IOException{
        out.putNextEntry(new ZipEntry(name));
        out.write(value.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }
}
