// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;
import java.util.*;
public final class ClientModelTest {
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    public static void main(String[] args){
        String wire="name=ReSuSFS\nloaded=1\n__TYPES__\n# comment\nksu\ninvalid type\n__RUNTIME__\narmed=1\n__POLICY__\nenabled=1\nrule=lineage|stockos\nrule=aospa|aosp_\n";
        StatusSnapshot status=new StatusSnapshot(wire);
        check(status.types.equals(Arrays.asList("ksu")),"types validated");
        check(status.rules.size()==2,"repeated rules retained");
        check(status.runtime.equals("armed=1"),"runtime distinct from saved policy");
        for(String broken:new String[]{"",wire.replace("__RUNTIME__",""),wire+"__TYPES__",wire.replace("name=ReSuSFS","name=Other")}){
            try{new StatusSnapshot(broken);throw new AssertionError("Malformed status accepted");}catch(IllegalArgumentException expected){}
        }
        String original="# my comment\nUNKNOWN=keep\nENABLE_LOG=0\nENABLE_LOG=1\n";
        Map<String,Boolean> values=ConfigurationText.toggles(original);check(!values.get("ENABLE_LOG"),"first existing toggle matches WebUI");
        values.put("ENABLE_LOG",true);
        String updated=ConfigurationText.update(original,values);
        check(updated.contains("# my comment\nUNKNOWN=keep\n"),"unknown settings preserved");
        check(updated.indexOf("ENABLE_LOG=")==updated.lastIndexOf("ENABLE_LOG="),"duplicate known toggle normalized");
        check(ConfigurationText.toggles(updated).get("ENABLE_LOG"),"toggle saved");
        check(ConfigurationText.update(updated,values).equals(updated),"updates idempotent");
        System.out.println("Client model tests passed");
    }
}
