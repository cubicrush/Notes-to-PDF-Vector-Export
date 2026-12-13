package hu.notesexport.pdf;
import java.io.*;
import java.util.*;
final class StudyTsv {
    static List<String[]> parse(Reader reader)throws IOException{
        BufferedReader in=new BufferedReader(reader);List<String[]> out=new ArrayList<>();
        int count=0;String line;
        while((line=in.readLine())!=null){
            count+=line.length();if(count>300000)throw new IOException("Import too large");
            if(line.startsWith("\ufeff"))line=line.substring(1);
            if(line.trim().isEmpty())continue;
            if(line.startsWith("#")){
                if(line.equalsIgnoreCase("#separator:tab")||line.equalsIgnoreCase("#html:false"))continue;
                throw new IOException("Unsupported header; use plain two-column TSV");
            }
            String[] parts=line.split("\t",-1);
            if(parts.length!=2||parts[0].trim().length()<2||parts[0].length()>300||parts[1].trim().isEmpty()||parts[1].length()>500)throw new IOException("Invalid two-column row");
            out.add(new String[]{parts[0].trim(),parts[1].trim()});
            if(out.size()>500)throw new IOException("Too many cards");
        }
        if(out.isEmpty())throw new IOException("No cards");
        return out;
    }
}
