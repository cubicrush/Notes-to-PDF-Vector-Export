package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
public class ExportDimensionsTest {
    @Test public void ordinaryPageFits(){assertArrayEquals(new int[]{1700,2200},ExportDimensions.fit(612,792,200,8000000));}
    @Test public void largePageRespectsPixelAndEdgeLimit(){
        int[] s=ExportDimensions.fit(20000,20000,200,8000000);
        assertTrue((long)s[0]*s[1]<=8000000);assertTrue(s[0]<=16384);
        assertArrayEquals(new int[]{1,16384},ExportDimensions.fit(1,Integer.MAX_VALUE,200,8000000));
    }
}
