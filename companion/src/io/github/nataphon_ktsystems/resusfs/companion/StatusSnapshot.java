// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;

import java.util.*;

/** A complete status reply, parsed before replacing the last known snapshot. */
final class StatusSnapshot {
    final Map<String,String> facts=new LinkedHashMap<>(), policy=new LinkedHashMap<>();
    final List<String> types=new ArrayList<>(), rules=new ArrayList<>();
    final String runtime;
    StatusSnapshot(String reply) {
        String[] parts=reply.split("__TYPES__",-1);
        if(parts.length!=2)throw new IllegalArgumentException("Missing or duplicate type marker");
        for(String line:parts[0].split("\n")) {
            int equals=line.indexOf('=');
            if(equals>0)facts.put(line.substring(0,equals).trim(),line.substring(equals+1).trim());
        }
        if(!"ReSuSFS".equals(facts.get("name")))throw new IllegalArgumentException("Unknown module status");
        String[] typesAndRest=parts[1].split("__RUNTIME__",-1);
        if(typesAndRest.length!=2)throw new IllegalArgumentException("Missing runtime marker");
        for(String line:typesAndRest[0].split("\n")) {
            line=line.trim();if(line.matches("[A-Za-z0-9_]{1,63}"))types.add(line);
        }
        String[] runtimeAndPolicy=typesAndRest[1].split("__POLICY__",-1);
        if(runtimeAndPolicy.length!=2)throw new IllegalArgumentException("Missing policy marker");
        runtime=runtimeAndPolicy[0].trim();
        for(String line:runtimeAndPolicy[1].split("\n")) {
            int equals=line.indexOf('=');if(equals<=0)continue;
            String key=line.substring(0,equals).trim(),value=line.substring(equals+1).trim();
            if(key.equals("rule"))rules.add(value);else policy.put(key,value);
        }
    }
}
