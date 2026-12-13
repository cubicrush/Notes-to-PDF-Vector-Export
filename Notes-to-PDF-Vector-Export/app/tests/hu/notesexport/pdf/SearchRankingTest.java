package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
public class SearchRankingTest {
    @Test public void matchesAllTermsWithoutAccentsOrExactOrder(){
        NoteSearch.Match r=NoteSearch.rank("Jegyzet","A hőátadás egy folyamat, amelynél a reaktor hőmérséklete változik.","reaktor hoatadas");
        assertNotNull(r);assertTrue(r.excerpt.contains("reaktor"));
        assertNull(NoteSearch.rank("Jegyzet","A hőátadás fontos.","reaktor hoatadas"));
    }
    @Test public void boostsExactPhraseAndTitle(){
        assertTrue(NoteSearch.rank("Reaktor hőátadás","Reaktor hőátadás","reaktor hoatadas").score>
            NoteSearch.rank("Jegyzet","reaktor és hőátadás","reaktor hoatadas").score);
    }
    @Test public void ignoresPunctuationOnlyQuery(){assertNull(NoteSearch.rank("a","b","!!!"));}
}
