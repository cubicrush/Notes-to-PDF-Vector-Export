package hu.notesexport.pdf;
import android.content.Context;
import org.json.*;
import java.util.Locale;

final class NoteIndex {
    private static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("local_note_index",Context.MODE_PRIVATE);}
    static void add(Context c,String name,String json)throws JSONException{
        JSONArray all=new JSONArray(prefs(c).getString("notes","[]"));
        String text=NoteText.plain(json,false);
        if(text.length()>100000)throw new JSONException("Index limit");
        for(int i=0;i<all.length();i++){JSONObject existing=all.getJSONObject(i);if(name.equals(existing.optString("name"))&&text.equals(existing.optString("text")))return;}
        if(all.length()>=100)throw new JSONException("Index limit");
        all.put(new JSONObject().put("name",name).put("text",text).put("pages",new JSONArray(json)));
        if(all.toString().length()>2000000)throw new JSONException("Index limit");
        prefs(c).edit().putString("notes",all.toString()).apply();
    }
    private static final class Result {
        final String label,excerpt;final double score;
        Result(String label,NoteSearch.Match m){this.label=label;excerpt=m.excerpt;score=m.score;}
    }
    static String search(Context c,String query)throws JSONException{return search(c,query,false);}
    static String search(Context c,String query,boolean question)throws JSONException{
        if(query==null||query.trim().isEmpty()||query.length()>300)return "";
        JSONArray all=new JSONArray(prefs(c).getString("notes","[]"));
        java.util.ArrayList<Result> results=new java.util.ArrayList<>();
        for(int i=0;i<all.length();i++){
            JSONObject note=all.getJSONObject(i);String title=note.getString("name");
            JSONArray pages=note.optJSONArray("pages");
            if(pages==null){
                NoteSearch.Match match=question?NoteSearch.questionRank(title,note.getString("text"),query):NoteSearch.rank(title,note.getString("text"),query);
                if(match!=null)results.add(new Result(title,match));
            }else{
                for(int j=0;j<pages.length();j++){
                    JSONObject page=pages.getJSONObject(j);
                    NoteSearch.Match match=question?NoteSearch.questionRank(title,page.getString("text"),query):NoteSearch.rank(title,page.getString("text"),query);
                    if(match!=null)results.add(new Result(title+" · "+page.getInt("page")+".",match));
                }
            }
        }
        results.sort((x,y)->Double.compare(y.score,x.score));
        StringBuilder out=new StringBuilder();
        for(int i=0;i<Math.min(question?5:50,results.size())&&out.length()<12000;i++){
            Result r=results.get(i);out.append(r.label).append("\n").append(r.excerpt).append("\n\n");
        }
        return out.toString();
    }
    // Source pages only, never URLs or external files. The semantic pipeline
    // chunks these in the local WebView and reports its explicit scope limit.
    static String semanticPages(Context c)throws JSONException{
        JSONArray all=new JSONArray(prefs(c).getString("notes","[]")),out=new JSONArray();
        for(int i=0;i<all.length();i++){
            JSONObject note=all.getJSONObject(i);String title=note.getString("name");JSONArray pages=note.optJSONArray("pages");
            if(pages==null)out.put(new JSONObject().put("title",title).put("page",0).put("text",note.getString("text")));
            else for(int j=0;j<pages.length();j++){
                JSONObject p=pages.getJSONObject(j);
                out.put(new JSONObject().put("title",title).put("page",p.getInt("page")).put("text",p.getString("text")));
            }
            if(out.length()>1000)throw new JSONException("Semantic page limit");
        }
        String json=out.toString();if(json.length()>1500000)throw new JSONException("Semantic source limit");return json;
    }
    static void clear(Context c){prefs(c).edit().clear().apply();}
}
