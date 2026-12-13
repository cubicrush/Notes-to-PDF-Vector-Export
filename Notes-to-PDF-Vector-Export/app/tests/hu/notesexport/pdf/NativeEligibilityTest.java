package hu.notesexport.pdf;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.util.zip.*;
public class NativeEligibilityTest {
 private File archive(String name,byte[] data)throws Exception{
  File f=File.createTempFile("native-eligibility-",".zip");
  try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(f))){zip.putNextEntry(new ZipEntry(name));zip.write(data);zip.closeEntry();}
  return f;
 }
 @Test public void rejectsPdfSuffixAndSignature()throws Exception{
  File a=archive("paper.PDF",new byte[]{1,2,3}),b=archive("media.bin","%PDF-1.7".getBytes("UTF-8"));
  try{assertTrue(NativeEligibility.unsupportedReason(a).contains("PDF"));assertTrue(NativeEligibility.unsupportedReason(b).contains("PDF"));}
  finally{a.delete();b.delete();}
 }
 @Test public void allowsSmallOrdinaryArchive()throws Exception{
  File a=archive("page.page",new byte[]{1,2,3});
  try{assertEquals("",NativeEligibility.unsupportedReason(a));}finally{a.delete();}
 }
}
