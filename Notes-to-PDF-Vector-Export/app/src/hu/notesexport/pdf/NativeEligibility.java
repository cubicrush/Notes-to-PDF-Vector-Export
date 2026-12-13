package hu.notesexport.pdf;
import java.io.*;
import java.util.*;
import java.util.zip.*;

// Native output does not currently reconstruct embedded PDF paper. Keep
// complex or memory-heavy archives on the existing composition path.
final class NativeEligibility {
    static final long EXPANDED_LIMIT=128L*1024*1024;
    static String unsupportedReason(File file)throws IOException{
        try(ZipFile zip=new ZipFile(file)){
            int count=0;long expanded=0;Enumeration<? extends ZipEntry> entries=zip.entries();
            while(entries.hasMoreElements()){
                ZipEntry e=entries.nextElement();if(++count>5000)return "Too many archive entries";
                if(e.isDirectory())continue;
                long size=e.getSize();if(size<0||size>EXPANDED_LIMIT-expanded)return "Large expanded archive";
                expanded+=size;
                if(e.getName().toLowerCase(Locale.ROOT).endsWith(".pdf"))return "Embedded PDF background";
                // Some Samsung resource suffixes are misleading.
                if(size>=5)try(InputStream in=zip.getInputStream(e)){
                    byte[] magic=new byte[5];int n=0,r;
                    while(n<5&&(r=in.read(magic,n,5-n))>0)n+=r;
                    if(n==5&&magic[0]=='%'&&magic[1]=='P'&&magic[2]=='D'&&magic[3]=='F'&&magic[4]=='-')return "Embedded PDF resource";
                }
            }
            return "";
        }
    }
}
