package hu.notesexport.pdf;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.UUID;

final class StudyDeck {
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("local_study_deck",Context.MODE_PRIVATE);}
    static JSONArray read(Context c)throws JSONException{return new JSONArray(prefs(c).getString("cards","[]"));}
    private static void save(Context c,JSONArray cards)throws JSONException{
        String encoded=cards.toString();if(cards.length()>500||encoded.length()>1500000)throw new JSONException("Deck limit");
        if(!prefs(c).edit().putString("cards",encoded).commit())throw new JSONException("Could not save deck");
    }
    private static boolean valid(String front,String back){return front.length()>=2&&front.length()<=300&&back.length()>=1&&back.length()<=500;}
    private static boolean duplicate(JSONArray cards,String front,String back,String exclude)throws JSONException{
        for(int i=0;i<cards.length();i++){JSONObject c=cards.getJSONObject(i);
            if(!c.optString("id").equals(exclude)&&c.optString("front").equalsIgnoreCase(front)&&c.optString("back").equalsIgnoreCase(back))return true;
        }return false;
    }
    private static JSONObject card(String front,String back,String source)throws JSONException{
        return new JSONObject().put("id",UUID.randomUUID().toString()).put("front",front).put("back",back).put("source",source).put("box",0).put("due",0L);
    }
    static int add(Context ctx,String title,JSONArray candidates,boolean[] selected)throws JSONException{
        JSONArray all=read(ctx);int count=0;
        if(candidates.length()>100||candidates.length()!=selected.length)throw new JSONException("Invalid candidates");
        for(int i=0;i<candidates.length();i++)if(selected[i]){
            JSONObject c=candidates.getJSONObject(i);String front=c.getString("front").trim(),back=c.getString("back").trim();
            if(!valid(front,back)||duplicate(all,front,back,null))continue;
            String source=title+" · p. "+c.getInt("page");
            all.put(card(front,back,source));count++;
        }
        save(ctx,all);return count;
    }
    static JSONObject nextDue(Context ctx,long now)throws JSONException{
        JSONArray all=read(ctx);JSONObject next=null;
        for(int i=0;i<all.length();i++){
            JSONObject c=all.getJSONObject(i);long due=c.optLong("due",0);
            if(due<=now&&(next==null||due<next.optLong("due",0)))next=c;
        }return next;
    }
    static void rate(Context ctx,String id,boolean known,long now)throws JSONException{
        JSONArray all=read(ctx);for(int i=0;i<all.length();i++){
            JSONObject c=all.getJSONObject(i);if(!id.equals(c.optString("id")))continue;
            int box=c.optInt("box",0);c.put("due",StudySchedule.nextDue(now,box,known));c.put("box",StudySchedule.nextBox(box,known));save(ctx,all);return;
        }throw new JSONException("Card not found");
    }
    static void edit(Context ctx,String id,String front,String back)throws JSONException{
        front=front.trim();back=back.trim();
        JSONArray all=read(ctx);if(!valid(front,back)||duplicate(all,front,back,id))throw new JSONException("Invalid card");
        if(id==null){all.put(card(front,back,""));save(ctx,all);return;}
        for(int i=0;i<all.length();i++){JSONObject c=all.getJSONObject(i);if(!id.equals(c.optString("id")))continue;
            if(!front.equals(c.optString("front"))||!back.equals(c.optString("back"))){c.put("box",0);c.put("due",0L);}
            c.put("front",front);c.put("back",back);save(ctx,all);return;
        }throw new JSONException("Card not found");
    }
    static void delete(Context ctx,String id)throws JSONException{
        JSONArray all=read(ctx),out=new JSONArray();
        for(int i=0;i<all.length();i++){JSONObject c=all.getJSONObject(i);if(!id.equals(c.optString("id")))out.put(c);}
        save(ctx,out);
    }
    private static String field(String s){return s.replace('\t',' ').replace('\r',' ').replace('\n',' ');}
    static String exportTsv(Context ctx)throws JSONException{
        JSONArray all=read(ctx);StringBuilder out=new StringBuilder();
        for(int i=0;i<all.length();i++){JSONObject c=all.getJSONObject(i);
            out.append(field(c.getString("front"))).append('\t').append(field(c.getString("back")));
            if(!c.optString("source").isEmpty())out.append(" (").append(field(c.optString("source"))).append(')');
            out.append('\n');
        }return out.toString();
    }
    static void clear(Context c){prefs(c).edit().clear().commit();}
}
