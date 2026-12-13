package hu.notesexport.pdf;
final class ExportDimensions {
    static int[] fit(int width,int height,int dpi,int maxPixels){
        if(width<1||height<1||dpi<1||maxPixels<1)throw new IllegalArgumentException("Invalid dimensions");
        double scale=Math.min(dpi/72.0,Math.sqrt(maxPixels/((double)width*height)));
        // Avoid oversized single dimensions, including extreme continuous pages.
        scale=Math.min(scale,16384.0/Math.max(width,height));
        int w=Math.max(1,(int)Math.floor(width*scale)),h=Math.max(1,(int)Math.floor(height*scale));
        if((long)w*h>maxPixels){if(w>=h)w=Math.max(1,maxPixels/h);else h=Math.max(1,maxPixels/w);}
        return new int[]{w,h};
    }
}
