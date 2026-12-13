package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.DocumentBuilderFactory;
public class SlideDeckTest {
    @Test public void fitsWithoutCropping(){
        long[] p=SlideDeck.fit(600,800);assertEquals(SlideDeck.HEIGHT,p[3]);assertTrue(p[0]>0);assertEquals(0,p[1]);
    }
    @Test public void packageHasSlidesImagesAndWellFormedXml()throws Exception{
        byte[] image=java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRcoAAAAASUVORK5CYII=");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        SlideDeck.write(out,2,i->new SlideDeck.Image(image,1,1));
        Set<String> names=new HashSet<>();
        try(ZipInputStream z=new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))){
            for(ZipEntry e;(e=z.getNextEntry())!=null;){
                names.add(e.getName());ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] b=new byte[1024];int n;while((n=z.read(b))!=-1)data.write(b,0,n);
                if(e.getName().endsWith(".xml")||e.getName().endsWith(".rels"))DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(data.toByteArray()));
            }
        }
        assertTrue(names.contains("ppt/slides/slide2.xml"));assertTrue(names.contains("ppt/media/image2.png"));assertTrue(names.contains("ppt/theme/theme1.xml"));
    }
    @Test public void refusesOversizedDeck(){try{SlideDeck.write(new ByteArrayOutputStream(),51,i->null);fail();}catch(IOException expected){}}
}
