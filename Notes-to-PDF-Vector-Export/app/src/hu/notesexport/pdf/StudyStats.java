package hu.notesexport.pdf;
final class StudyStats {
    int cards,due,mastered;
    long reviews,correct;
    void add(long deadline,int box,int attempts,int hits,long now){
        cards++;if(deadline<=now)due++;if(box>=5)mastered++;
        int valid=Math.max(0,attempts);reviews+=valid;correct+=Math.min(valid,Math.max(0,hits));
    }
    double accuracy(){return reviews==0?0:correct/(double)reviews;}
}
