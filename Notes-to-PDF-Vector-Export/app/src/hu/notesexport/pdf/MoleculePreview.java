package hu.notesexport.pdf;
import android.content.Context;
import android.graphics.*;
import android.view.View;

final class MoleculePreview extends View {
    private final float[] xs,ys;
    private final String[] symbols;
    private final int[][] bonds;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    MoleculePreview(Context context,String mol){
        super(context);
        String[] lines=mol.split("\\r?\\n");
        int n=Integer.parseInt(lines[3].substring(0,3).trim()),m=Integer.parseInt(lines[3].substring(3,6).trim());
        if(n<2||n>100||m<1||m>120||lines.length<5+n+m)throw new IllegalArgumentException("Invalid graph");
        xs=new float[n];ys=new float[n];symbols=new String[n];bonds=new int[m][3];
        for(int i=0;i<n;i++){
            String line=lines[i+4];
            xs[i]=Float.parseFloat(line.substring(0,10).trim());ys[i]=-Float.parseFloat(line.substring(10,20).trim());
            if(!Float.isFinite(xs[i])||!Float.isFinite(ys[i]))throw new IllegalArgumentException("Invalid coordinate");
            symbols[i]=line.substring(31,34).trim();
        }
        for(int i=0;i<m;i++){
            String line=lines[4+n+i];
            for(int j=0;j<3;j++)bonds[i][j]=Integer.parseInt(line.substring(j*3,j*3+3).trim())-(j<2?1:0);
            if(bonds[i][0]<0||bonds[i][0]>=n||bonds[i][1]<0||bonds[i][1]>=n||bonds[i][2]<1||bonds[i][2]>3)throw new IllegalArgumentException("Invalid bond");
        }
        setContentDescription("Molecule candidate with numbered atom labels");
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);canvas.drawColor(Color.WHITE);
        float minX=xs[0],maxX=xs[0],minY=ys[0],maxY=ys[0];
        for(int i=1;i<xs.length;i++){minX=Math.min(minX,xs[i]);maxX=Math.max(maxX,xs[i]);minY=Math.min(minY,ys[i]);maxY=Math.max(maxY,ys[i]);}
        float d=getResources().getDisplayMetrics().density,margin=32*d;
        float scale=Math.min(Math.max(1,getWidth()-2*margin)/Math.max(1,maxX-minX),Math.max(1,getHeight()-2*margin)/Math.max(1,maxY-minY));
        float[] x=new float[xs.length],y=new float[xs.length];
        for(int i=0;i<x.length;i++){x[i]=getWidth()/2f+(xs[i]-(minX+maxX)/2)*scale;y[i]=getHeight()/2f+(ys[i]-(minY+maxY)/2)*scale;}
        paint.setColor(Color.rgb(38,51,48));paint.setStrokeWidth(1.7f*d);paint.setStyle(Paint.Style.STROKE);
        for(int[] b:bonds){
            int a=b[0],z=b[1];float dx=x[z]-x[a],dy=y[z]-y[a],length=(float)Math.hypot(dx,dy);if(length<1)continue;
            for(int k=0;k<b[2];k++){
                float gap=(k-(b[2]-1)/2f)*4*d,ox=-dy/length*gap,oy=dx/length*gap;
                canvas.drawLine(x[a]+ox,y[a]+oy,x[z]+ox,y[z]+oy,paint);
            }
        }
        paint.setStyle(Paint.Style.FILL);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(12*d);
        for(int i=0;i<x.length;i++){
            String label=symbols[i]+(i+1);float w=paint.measureText(label)/2+3*d;
            paint.setColor(Color.WHITE);canvas.drawRect(x[i]-w,y[i]-9*d,x[i]+w,y[i]+9*d,paint);
            paint.setColor(Color.rgb(0,100,86));canvas.drawText(label,x[i],y[i]+4*d,paint);
        }
    }
}
