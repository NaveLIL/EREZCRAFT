package pro.erez.clientui.presence;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;

/** Only deliberately selected public labels enter Discord; no world names, addresses or player names. */
public final class PresenceActivity {
    public record State(String details,String place,int officialOnline,boolean russian){}
    public static final String ART="https://files.erezcraft.com/branding/erezcraft-emblem-v1.png";
    public static JsonObject encode(State state,boolean detailed,long started){
        JsonObject activity=new JsonObject();activity.addProperty("name","EREZCRAFT");activity.addProperty("type",0);
        activity.addProperty("details",bounded(detailed?state.details():state.russian()?"Техника, магия и Междуморье":"Technology, magic and Interstice"));
        String place=detailed?state.place():"EREZCRAFT";
        if(detailed&&state.officialOnline()>0)place+=" · EREZCRAFT · "+Math.min(9999,state.officialOnline())+(state.russian()?" онлайн":" online");
        activity.addProperty("state",bounded(place));
        JsonObject times=new JsonObject();times.addProperty("start",started);activity.add("timestamps",times);
        JsonObject assets=new JsonObject();assets.addProperty("large_image",ART);assets.addProperty("large_text","EREZCRAFT · EREZ Dev");activity.add("assets",assets);
        JsonArray buttons=new JsonArray();JsonObject play=new JsonObject();play.addProperty("label","Играть в EREZCRAFT");play.addProperty("url","https://launcher.erezcraft.com/");buttons.add(play);activity.add("buttons",buttons);
        return activity;
    }
    public static String bounded(String text){
        StringBuilder out=new StringBuilder();int bytes=0;
        for(int offset=0;offset<text.length();){int cp=text.codePointAt(offset);offset+=Character.charCount(cp);if(Character.isISOControl(cp))cp=' ';String s=new String(Character.toChars(cp));int n=s.getBytes(StandardCharsets.UTF_8).length;if(bytes+n>120)break;out.append(s);bytes+=n;}
        return out.toString();
    }
    private PresenceActivity(){}
}
