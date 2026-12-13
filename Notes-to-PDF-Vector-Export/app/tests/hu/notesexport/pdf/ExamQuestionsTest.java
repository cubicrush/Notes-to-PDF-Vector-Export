package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
public class ExamQuestionsTest{
 @Test public void choicesUniqueAndCorrect(){
  List<ExamQuestions.Pair> p=new ArrayList<>();
  for(int i=0;i<5;i++)p.add(new ExamQuestions.Pair("Q"+i,"A"+i,"p. "+i));
  List<ExamQuestions.Question> q=ExamQuestions.build(p,4,new Random(42));
  assertEquals(4,q.size());
  for(ExamQuestions.Question item:q){assertEquals(4,new HashSet<>(Arrays.asList(item.options)).size());assertEquals("A"+item.front.substring(1),item.options[item.correct]);}
 }
 @Test public void insufficientDistinctAnswersRejected(){
  assertTrue(ExamQuestions.build(Collections.singletonList(new ExamQuestions.Pair("Q","A","")),10,new Random()).isEmpty());
 }
}
