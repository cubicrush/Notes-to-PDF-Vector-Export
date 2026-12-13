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
    static String search(Context c,String query)throws JSONException{
        String needle=query.trim().toLowerCase(Locale.ROOT);
        if(needle.isEmpty())return "";
        JSONArray all=new JSONArray(prefs(c).getString("notes","[]"));StringBuilder out=new StringBuilder();
        for(int i=0;i<all.length()&&out.length()<12000;i++){
            JSONObject note=all.getJSONObject(i);String text=note.getString("text");
            JSONArray pages=note.optJSONArray("pages");
            if(pages==null){
                String excerpt=NoteSearch.excerpt(text,needle);
                if(excerpt!=null)out.append(note.getString("name")).append("\n").append(excerpt).append("\n\n");
            }else{
                for(int j=0;j<pages.length()&&out.length()<12000;j++){
                    JSONObject page=pages.getJSONObject(j);String excerpt=NoteSearch.excerpt(page.getString("text"),needle);
                    if(excerpt!=null)out.append(note.getString("name")).append(" · ").append(page.getInt("page")).append(".\n").append(excerpt).append("\n\n");
                }
            }
        }
        return out.toString();
    }
    static void clear(Context c){prefs(c).edit().clear().apply();}
}
