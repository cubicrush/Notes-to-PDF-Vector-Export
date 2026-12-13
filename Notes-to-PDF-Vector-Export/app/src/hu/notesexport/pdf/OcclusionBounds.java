package hu.notesexport.pdf;
final class OcclusionBounds {
    final double left,top,right,bottom;
    private OcclusionBounds(double l,double t,double r,double b){left=l;top=t;right=r;bottom=b;}
    static OcclusionBounds parse(String text){
        String[] parts=text.trim().split(",",-1);
        if(parts.length!=4)throw new IllegalArgumentException("Expected 4 percentages");
        double[] x=new double[4];
        for(int i=0;i<4;i++){x[i]=Double.parseDouble(parts[i].trim());if(!Double.isFinite(x[i])||x[i]<0||x[i]>100)throw new IllegalArgumentException("Invalid percentage");}
        if(x[2]-x[0]<1||x[3]-x[1]<1)throw new IllegalArgumentException("Mask too small");
        return new OcclusionBounds(x[0],x[1],x[2],x[3]);
    }
    int[] pixels(int w,int h){
        if(w<1||h<1)throw new IllegalArgumentException("Invalid image");
        return new int[]{(int)Math.floor(left*w/100),(int)Math.floor(top*h/100),(int)Math.ceil(right*w/100),(int)Math.ceil(bottom*h/100)};
    }
}
