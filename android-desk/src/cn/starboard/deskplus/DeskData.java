package cn.starboard.deskplus;

import android.content.*;
import org.json.*;
import java.util.*;

// Only the dashboard process owns this database. Never store website credentials here.
final class DeskData {
    static final class Member {
        final String id;
        final int slot, site;
        String title, role;
        long opened,noted;
        boolean pinned,signedIn;
        int used=-1;
        String reset="",extra="";
        String alias="",photo="",videos="";
        int number;
        boolean hideOldNotes,hideIdentity;
        String numberText(){return String.format(Locale.ROOT,"%02d",number>0?number:slot+1);}
        String tag(){return Sites.NAMES[site]+" "+numberText();}
        boolean generic(){return title.equals(Sites.NAMES[site])||title.matches("(?i)"+Sites.NAMES[site]+"\\s*\\d+");}
        String display(){return heading().equals(tag())?tag():heading()+" · "+tag();}
        String heading(){
            if((!hideIdentity&&!alias.isEmpty())||!badge.get("name").isEmpty())return aiName();
            if(!hideIdentity&&!title.contains("@")&&!title.equals(Sites.NAMES[site])&&!title.matches("(?i)"+Sites.NAMES[site]+"\\s*\\d+")&&title.length()<=18)return title;
            return tag();
        }
        Badge badge=new Badge();
        String aiName(){return !hideIdentity&&!alias.isEmpty()?alias:!badge.get("name").isEmpty()?badge.get("name"):Sites.NAMES[site];}
        String photoData(){return !hideIdentity&&!photo.isEmpty()?photo:badge.get("avatar");}
        String handwritten(String key){
            if(hideOldNotes)return "";
            switch(key){
                case "used":return used<0?"":String.valueOf(used);
                case "extra":return extra;
                case "video":return videos;
                case "reset":return reset;
                default:return "";
            }
        }
        final JSONObject handwrittenAt=new JSONObject();
        long noteTime(String key){return handwrittenAt.optLong(key,noted);}
        void saveNotes(int pct,String date,String tokens,String count,long now){
            String[] keys={"used","reset","extra","video"};
            String[] fresh={pct<0?"":String.valueOf(pct),date,tokens,count};
            for(int i=0;i<keys.length;i++){
                String k=keys[i];
                long changed=handwritten(k).equals(fresh[i])?noteTime(k):now;
                try{handwrittenAt.put(k,changed);}catch(JSONException ignored){}
            }
            used=pct;reset=date;extra=tokens;videos=count;hideOldNotes=false;noted=now;
        }
        boolean manual(String key){return !handwritten(key).isEmpty()&&noteTime(key)>=badge.at(key);}
        String value(String key){return manual(key)?handwritten(key):badge.get(key);}
        long when(String key){return manual(key)?noteTime(key):badge.at(key);}
        double percent(){try{return Double.parseDouble(value("used"));}catch(Exception e){return -1;}}
        String hint(){return badge.account();}
        boolean different(Badge next,String field){
            return !badge.get(field).isEmpty()&&!next.get(field).isEmpty()&&!badge.get(field).equals(next.get(field));
        }
        void restoreBadge(Badge next){
            if("out".equals(next.get("state"))||different(next,"name")||different(next,"hint")){
                hideOldNotes=true;signedIn=false;
            }
            if(different(next,"hint")||different(next,"agent")||(different(next,"user")&&next.get("hint").isEmpty())){
                hideIdentity=true;signedIn=false;hideOldNotes=true;
            }
            badge=next;
        }
        Member(String key,int n,int p,String alias,String duty,long time) {
            id=key;slot=n;site=p;title=alias;role=duty;opened=time;
        }
        Member(JSONArray a) throws JSONException{
            this(a.getString(0),a.getInt(1),a.getInt(2),a.getString(3),a.getString(4),a.getLong(5));
            pinned=a.optBoolean(6,false);signedIn=a.optBoolean(7,false);used=a.optInt(8,-1);
            reset=a.optString(9,"");extra=a.optString(10,"");noted=a.optLong(11,0);
            badge=new Badge(a.optJSONObject(12));alias=a.optString(13,"");photo=a.optString(14,"");videos=a.optString(15,"");number=a.optInt(16,0);hideOldNotes=a.optBoolean(17);hideIdentity=a.optBoolean(18);
            JSONObject ts=a.optJSONObject(19);
            if(ts!=null)for(String key:new String[]{"used","reset","extra","video"})handwrittenAt.put(key,ts.optLong(key,noted));
        }
        JSONArray pack(){return new JSONArray().put(id).put(slot).put(site).put(title).put(role).put(opened).put(pinned).put(signedIn).put(used).put(reset).put(extra).put(noted).put(badge.values).put(alias).put(photo).put(videos).put(number).put(hideOldNotes).put(hideIdentity).put(handwrittenAt);}
    }
    static final class Group {
        final String id;
        String name,draft="";
        long updated;
        boolean pinned;
        final LinkedHashMap<String,String> roles=new LinkedHashMap<>();
        Group(String name){id=UUID.randomUUID().toString();this.name=name;updated=System.currentTimeMillis();}
        Group(JSONArray a)throws JSONException{
            id=a.getString(0);name=a.getString(1);updated=a.getLong(2);pinned=a.getBoolean(3);
            JSONArray people=a.getJSONArray(4);
            for(int i=0;i<people.length();i++){JSONArray b=people.getJSONArray(i);roles.put(b.getString(0),b.getString(1));}
            draft=a.optString(5,"");
        }
        JSONArray pack(){
            JSONArray people=new JSONArray();
            for(Map.Entry<String,String> e:roles.entrySet())people.put(new JSONArray().put(e.getKey()).put(e.getValue()));
            return new JSONArray().put(id).put(name).put(updated).put(pinned).put(people).put(draft);
        }
    }
    static final class Job {
        final String owner,body;
        final long time;
        boolean done;
        String group="",summary="",reply="",assignment="";
        long replied;
        String api="",error="";
        boolean manualSent,waiting;
        Job(String id,String text,long when,boolean checked){owner=id;body=text;time=when;done=checked;}
        Job(JSONArray a)throws JSONException{this(a.getString(0),a.getString(1),a.getLong(2),a.getBoolean(3));group=a.optString(4,"");summary=a.optString(5,"");reply=a.optString(6,"");assignment=a.optString(7,"");replied=a.optLong(8,0);api=a.optString(9,"");error=a.optString(10,"");manualSent=a.optBoolean(11,false);if(a.optBoolean(12,false))error="上次请求已中断，请先核对平台记录";}
        JSONArray pack(){return new JSONArray().put(owner).put(body).put(time).put(done).put(group).put(summary).put(reply).put(assignment).put(replied).put(api).put(error).put(manualSent).put(waiting);}
    }
    final List<Member> members=new ArrayList<>();
    final List<Group> groups=new ArrayList<>();
    final List<Job> jobs=new ArrayList<>();
    final Set<String> chosen=new HashSet<>();
    final SharedPreferences sp;
    String draft;
    DeskData(Context ctx)throws JSONException {
        sp=ctx.getSharedPreferences("desk_v1",Context.MODE_PRIVATE);
        draft=sp.getString("draft","");
        if(sp.contains("roster")){
            JSONArray list=new JSONArray(sp.getString("roster","[]"));
            boolean[] slots=new boolean[Slots.COUNT];
            for(int i=0;i<list.length();i++){
                Member m=new Member(list.getJSONArray(i));
                if(m.site<0||m.site>=Sites.HOME.length||m.slot<0||m.slot>=Slots.COUNT||slots[m.slot]||
                  !m.id.matches("[a-f0-9]{32}")||get(m.id)!=null)throw new JSONException("Invalid account");
                if(m.number<1)m.number=nextNumber(m.site);members.add(m);slots[m.slot]=true;
            }
            JSONArray gs=new JSONArray(sp.getString("groups_26","[]"));
            for(int i=0;i<gs.length();i++){
                Group g=new Group(gs.getJSONArray(i));g.roles.keySet().removeIf(id->get(id)==null);
                groups.add(g);
            }
            JSONArray tasks=new JSONArray(sp.getString("tasks","[]"));
            for(int i=0;i<tasks.length();i++){
                Job j=new Job(tasks.getJSONArray(i));
                if(get(j.owner)!=null)jobs.add(j);
            }
            Set<String> selected=sp.getStringSet("selected",Collections.emptySet());
            for(Member m:members)if(selected.contains(m.id))chosen.add(m.id);
        }else{
            for(int site:new int[]{1,2,3,4,0})add(site,Sites.NAMES[site],"");
            for(Member m:members)chosen.add(m.id);
            save();
        }
    }
    Member get(String id){for(Member m:members)if(m.id.equals(id))return m;return null;}
    int free(){
        boolean[] busy=new boolean[Slots.COUNT];
        for(Member m:members)busy[m.slot]=true;
        for(int i=0;i<busy.length;i++)if(!busy[i])return i;
        return -1;
    }
    boolean taken(String name,Member except){
        for(Member m:members)if(m!=except&&m.title.equalsIgnoreCase(name))return true;return false;
    }
    String defaultName(int site){
        String name=Sites.NAMES[site];
        if(site!=0&&!taken(name,null))return name;
        for(int i=nextNumber(site);;i++){
            String unique=name+" "+(i<10?"0":"")+i;
            if(!taken(unique,null))return unique;
        }
    }
    int nextNumber(int site){
        int n=0;for(Member a:members)if(a.site==site)n=Math.max(n,a.number);
        return n+1;
    }
    Member add(int site,String title,String role){
        int slot=free();
        if(slot<0 || site<0 || site>=Sites.HOME.length || taken(title,null))return null;
        Member m=new Member(UUID.randomUUID().toString().replace("-",""),slot,site,title,role,0);
        m.number=nextNumber(site);members.add(m);return m;
    }
    void remove(Member m){
        for(Group g:groups)g.roles.remove(m.id);
        members.remove(m);chosen.remove(m.id);jobs.removeIf(j->j.owner.equals(m.id));save();
    }
    int pending(){int n=0;for(Job j:jobs)if(!j.done)n++;return n;}
    void save(){
        JSONArray accounts=new JSONArray(),tasks=new JSONArray();
        for(Member m:members)accounts.put(m.pack());
        for(Job j:jobs)tasks.put(j.pack());
        JSONArray gs=new JSONArray();for(Group g:groups)gs.put(g.pack());
        sp.edit().putString("groups_26",gs.toString()).putString("roster",accounts.toString()).putString("tasks",tasks.toString())
            .putStringSet("selected",new HashSet<>(chosen)).putString("draft",draft).apply();
    }
    void draft(String text){draft=text;sp.edit().putString("draft",draft).apply();}
    Group group(String id){for(Group g:groups)if(g.id.equals(id))return g;return null;}
    void saveGroupDraft(Group g,String text){
        g.draft=text;
        JSONArray gs=new JSONArray();for(Group item:groups)gs.put(item.pack());
        sp.edit().putString("groups_26",gs.toString()).apply();
    }
    int assign(Group g,String text,LinkedHashMap<String,String> selected){
        if(group(g.id)!=g||text.trim().isEmpty()||selected.isEmpty()||jobs.size()+selected.size()>200)return 0;
        for(String id:selected.keySet())if(get(id)==null||!g.roles.containsKey(id))return 0;
        long now=Math.max(System.currentTimeMillis(),g.updated+1);
        int i=0;
        for(Map.Entry<String,String> e:selected.entrySet()){
            Job j=new Job(e.getKey(),Sites.prompt(text,e.getValue()),now,false);j.group=g.id;
            j.summary=text.trim();j.assignment=e.getValue();jobs.add(i++,j);
        }
        g.updated=now;g.draft="";save();return i;
    }
    void deleteGroup(Group g){groups.remove(g);for(Job j:jobs)if(j.group.equals(g.id))j.group="";save();}
    void distribute(){
        long now=System.currentTimeMillis(); int index=0;
        for(Member m:members)if(chosen.contains(m.id))jobs.add(index++,new Job(m.id,Sites.prompt(draft,m.role),now,false));
        draft="";save();
    }
}
