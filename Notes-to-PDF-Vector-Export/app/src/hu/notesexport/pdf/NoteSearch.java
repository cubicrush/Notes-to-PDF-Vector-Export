package hu.notesexport.pdf;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Locale;

final class NoteSearch {
    private static final java.util.regex.Pattern MARKS=java.util.regex.Pattern.compile("\\p{M}+");
    private static String fold(String value){
        return MARKS.matcher(Normalizer.normalize(value,Normalizer.Form.NFD).toLowerCase(Locale.ROOT)).replaceAll("");
    }
    static final class Match {
        final double score;final String excerpt;
        Match(double score,String excerpt){this.score=score;this.excerpt=excerpt;}
    }
    static Match rank(String title,String text,String query){
        if(query==null||query.length()>300)return null;
        String phrase=fold(query.trim());
        java.util.LinkedHashSet<String> terms=new java.util.LinkedHashSet<>();
        for(String t:phrase.split("[^\\p{L}\\p{N}]+"))if(!t.isEmpty())terms.add(t);
        if(terms.isEmpty()||terms.size()>12)return null;
        String body=fold(text),name=fold(title);
        double score=0;String focus=null;
        for(String term:terms){
            int occurrences=0,at=0;
            while(occurrences<8&&(at=body.indexOf(term,at))>=0){occurrences++;at+=term.length();}
            boolean inTitle=name.contains(term);
            if(occurrences==0&&!inTitle)return null;
            score+=Math.log1p(occurrences)+(inTitle?2.5:0);
            if(focus==null&&occurrences>0)focus=term;
        }
        if(body.contains(phrase)){score+=4;focus=phrase;}
        if(name.contains(phrase))score+=5;
        String sample=focus==null?text.substring(0,Math.min(text.length(),150)):excerpt(text,focus);
        if(sample==null)sample=text.substring(0,Math.min(text.length(),150));
        return new Match(score,sample);
    }
    // Extractive question retrieval, not a semantic embedding model. Ignore
    // common interrogative words; rank source passages by matched term coverage.
    static Match questionRank(String title,String text,String query){
        if(query==null||query.length()>300)return null;
        java.util.Set<String> stop=new java.util.HashSet<>(java.util.Arrays.asList(
            "mi","mit","milyen","melyik","hogyan","miert","mennyi","az","a","egy","es","van","is","what","which","why","how","the","of","a","an","and","is","are","does","do","to","in"));
        java.util.LinkedHashSet<String> terms=new java.util.LinkedHashSet<>();
        for(String word:fold(query).split("[^\\p{L}\\p{N}]+"))if(word.length()>=2&&!stop.contains(word))terms.add(word);
        if(terms.isEmpty()||terms.size()>20)return null;
        String body=fold(text),name=fold(title),focus=null;double score=0;int matched=0;
        for(String term:terms){
            boolean hit=body.contains(term);
            if(!hit&&!name.contains(term))continue;
            matched++;score+=hit?2:1;
            if(hit&&(focus==null||term.length()>focus.length()))focus=term;
        }
        if(focus==null||matched<Math.max(1,(terms.size()+1)/2))return null;
        score+=4.0*matched/terms.size();
        String passage=excerpt(text,focus);
        return passage==null?null:new Match(score,passage);
    }
    static String excerpt(String text,String query){
        String needle=fold(query.trim());
        if(needle.isEmpty())return null;
        StringBuilder normalized=new StringBuilder();ArrayList<Integer> positions=new ArrayList<>();
        for(int i=0;i<text.length();){
            int start=i,cp=text.codePointAt(i);i+=Character.charCount(cp);
            // Keep combining marks with their base character for original offsets.
            while(i<text.length()){
                int type=Character.getType(text.codePointAt(i));
                if(type!=Character.NON_SPACING_MARK&&type!=Character.COMBINING_SPACING_MARK&&type!=Character.ENCLOSING_MARK)break;
                i+=Character.charCount(text.codePointAt(i));
            }
            String part=fold(text.substring(start,i));normalized.append(part);
            for(int n=0;n<part.length();n++)positions.add(start);
        }
        int at=normalized.indexOf(needle);if(at<0)return null;
        int from=Math.max(0,positions.get(at)-50);
        int end=at+needle.length();
        int matchEnd=end<positions.size()?positions.get(end):text.length();
        int to=Math.min(text.length(),matchEnd+100);
        if(from>0&&Character.isLowSurrogate(text.charAt(from)))from--;
        if(to<text.length()&&Character.isLowSurrogate(text.charAt(to)))to++;
        return (from>0?"…":"")+text.substring(from,to)+(to<text.length()?"…":"");
    }
}
