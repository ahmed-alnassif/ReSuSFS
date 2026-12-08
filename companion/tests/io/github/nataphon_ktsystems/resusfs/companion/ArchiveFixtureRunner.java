// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;
import java.io.*;
import java.nio.file.*;
public final class ArchiveFixtureRunner {
    public static void main(String[] args)throws Exception {
        try(InputStream input=Files.newInputStream(Paths.get(args[0]))){
            SafeTar.Plan plan=SafeTar.extract(input,Paths.get(args[1]));
            System.out.println("files="+plan.files.size()+" bytes="+plan.bytes);
            for(SafeTar.Entry entry:plan.files)System.out.println(entry.sha256+" "+entry.size+" "+entry.path);
        }catch(IOException expected){System.err.println(expected.getMessage());System.exit(1);}
    }
}
