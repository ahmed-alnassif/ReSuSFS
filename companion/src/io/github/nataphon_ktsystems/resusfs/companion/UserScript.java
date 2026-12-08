// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;

/** Immutable metadata; filtering/sorting never reads or rewrites script files. */
final class UserScript {
    final String name,title,author,description,tags,schedule,lastRun;
    final long modified;
    final boolean postfs,boot;
    UserScript(String[] fields){
        if(fields.length!=9&&fields.length!=10)throw new IllegalArgumentException("Invalid script record");
        name=fields[0];if(name.isEmpty()||name.contains("/")||name.contains("\n"))throw new IllegalArgumentException("Invalid script name");
        modified=Long.parseLong(fields[1]);title=decode(fields[2]);author=decode(fields[3]);description=decode(fields[4]);tags=decode(fields[5]);
        for(int i=6;i<=7;i++)if(!fields[i].equals("0")&&!fields[i].equals("1"))throw new IllegalArgumentException("Invalid boot flag");
        postfs=fields[6].equals("1");boot=fields[7].equals("1");schedule=decode(fields[8]);lastRun=fields.length==10?decode(fields[9]):"";
    }
    static String decode(String text){
        try{return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Base64.getDecoder().decode(text.replaceAll("\\s","")))).toString();}
        catch(CharacterCodingException e){throw new IllegalArgumentException("Invalid UTF-8 metadata",e);}
    }
    boolean matches(String query){return (name+" "+title+" "+author+" "+description+" "+tags).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));}
    List<String> tagList(){LinkedHashSet<String> unique=new LinkedHashSet<>();for(String tag:tags.split(",")){tag=tag.trim();if(!tag.isEmpty())unique.add(tag);}return new ArrayList<>(unique);}
    boolean hasTag(String tag){return tag.isEmpty()||tagList().contains(tag);}
    static List<UserScript> select(List<UserScript> source,String query,String tag,int sort){
        List<UserScript> result=new ArrayList<>();for(UserScript script:source)if(script.matches(query)&&script.hasTag(tag))result.add(script);
        result.sort((a,b)->{
            int compared=0;
            if(sort==1)compared=b.name.compareToIgnoreCase(a.name);
            if(sort==2)compared=Boolean.compare(b.postfs||b.boot,a.postfs||a.boot);
            if(sort==3)compared=Long.compare(b.modified,a.modified);
            if(sort==4)compared=Long.compare(a.modified,b.modified);
            if(compared!=0)return compared;
            compared=a.name.compareToIgnoreCase(b.name);return compared!=0?compared:a.name.compareTo(b.name);
        });return result;
    }
}
