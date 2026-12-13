package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
public class NativeJobPolicyTest {
    @Test public void onlyCompleteInputCanRestart(){
        for(String s:new String[]{"copying","ready","running","failed"}){
            assertTrue(NativeJobPolicy.canRestart(s,true));
            assertFalse(NativeJobPolicy.canRestart(s,false));
        }
        for(String s:new String[]{"","done","cancelled","invalid"})
            assertFalse(NativeJobPolicy.canRestart(s,true));
    }
    @Test public void recoversCrashBetweenInputRenameAndStateCommit(){
        assertFalse(NativeJobPolicy.mustCopy("copying",true));
        assertTrue(NativeJobPolicy.canRestart("copying",true));
        assertTrue(NativeJobPolicy.mustCopy("copying",false));
    }
    @Test public void onlyCompletedResultMayReplaceExistingPreview(){
        assertFalse(NativeJobPolicy.canCollect("running",true,true,true));
        assertFalse(NativeJobPolicy.canCollect("done",false,true,true));
        assertFalse(NativeJobPolicy.canCollect("done",true,false,false));
        assertTrue(NativeJobPolicy.canCollect("done",true,false,true));
        assertTrue(NativeJobPolicy.canCollect("done",true,true,false));
    }
}
