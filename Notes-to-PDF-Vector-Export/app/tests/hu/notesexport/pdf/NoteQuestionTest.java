package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
public class NoteQuestionTest{
 @Test public void retrievesVerbatimHungarianExcerpt(){
  NoteSearch.Match m=NoteSearch.questionRank("Kinetika","Az aktiválási energia mértékegysége kJ/mol.","Mi az aktiválási energia?");
  assertNotNull(m);assertTrue(m.excerpt.contains("aktiválási energia"));
 }
 @Test public void refusesNoEvidence(){
  assertNull(NoteSearch.questionRank("Kinetika","A reakció elsőrendű.","Mi a desztillációs oszlop?"));
 }
}
