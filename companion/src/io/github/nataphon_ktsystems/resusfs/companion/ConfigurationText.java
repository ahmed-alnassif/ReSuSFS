// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;
import java.util.*;

/** Edit only known toggles, preserving unrelated configuration and comments. */
final class ConfigurationText {
    static final String[] TOGGLES={"HIDE_SUS_MNTS_NON_SU","ENABLE_LOG","ENABLE_AVC_LOG_SPOOFING"};
    static Map<String,Boolean> toggles(String text){
        Map<String,Boolean> result=new LinkedHashMap<>();
        for(String key:TOGGLES){boolean value=false;for(String line:text.split("\n")){if(line.startsWith(key+"=")){value=line.substring(key.length()+1).trim().equals("1");break;}}result.put(key,value);}return result;
    }
    static String update(String text,Map<String,Boolean> values){
        StringBuilder result=new StringBuilder();Set<String> written=new HashSet<>();
        String[] lines=text.split("\n",-1);
        for(int index=0;index<lines.length;index++){
            String line=lines[index];if(index==lines.length-1&&line.isEmpty())continue;
            String matched=null;for(String key:TOGGLES)if(line.startsWith(key+"=")){matched=key;break;}
            if(matched==null)result.append(line).append('\n');
            else if(written.add(matched))result.append(matched).append('=').append(Boolean.TRUE.equals(values.get(matched))?'1':'0').append('\n');
        }
        for(String key:TOGGLES)if(written.add(key))result.append(key).append('=').append(Boolean.TRUE.equals(values.get(key))?'1':'0').append('\n');
        return result.toString();
    }
}
