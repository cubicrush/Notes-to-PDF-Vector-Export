package hu.notesexport.pdf;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
final class AnkiFields {
    static String html(String s){
        return s.replace("\u001f"," ").replace("\u0000","").replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;").replace("\r\n","\n").replace("\r","\n").replace("\n","<br>");
    }
    static String join(String front,String back){
        if(front.indexOf('\u001f')>=0||back.indexOf('\u001f')>=0)throw new IllegalArgumentException("Invalid field separator");
        return front+"\u001f"+back;
    }
    static long checksum(String text)throws Exception{
        byte[] digest=MessageDigest.getInstance("SHA-1").digest(text.getBytes(StandardCharsets.UTF_8));
        return ((digest[0]&255L)<<24)|((digest[1]&255L)<<16)|((digest[2]&255L)<<8)|(digest[3]&255L);
    }
    static String guid(String id)throws Exception{
        byte[] hash=MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(java.util.Arrays.copyOf(hash,12));
    }
}
