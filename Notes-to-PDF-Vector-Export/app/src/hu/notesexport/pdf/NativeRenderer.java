package hu.notesexport.pdf;
import java.io.*;

final class NativeRenderer {
    private static final boolean AVAILABLE;
    static {
        boolean loaded=false;
        try{System.loadLibrary("notes_native");loaded=true;}
        catch(UnsatisfiedLinkError|SecurityException ignored){}
        AVAILABLE=loaded;
    }
    static boolean available(){return AVAILABLE;}
    private static native int convertNative(String input,String output,String selection);
    static int convert(File input,File output,String selection)throws IOException{
        if(!AVAILABLE)throw new IOException("Native library unavailable");
        int pages=convertNative(input.getAbsolutePath(),output.getAbsolutePath(),selection);
        if(pages<1||!output.isFile()||output.length()<8)throw new IOException("Native renderer status "+pages);
        return pages;
    }
}
