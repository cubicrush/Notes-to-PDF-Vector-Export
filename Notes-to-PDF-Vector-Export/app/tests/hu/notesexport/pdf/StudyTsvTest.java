package hu.notesexport.pdf;
import java.io.StringReader;
import org.junit.Test;
import static org.junit.Assert.*;
public class StudyTsvTest{
 @Test public void plainAnkiTextImport()throws Exception{
  java.util.List<String[]> rows=StudyTsv.parse(new StringReader("\ufeff#separator:tab\n#html:false\nFogalom\tVálasz\n"));
  assertEquals(1,rows.size());assertArrayEquals(new String[]{"Fogalom","Válasz"},rows.get(0));
 }
 @Test public void rejectsUnsupportedFormat(){
  try{StudyTsv.parse(new StringReader("#html:true\nQ\tA"));fail();}catch(java.io.IOException expected){}
  try{StudyTsv.parse(new StringReader("Question\tAnswer\tThird"));fail();}catch(java.io.IOException expected){}
 }
}
