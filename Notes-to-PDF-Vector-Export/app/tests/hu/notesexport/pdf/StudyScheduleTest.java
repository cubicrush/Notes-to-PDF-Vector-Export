package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
public class StudyScheduleTest {
    @Test public void successfulReviewIncreasesIntervals(){
        long now=1000;
        assertEquals(1,StudySchedule.nextBox(0,true));
        assertEquals(now+86400000L,StudySchedule.nextDue(now,0,true));
        assertEquals(now+3*86400000L,StudySchedule.nextDue(now,1,true));
        assertEquals(5,StudySchedule.nextBox(5,true));
        assertEquals(now+30*86400000L,StudySchedule.nextDue(now,5,true));
    }
    @Test public void failedReviewReturnsToFirstBox(){
        assertEquals(0,StudySchedule.nextBox(4,false));
        assertEquals(601000L,StudySchedule.nextDue(1000,4,false));
    }
}
