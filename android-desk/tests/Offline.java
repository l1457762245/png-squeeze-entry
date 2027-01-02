package cn.starboard.deskplus;
import java.util.*;
import org.json.*;

// Only linked by the no-network instrumentation manifest in qa.sh. All data is generated in RAM.
final class Offline {
    static String random(){return UUID.randomUUID().toString().replace("-","")+UUID.randomUUID().toString().replace("-","");}
    static String admin="",owner="";
    static JSONObject row;
    static synchronized JSONObject call(String path,String bearer,JSONObject body)throws Exception{
        if("login".equals(path)&&"admin".equals(body.optString("account"))&&body.optString("password").matches("[a-f0-9]{28}")){
            admin=random();return Auth.body("token",admin);
        }
        if("verify".equals(path)&&owner.length()==64&&owner.equals(bearer))return Auth.body("ok",true);
        if(admin.length()!=64||!admin.equals(bearer))throw new Auth.Failure("Offline login needed",401);
        if("enter".equals(path)){owner=random();return Auth.body("token",owner);}
        if("logout".equals(path)){admin="";return Auth.body("ok",true);}
        if("create".equals(path)){
            row=Auth.body("id",random(),"code",random().substring(0,20).toUpperCase(Locale.ROOT),"password",random().substring(0,10).toUpperCase(Locale.ROOT),
                "issued",System.currentTimeMillis(),"activated",0,"expires",0,"archived",true,"status","未激活","used",0,"revoked",0,"cap",body.getInt("cap"));
            return new JSONObject(row.toString());
        }
        if("list".equals(path)){
            JSONArray items=new JSONArray();
            JSONObject counts=Auth.body("全部",row==null?0:1);
            if(row!=null){
                JSONObject record=new JSONObject(row.toString());counts.put(record.getString("status"),1);
                if(!body.optBoolean("reveal"))record.remove("password");
                if("全部".equals(body.optString("state"))||row.getString("status").equals(body.optString("state")))items.put(record);
            }
            return Auth.body("items",items,"counts",counts,"more",false);
        }
        if("revoke".equals(path)&&row!=null&&row.getString("id").equals(body.optString("id"))){
            row.put("revoked",1).put("status","已撤销");return Auth.body("ok",true);
        }
        throw new Auth.Failure("Unexpected fixture request",400);
    }
}
