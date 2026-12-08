// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;
import java.util.*;

/** Metadata edits retain source/shebang and do not execute or normalize the body. */
final class ScriptText {
    static boolean headerLine(String source,int start,int end){int index=start;while(index<end&&Character.isWhitespace(source.charAt(index)))index++;return index==end||source.charAt(index)=='#';}
    static String tags(String source){int start=0;while(start<source.length()){int end=source.indexOf('\n',start);if(end<0)end=source.length();if(!headerLine(source,start,end))break;if(source.startsWith("#tags=",start))return source.substring(start+6,end).trim();start=end+1;}return "";}
    static String withTags(String source,String csv){
        LinkedHashSet<String> tags=new LinkedHashSet<>();
        for(String tag:csv.split(",")){tag=tag.trim();if(tag.isEmpty())continue;if(tag.length()>32)throw new IllegalArgumentException("Each tag must be at most 32 characters");for(int i=0;i<tag.length();i++)if(Character.isISOControl(tag.charAt(i)))throw new IllegalArgumentException("Tags cannot contain control characters");tags.add(tag);}
        if(tags.size()>20)throw new IllegalArgumentException("At most 20 tags");
        String header="#tags="+String.join(",",tags);
        StringBuilder output=new StringBuilder(source.length()+header.length()+2);boolean found=false;int start=0;
        while(start<source.length()){
            int newline=source.indexOf('\n',start),end=newline<0?source.length():newline;
            if(!headerLine(source,start,end)){output.append(source,start,source.length());break;}
            if(source.startsWith("#tags=",start)){
                if(!found){output.append(header);if(newline>=0){if(end>start&&source.charAt(end-1)=='\r')output.append('\r');output.append('\n');}found=true;}
            }else output.append(source,start,newline<0?end:end+1);
            start=newline<0?source.length():newline+1;
        }
        if(!found){
            int firstNewline=source.indexOf('\n');
            if(source.startsWith("#!")&&firstNewline<0)output.append('\n').append(header);
            else {int insertion=source.startsWith("#!")?firstNewline+1:0;String ending=insertion>1&&source.charAt(insertion-2)=='\r'?"\r\n":"\n";output.insert(insertion,header+ending);}
        }
        return output.toString();
    }
}
