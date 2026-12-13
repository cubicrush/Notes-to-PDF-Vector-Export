package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
public class FsrsMemoryTest {
 @Test public void initialStatesAndRetention(){
  FsrsMemory a=FsrsMemory.update(0,0,0,3);
  assertEquals(3.7145,a.stability,1e-8);assertEquals(5.1618,a.difficulty,1e-8);
  assertEquals(4*FsrsMemory.DAY,a.interval);assertEquals(.9,FsrsMemory.recall(a.stability,a.stability),1e-10);
 }
 @Test public void ratingChangesMemory(){
  FsrsMemory a=FsrsMemory.update(10,5,10,1),h=FsrsMemory.update(10,5,10,2),g=FsrsMemory.update(10,5,10,3),e=FsrsMemory.update(10,5,10,4);
  assertTrue(a.stability<=10);assertEquals(600000L,a.interval);assertTrue(h.stability<g.stability&&g.stability<e.stability);assertTrue(a.difficulty>e.difficulty);
 }
 @Test public void boundedAndFinite(){
  FsrsMemory m=FsrsMemory.update(36500,10,1e9,4);assertTrue(m.stability<=36500);assertTrue(m.difficulty>=1&&m.difficulty<=10);
 }
}
