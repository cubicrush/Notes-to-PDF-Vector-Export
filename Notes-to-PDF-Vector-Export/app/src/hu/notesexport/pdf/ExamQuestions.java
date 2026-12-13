package hu.notesexport.pdf;
import java.util.*;
final class ExamQuestions {
    static final class Pair{
        final String front,back,source;
        Pair(String f,String b,String s){front=f;back=b;source=s;}
    }
    static final class Question{
        final String front,source;final String[] options;final int correct;
        Question(Pair p,List<String> options){front=p.front;source=p.source;this.options=options.toArray(new String[0]);correct=options.indexOf(p.back);}
    }
    static List<Question> build(List<Pair> input,int limit,Random random){
        List<Pair> cards=new ArrayList<>(input);Collections.shuffle(cards,random);
        List<Question> out=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(Pair p:cards){
            String key=p.front.trim().toLowerCase(Locale.ROOT);
            if(key.isEmpty()||p.back.trim().isEmpty()||!seen.add(key))continue;
            // Do not turn multiple answers for the same question into distractors.
            Set<String> valid=new HashSet<>();
            for(Pair c:cards)if(c.front.trim().equalsIgnoreCase(p.front.trim()))valid.add(c.back.trim().toLowerCase(Locale.ROOT));
            if(valid.size()!=1)continue;
            List<String> options=new ArrayList<>();Set<String> used=new HashSet<>(valid);options.add(p.back);
            List<Pair> pool=new ArrayList<>(cards);Collections.shuffle(pool,random);
            for(Pair c:pool){
                String v=c.back.trim().toLowerCase(Locale.ROOT);
                if(!v.isEmpty()&&used.add(v)){options.add(c.back);if(options.size()==4)break;}
            }
            if(options.size()!=4)continue;Collections.shuffle(options,random);out.add(new Question(p,options));
            if(out.size()>=Math.min(50,Math.max(1,limit)))break;
        }
        return out;
    }
}
