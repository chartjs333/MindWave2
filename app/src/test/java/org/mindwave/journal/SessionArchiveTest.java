package org.mindwave.journal;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.FileWriter;
import java.util.List;
import static org.junit.Assert.*;

public class SessionArchiveTest {
    @Rule public TemporaryFolder tmp=new TemporaryFolder();

    @Test public void patientFilterAndMarkerParsing() throws Exception {
        File root=tmp.newFolder("sessions");
        File a=new File(root,"20261211_080000");
        File b=new File(root,"20261211_090000");
        assertTrue(a.mkdir());assertTrue(b.mkdir());
        write(new File(a,"metadata.txt"),"patient=P001\npurpose=Eyes open\n");
        write(new File(b,"metadata.txt"),"patient=P002\npurpose=Eyes closed\n");
        StringBuilder csv=new StringBuilder("index,unix_time_ms,adc,signal_quality\n");
        for(int i=0;i<1024;i++)csv.append(i).append(',')
          .append(1765400000000L+Math.round(i*1000.0/512)).append(",12,0\n");
        write(new File(a,"raw.csv"),csv.toString());
        write(new File(a,"markers.csv"),"marker,at_index,unix_time_ms\n1,0,1765400000000\n2,512,1765400001000\n");
        write(new File(a,"manual_artifacts.csv"),"100,120,manual,1765400000120\n");
        List<File> matches=SessionArchive.listForPatient(root,"P001");
        assertEquals(1,matches.size());
        assertEquals(a.getName(),matches.get(0).getName());
        SessionArchive.Session s=SessionArchive.read(a);
        assertEquals("P001",s.patient);
        assertEquals("Eyes open",s.purpose);
        assertEquals(1024,s.eeg.length);
        assertEquals(2,s.markers.size());
        assertEquals("M1–M2",s.intervalName(0));
        assertTrue(s.suspectedArtifacts[110]);
        assertFalse(s.suspectedArtifacts[150]);
    }
    private void write(File file,String text) throws Exception {
        try(FileWriter out=new FileWriter(file)){out.write(text);}
    }
}
