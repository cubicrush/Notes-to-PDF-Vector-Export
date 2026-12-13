package hu.notesexport.pdf;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

final class NoteText {
    static String plain(String json, boolean markdown) throws JSONException {
        JSONArray pages=new JSONArray(json);StringBuilder out=new StringBuilder();
        for(int i=0;i<pages.length();i++){
            JSONObject p=pages.getJSONObject(i);
            out.append(markdown?"## ":"").append("Page ").append(p.getInt("page")).append("\n\n").append(p.getString("text")).append("\n\n");
        }
        return out.toString();
    }
    static String xml(String value){
        StringBuilder out=new StringBuilder();
        value.codePoints().forEach(c->{
            if(c==38)out.append("&amp;");else if(c==60)out.append("&lt;");else if(c==62)out.append("&gt;");
            else if(c==9||c==10||c==13||(c>=32&&c<=0xd7ff)||(c>=0xe000&&c<=0xfffd)||(c>=0x10000&&c<=0x10ffff))out.appendCodePoint(c);
        });return out.toString();
    }
    static void write(OutputStream out,String json,String format) throws IOException,JSONException {
        String text=plain(json,format.equals("md"));
        if(!format.equals("docx")){out.write(text.getBytes(StandardCharsets.UTF_8));return;}
        try(ZipOutputStream zip=new ZipOutputStream(out)){
            entry(zip,"[Content_Types].xml","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>");
            entry(zip,"_rels/.rels","<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>");
            StringBuilder doc=new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
            JSONArray pages=new JSONArray(json);
            for(int i=0;i<pages.length();i++){
                JSONObject p=pages.getJSONObject(i);
                doc.append("<w:p><w:pPr><w:outlineLvl w:val=\"0\"/></w:pPr><w:r><w:rPr><w:b/><w:sz w:val=\"28\"/></w:rPr><w:t>Page ").append(p.getInt("page")).append("</w:t></w:r></w:p>");
                for(String line:p.getString("text").split("\\r?\\n",-1))doc.append("<w:p><w:r><w:t xml:space=\"preserve\">").append(xml(line)).append("</w:t></w:r></w:p>");
            }
            doc.append("<w:sectPr/></w:body></w:document>");
            entry(zip,"word/document.xml",doc.toString());
        }
    }
    private static void entry(ZipOutputStream z,String name,String value)throws IOException{
        z.putNextEntry(new ZipEntry(name));z.write(value.getBytes(StandardCharsets.UTF_8));z.closeEntry();
    }
}
