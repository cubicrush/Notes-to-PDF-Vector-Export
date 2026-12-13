package hu.notesexport.pdf;
// FSRS 4.5 published model, fixed default weights, 90% target retention.
// https://github.com/open-spaced-repetition/awesome-fsrs/wiki/The-Algorithm#fsrs-45
// App policy: 10-minute relearning on Again; no parameter training or fuzz.
final class FsrsMemory {
    static final long DAY=86400000L;
    private static final double[] W={0.4872,1.4003,3.7145,13.8206,5.1618,1.2298,0.8975,0.031,1.6474,0.1367,1.0461,2.1072,0.0793,0.3246,1.587,0.2272,2.8755};
    final double stability,difficulty;
    final long interval;
    private FsrsMemory(double s,double d,long i){stability=s;difficulty=d;interval=i;}
    private static double clamp(double x,double lo,double hi){return Math.max(lo,Math.min(hi,x));}
    static double recall(double elapsed,double stability){return Math.pow(1+19.0/81*Math.max(0,elapsed)/clamp(stability,.01,36500),-.5);}
    static FsrsMemory update(double s,double d,double elapsed,int grade){
        if(grade<1||grade>4)throw new IllegalArgumentException("Invalid rating");
        double ns,nd;
        if(!Double.isFinite(s)||s<=0||!Double.isFinite(d)||d<1||d>10){
            ns=W[grade-1];nd=W[4]-(grade-3)*W[5];
        }else{
            s=clamp(s,.01,36500);double r=recall(Double.isFinite(elapsed)?elapsed:0,s);
            nd=W[7]*W[4]+(1-W[7])*(d-W[6]*(grade-3));
            ns=grade==1?Math.min(s,W[11]*Math.pow(d,-W[12])*(Math.pow(s+1,W[13])-1)*Math.exp(W[14]*(1-r))):
                s*(1+Math.exp(W[8])*(11-d)*Math.pow(s,-W[9])*Math.expm1(W[10]*(1-r))*(grade==2?W[15]:1)*(grade==4?W[16]:1));
        }
        ns=clamp(ns,.01,36500);nd=clamp(nd,1,10);
        return new FsrsMemory(ns,nd,grade==1?600000L:Math.max(1,Math.round(ns))*DAY);
    }
}
