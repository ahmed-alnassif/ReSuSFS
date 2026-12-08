// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;
import java.nio.charset.StandardCharsets;
import java.util.*;
public final class UserHubModelTest {
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    static String encode(String value){return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));}
    static UserScript record(String name,long modified,String tags,boolean boot){return new UserScript(new String[]{name,""+modified,encode("Title"),encode("Author"),encode("description"),encode(tags),"0",boot?"1":"0",encode(""),encode("[date] END "+name+" exit=7")});}
    public static void main(String[] args){
        UserScript a=record("a.sh",10,"banking, tools,tools",false),b=record("b.sh",20,"bank,ไทย",true);
        List<UserScript> scripts=Arrays.asList(a,b);
        check(UserScript.select(scripts,"AUTHOR","",0).size()==2,"case insensitive metadata search");
        check(UserScript.select(scripts,"","bank",0).equals(Arrays.asList(b)),"whole-tag match, not substring");
        check(UserScript.select(scripts,"ไทย","",0).equals(Arrays.asList(b)),"Unicode tag search");
        check(UserScript.select(scripts,"","",1).get(0)==b,"descending name");
        check(UserScript.select(scripts,"","",2).get(0)==b,"enabled first");
        check(UserScript.select(scripts,"","",3).get(0)==b,"newest first");
        check(UserScript.select(scripts,"","",4).get(0)==a,"oldest first");
        check(a.tagList().size()==2,"display tags deduplicated without file mutation");
        check(b.lastRun.endsWith("exit=7"),"reported last-run retained");
        String source="#!/system/bin/sh\n#title=Original\necho '#tags=not-a-header'\nexit 7\n";
        String updated=ScriptText.withTags(source,"tools, ไทย,tools");
        check(updated.startsWith("#!/system/bin/sh\n#tags=tools,ไทย\n#title=Original"),"insert after shebang");
        check(updated.endsWith("echo '#tags=not-a-header'\nexit 7\n"),"body preserved");
        check(ScriptText.withTags(updated,"tools,ไทย").equals(updated),"idempotent metadata edit");
        check(ScriptText.withTags("#tags=a\n#tags=b\nexit 0","c").equals("#tags=c\nexit 0"),"duplicate headers normalized");
        try{ScriptText.withTags(source,"bad\ntag");throw new AssertionError("control tag accepted");}catch(IllegalArgumentException expected){}
        String heredoc="#!/system/bin/sh\n#tags=old\ncat <<'EOF'\n#tags=payload\nEOF\n";
        check(ScriptText.withTags(heredoc,"new").equals(heredoc.replace("#tags=old","#tags=new")),"tag edits never change heredoc/body text");
        String noHeader="#!/system/bin/sh\ncat <<'EOF'\n#tags=payload\nEOF\n";
        check(ScriptText.tags(noHeader).isEmpty(),"body text is not metadata");
        check(ScriptText.withTags(noHeader,"new").endsWith("cat <<'EOF'\n#tags=payload\nEOF\n"),"new header leaves body intact");
        String crlf="#!/system/bin/sh\r\n#tags=old\r\necho keep\r\n";
        check(ScriptText.withTags(crlf,"new").equals("#!/system/bin/sh\r\n#tags=new\r\necho keep\r\n"),"metadata preserves CRLF source");
        StringBuilder large=new StringBuilder("#!/system/bin/sh\n#tags=old\n");for(int i=0;i<50000;i++)large.append("# unchanged body\n");
        String edited=ScriptText.withTags(large.toString(),"new");check(edited.endsWith(large.substring(large.indexOf("# unchanged"))),"large source body unchanged");
        System.out.println("UserHub model tests passed");
    }
}
