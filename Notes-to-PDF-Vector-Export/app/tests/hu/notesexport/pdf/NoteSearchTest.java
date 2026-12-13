package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
public class NoteSearchTest {
    @Test public void findsHungarianTextWithoutAccents(){
        assertEquals("Árvíztűrő tükörfúrógép",NoteSearch.excerpt("Árvíztűrő tükörfúrógép","arvizturo"));
    }
    @Test public void retainsOriginalCombiningMarksAndSupplementaryCharacters(){
        String s="🧪 A\u0301rvi\u0301z";
        assertEquals(s,NoteSearch.excerpt(s,"arviz"));
        assertNull(NoteSearch.excerpt(s,"unrelated"));
    }
    @Test public void refusesEmptyQuery(){assertNull(NoteSearch.excerpt("abc","  "));}
    @Test public void xmlEscapesTextAndDropsInvalidControls(){assertEquals("árvíz &amp; &lt; &gt; 🧪",NoteText.xml("árvíz & < > \u0001🧪"));}
}
