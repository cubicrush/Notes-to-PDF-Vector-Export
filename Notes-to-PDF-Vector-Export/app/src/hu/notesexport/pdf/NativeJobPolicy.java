package hu.notesexport.pdf;
// Recovery never trusts a partially written staging file. The final input
// name is published only after the staging stream has been synced and closed.
final class NativeJobPolicy {
    static boolean canRestart(String state,boolean completeInput){
        return completeInput&&("copying".equals(state)||"ready".equals(state)||"running".equals(state)||"failed".equals(state));
    }
    static boolean mustCopy(String state,boolean completeInput){
        return "copying".equals(state)&&!completeInput;
    }
    static boolean canCollect(String state,boolean completeResult,boolean attached,boolean idle){
        return "done".equals(state)&&completeResult&&(attached||idle);
    }
}
