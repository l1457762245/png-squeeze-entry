package cn.starboard.deskplus;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

// Only memory-resident, user-supplied credentials. No WebView state or cookies.
final class Direct {
    static final String[] URLS={"","https://api.openai.com/v1/chat/completions","https://ark.cn-beijing.volces.com/api/v3/chat/completions","https://api.deepseek.com/chat/completions","https://api.anthropic.com/v1/messages"};
    static final String[] NAMES={"Muse","OpenAI","火山方舟","DeepSeek","Anthropic"};
    final int site;
    final String model;
    private final String key;
    Direct(int s,String m,String k){
        site=s;model=m.trim();key=k.trim();
        if(site<1||site>=URLS.length||!model.matches("[a-zA-Z0-9_./:@-]{1,160}")||!key.matches("[!-~]{8,600}"))throw new IllegalArgumentException();
    }
    JSONObject payload(String instruction)throws JSONException{
        JSONObject req=new JSONObject().put("messages",new JSONArray().put(new JSONObject().put("role","user").put("content",instruction))).put("model",model).put("stream",false);
        if(site==4)req.put("max_tokens",2048);
        if(site==1)req.put("store",false);
        return req;
    }
    String parse(String raw)throws Exception {
        JSONObject json=new JSONObject(raw);StringBuilder answer=new StringBuilder();
        if(site==4){
            JSONArray blocks=json.getJSONArray("content");
            for(int i=0;i<blocks.length();i++){JSONObject p=blocks.getJSONObject(i);
                if("text".equals(p.optString("type")))answer.append(p.getString("text")).append("\n");}
        }else{
            Object value=json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").get("content");
            if(value instanceof String)answer.append((String)value);
        }
        String s=answer.toString().trim();
        if(s.isEmpty()||s.length()>100000)throw new IOException("内容为空或过长");return s;
    }
    static String reason(int code){
        if(code==401||code==403)return "请核对 API 密钥和权限";
        if(code==402||code==429)return "请核对余额、额度或频率限制";
        if(code==400||code==404||code==422)return "请核对模型 ID 和接口权限";
        return "服务暂不可用";
    }
    static final class Result{final String text,error;Result(String t,String e){text=t;error=e;}}
    Result send(String instruction){
        HttpsURLConnection conn=null;
        try{
            conn=(HttpsURLConnection)new URL(URLS[site]).openConnection();
            conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(12000);conn.setReadTimeout(90000);conn.setUseCaches(false);
            conn.setRequestMethod("POST");conn.setDoOutput(true);conn.setRequestProperty("Content-Type","application/json; charset=utf-8");conn.setRequestProperty("Accept","application/json");
            if(site==4){conn.setRequestProperty("x-api-key",key);conn.setRequestProperty("anthropic-version","2023-06-01");}
            else conn.setRequestProperty("Authorization","Bearer "+key);
            byte[] encoded=payload(instruction).toString().getBytes(StandardCharsets.UTF_8);conn.setFixedLengthStreamingMode(encoded.length);
            try(OutputStream os=conn.getOutputStream()){os.write(encoded);}
            int status=conn.getResponseCode();if(status!=200)return new Result("",reason(status)+" ("+status+")");
            ByteArrayOutputStream buf=new ByteArrayOutputStream();
            try(InputStream is=conn.getInputStream()){int n;byte[] block=new byte[8192];while((n=is.read(block))!=-1){if(buf.size()+n>2097152)throw new IOException();buf.write(block,0,n);}}
            return new Result(parse(buf.toString("UTF-8")),"");
        }catch(Exception e){return new Result("","未收到有效回复，请核对平台记录，避免重复计费");}
        finally{if(conn!=null)conn.disconnect();}
    }
}
