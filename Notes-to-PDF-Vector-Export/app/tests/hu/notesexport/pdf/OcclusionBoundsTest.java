package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
public class OcclusionBoundsTest {
    @Test public void scalesWithImageSize(){
        assertArrayEquals(new int[]{100,100,300,450},OcclusionBounds.parse("10,20,30,90").pixels(1000,500));
    }
    @Test public void rejectsInvalidMasks(){
        for(String s:new String[]{"-1,2,30,40","10,20,5,50","10,20,10,50","NaN,0,20,30","0,0,100,101","0,2,3"}){
            try{OcclusionBounds.parse(s);fail(s);}catch(IllegalArgumentException expected){}
        }
    }
}
