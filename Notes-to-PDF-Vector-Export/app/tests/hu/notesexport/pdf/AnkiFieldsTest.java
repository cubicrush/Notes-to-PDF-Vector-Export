package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
public class AnkiFieldsTest {
 @Test public void safelyEscapesHtmlAndFieldSeparators(){
  assertEquals("&lt;script&gt;&amp;<br>A B",AnkiFields.html("<script>&\nA\u001fB"));
  assertEquals("Q\u001fA",AnkiFields.join("Q","A"));
  try{AnkiFields.join("Q\u001fX","A");fail();}catch(IllegalArgumentException expected){}
 }
 @Test public void stableGuidAndUnsignedChecksum()throws Exception{
  assertEquals(0xa9993e36L,AnkiFields.checksum("abc"));
  assertEquals(AnkiFields.guid("card-1"),AnkiFields.guid("card-1"));
  assertNotEquals(AnkiFields.guid("card-1"),AnkiFields.guid("card-2"));
 }
}
