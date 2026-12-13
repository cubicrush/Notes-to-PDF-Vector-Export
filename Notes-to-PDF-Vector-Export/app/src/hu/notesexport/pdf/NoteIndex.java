package hu.notesexport.pdf;
import android.content.Context;
import org.json.*;
import java.util.Locale;

final class NoteIndex {
    private static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("local_note_index",Context.MODE_PRIVATE);}
    static void add(Context c,String name,String json)throws JSONException{
        JSONArray all=new JSONArray(prefs(c).getString("notes","[]"));
        String text=NoteText.plain(json,false);
        if(text.length()>100000||all.length()>=100)throw new JSONException("Index limit");
        all.put(new JSONObject().put("name",name).put("text",text));
        if(all.toString().length()>2000000)throw new JSONException("Index limit");
        prefs(c).edit().putString("notes",all.toString()).apply();
    }
    static String search(Context c,String query)throws JSONException{
        String needle=query.trim().toLowerCase(Locale.ROOT);
        if(needle.isEmpty())return "";
        JSONArray all=new JSONArray(prefs(c).getString("notes","[]"));StringBuilder out=new StringBuilder();
        for(int i=0;i<all.length()&&out.length()<12000;i++){
            JSONObject note=all.getJSONObject(i);String text=note.getString("text");
            int p=-1;for(int at=0;at+needle.length()<=text.length();at++){if(text.regionMatches(true,at,needle,0,needle.length())){p=at;break;}}
            if(p>=0)out.append(note.getString("name")).append("\n…").append(text.substring(Math.max(0,p-50),Math.min(text.length(),p+needle.length()+100))).append("…\n\n");
        }
        return out.toString();
    }
    static void clear(Context c){prefs(c).edit().clear().apply();}
}
