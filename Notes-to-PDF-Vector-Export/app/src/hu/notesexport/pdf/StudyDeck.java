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
    static boolean hasImage(JSONObject c){return c.has("image")&&c.has("mask");}
    private static java.io.File mediaDir(Context c){return new java.io.File(c.getFilesDir(),"study-images");}
    static java.io.File imageFile(Context ctx,JSONObject c)throws java.io.IOException{
        String name=c.optString("image");
        if(!name.matches("[a-f0-9-]{36}\\.png"))throw new java.io.IOException("Invalid card media");
        return new java.io.File(mediaDir(ctx),name);
    }
    static void addImage(Context ctx,String front,String back,String subject,String source,String mask,byte[] png)throws Exception{
        front=front.trim();back=back.trim();subject=normalizeSubject(subject);
        OcclusionBounds.parse(mask);
        if(!valid(front,back)||png.length<8||png.length>5000000)throw new java.io.IOException("Invalid image card");
        JSONArray all=read(ctx);int images=0;long total=0;
        for(int i=0;i<all.length();i++)if(hasImage(all.getJSONObject(i)))images++;
        java.io.File dir=mediaDir(ctx);if(!dir.isDirectory()&&!dir.mkdirs())throw new java.io.IOException("Media directory unavailable");
        java.io.File[] files=dir.listFiles();if(files!=null)for(java.io.File file:files)total+=file.length();
        if(images>=50||total+png.length>100000000)throw new java.io.IOException("Media limit");
        JSONObject c=card(front,back,source).put("subject",subject).put("mask",mask);
        c.put("image",c.getString("id")+".png");
        java.io.File target=imageFile(ctx,c);
        try{
            try(java.io.FileOutputStream out=new java.io.FileOutputStream(target)){out.write(png);out.getFD().sync();}
            all.put(c);save(ctx,all);
        }catch(Exception ex){target.delete();throw ex;}
    }
    static String subject(JSONObject c){return c.optString("subject","").trim();}
    static String normalizeSubject(String s)throws JSONException{String v=s.trim();if(v.length()>80)throw new JSONException("Subject too long");return v;}
    static int add(Context ctx,String title,JSONArray candidates,boolean[] selected,String subject)throws JSONException{
        subject=normalizeSubject(subject);
        JSONArray all=read(ctx);int count=0;
        if(candidates.length()>100||candidates.length()!=selected.length)throw new JSONException("Invalid candidates");
        for(int i=0;i<candidates.length();i++)if(selected[i]){
            JSONObject c=candidates.getJSONObject(i);String front=c.getString("front").trim(),back=c.getString("back").trim();
            if(!valid(front,back)||duplicate(all,front,back,null))continue;
            String source=title+" · p. "+c.getInt("page");
            all.put(card(front,back,source).put("subject",subject));count++;
        }
        save(ctx,all);return count;
    }
    static JSONObject nextDue(Context ctx,long now,String subject)throws JSONException{
        JSONArray all=read(ctx);JSONObject next=null;
        for(int i=0;i<all.length();i++){
            JSONObject c=all.getJSONObject(i);if(subject!=null&&!subject.equals(subject(c)))continue;long due=c.optLong("due",0);
            if(due<=now&&(next==null||due<next.optLong("due",0)))next=c;
        }return next;
    }
    static void rate(Context ctx,String id,int grade,long now)throws JSONException{
        boolean known=grade>1;
        JSONArray all=read(ctx);for(int i=0;i<all.length();i++){
            JSONObject c=all.getJSONObject(i);if(!id.equals(c.optString("id")))continue;
            int box=c.optInt("box",0);c.put("reviews",Math.min(1000000,c.optInt("reviews",0)+1));if(known)c.put("correct",Math.min(1000000,c.optInt("correct",0)+1));
            long last=c.optLong("lastReview",0);
            FsrsMemory mem=FsrsMemory.update(c.optDouble("stability",0),c.optDouble("difficulty",0),last<=0?0:Math.max(0,(now-last)/(double)FsrsMemory.DAY),grade);
            c.put("stability",mem.stability).put("difficulty",mem.difficulty).put("lastReview",now).put("due",now+mem.interval);
            c.put("box",mem.stability>=30?5:Math.min(4,StudySchedule.nextBox(box,known)));save(ctx,all);return;
        }throw new JSONException("Card not found");
    }
    static void edit(Context ctx,String id,String front,String back,String subject)throws JSONException{
        front=front.trim();back=back.trim();subject=normalizeSubject(subject);
        JSONArray all=read(ctx);if(!valid(front,back)||duplicate(all,front,back,id))throw new JSONException("Invalid card");
        if(id==null){all.put(card(front,back,"").put("subject",subject));save(ctx,all);return;}
        for(int i=0;i<all.length();i++){JSONObject c=all.getJSONObject(i);if(!id.equals(c.optString("id")))continue;
            if(!front.equals(c.optString("front"))||!back.equals(c.optString("back"))){c.put("box",0);c.put("due",0L);c.put("reviews",0);c.put("correct",0);c.remove("stability");c.remove("difficulty");c.remove("lastReview");}
            c.put("front",front);c.put("back",back);c.put("subject",subject);save(ctx,all);return;
        }throw new JSONException("Card not found");
    }
    static void delete(Context ctx,String id)throws JSONException{
        JSONArray all=read(ctx),out=new JSONArray();JSONObject removed=null;
        for(int i=0;i<all.length();i++){JSONObject c=all.getJSONObject(i);if(!id.equals(c.optString("id")))out.put(c);else removed=c;}
        save(ctx,out);
        if(removed!=null&&hasImage(removed))try{imageFile(ctx,removed).delete();}catch(java.io.IOException ignored){}
    }
    private static String field(String s){return s.replace('\t',' ').replace('\r',' ').replace('\n',' ');}
    static java.util.List<String> subjects(Context ctx)throws JSONException{
        java.util.TreeSet<String> names=new java.util.TreeSet<>();JSONArray all=read(ctx);
        for(int i=0;i<all.length();i++)names.add(subject(all.getJSONObject(i)));
        return new java.util.ArrayList<>(names);
    }
    static JSONArray filtered(Context ctx,String subject)throws JSONException{
        JSONArray all=read(ctx),out=new JSONArray();
        for(int i=0;i<all.length();i++){JSONObject c=all.getJSONObject(i);if(subject==null||subject.equals(subject(c)))out.put(c);}
        return out;
    }
    static StudyStats stats(Context ctx,String subject,long now)throws JSONException{
        JSONArray cards=filtered(ctx,subject);StudyStats result=new StudyStats();
        for(int i=0;i<cards.length();i++){JSONObject c=cards.getJSONObject(i);result.add(c.optLong("due",0),c.optInt("box",0),c.optInt("reviews",0),c.optInt("correct",0),now);}
        return result;
    }
    static String exportTsv(Context ctx)throws JSONException{
        JSONArray all=read(ctx);StringBuilder out=new StringBuilder();
        for(int i=0;i<all.length();i++){JSONObject c=all.getJSONObject(i);
            if(hasImage(c))continue;
            out.append(field(c.getString("front"))).append('\t').append(field(c.getString("back")));
            if(!c.optString("source").isEmpty())out.append(" (").append(field(c.optString("source"))).append(')');
            out.append('\n');
        }return out.toString();
    }
    static void clear(Context c){if(prefs(c).edit().clear().commit()){java.io.File dir=mediaDir(c);java.io.File[] files=dir.listFiles();if(files!=null)for(java.io.File file:files)if(file.isFile())file.delete();dir.delete();}}
}
