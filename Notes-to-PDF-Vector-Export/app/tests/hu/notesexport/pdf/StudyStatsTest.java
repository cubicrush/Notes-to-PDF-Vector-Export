package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
public class StudyStatsTest {
    @Test public void totalsAndAccuracy(){
        StudyStats s=new StudyStats();
        s.add(0,0,3,2,100);s.add(200,5,7,6,100);
        assertEquals(2,s.cards);assertEquals(1,s.due);assertEquals(1,s.mastered);
        assertEquals(10,s.reviews);assertEquals(8,s.correct);assertEquals(.8,s.accuracy(),1e-10);
    }
    @Test public void clampsInvalidLegacyCounters(){
        StudyStats s=new StudyStats();s.add(0,0,-1,50,100);assertEquals(0,s.reviews);assertEquals(0,s.correct);assertEquals(0,s.accuracy(),0);
    }
}
