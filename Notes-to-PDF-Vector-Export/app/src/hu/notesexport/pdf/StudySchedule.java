package hu.notesexport.pdf;
final class StudySchedule {
    private static final long DAY=86400000L, RETRY=600000L;
    private static final int[] DAYS={0,1,3,7,14,30};
    static int nextBox(int box,boolean known){return known?Math.min(DAYS.length-1,Math.max(0,box)+1):0;}
    static long nextDue(long now,int box,boolean known){
        return now+(known?DAYS[nextBox(box,true)]*DAY:RETRY);
    }
}
