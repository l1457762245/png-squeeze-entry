package cn.starboard.deskplus;

import java.net.URI;
import java.util.Locale;

final class Sites {
    static final String[] NAMES={"Muse","ChatGPT","豆包","DeepSeek","Claude"};
    static final String[] HOME={"https://muse.ai/", "https://chatgpt.com/", "https://www.doubao.com/chat/", "https://chat.deepseek.com/", "https://claude.ai/"};
    static final String[] GLYPHS={"M", "G", "豆", "D", "C"};
    static final int[] COLORS={0xff345ab7,0xff007561,0xff0d699b,0xff444dc2,0xffa34622};
    static final int[] TINTS={0xffe9eeff,0xffdaf6ed,0xffe1f2ff,0xffececff,0xffffebe1};
    static final String[][] TRUST={
        {"muse.ai","meta.com","meta.ai","facebook.com","instagram.com"},
        {"chatgpt.com","openai.com"},
        {"doubao.com","bytedance.com","zijieapi.com","douyin.com","toutiao.com"},
        {"deepseek.com","open.weixin.qq.com","mp.weixin.qq.com"},
        {"claude.ai","anthropic.com","claude.com"}
    };

    static String host(String url) {
        try {
            URI u = new URI(url);
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getRawUserInfo()!=null ||
                (u.getPort()!=-1 && u.getPort()!=443) || u.getHost()==null) return "";
            return u.getHost().toLowerCase(Locale.US);
        } catch(Exception bad) {return "";}
    }

    static boolean allowed(int site,String url) {
        if(site<0 || site>=HOME.length) return false;
        String host=host(url);
        for(String base:TRUST[site]) if(host.equals(base)||host.endsWith("."+base))return true;
        return host.equals("appleid.apple.com") || host.equals("login.microsoftonline.com")
            || host.equals("login.live.com") || host.equals("challenges.cloudflare.com");
    }

    static String prompt(String instruction,String role) {
        return role.trim().isEmpty()?instruction.trim():"你的分工是"+role.trim()+"。\n\n"+instruction.trim();
    }
}
