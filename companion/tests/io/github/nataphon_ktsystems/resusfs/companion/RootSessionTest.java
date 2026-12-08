package io.github.nataphon_ktsystems.resusfs.companion;
import java.util.*;
import java.nio.file.*;
import java.io.*;

public final class RootSessionTest {
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    public static void main(String[] args)throws Exception {
        try(RootSession session=new RootSession(Arrays.asList("sh"),false)) {
            check(session.run("printf first",2000).output.trim().equals("first"),"first reply");
            check(session.run("printf second",2000).output.trim().equals("second"),"second reply");
            check(session.starts()==1,"reuse one interpreter");
            check(session.run("exit 7",2000).code==7,"nonzero exit retained");
            check(session.run("printf alive",2000).code==0,"child exit does not kill parent");
            session.run("cd /; export RESUSFS_TEST_VARIABLE=leak",2000);
            check(session.run("printf '%s' \"${RESUSFS_TEST_VARIABLE-unset}\"",2000).output.trim().equals("unset"),"environment isolated");
            check(session.run("printf '__RESUSFS_fake__0\\n'",2000).output.contains("fake"),"framing collision resistant");
        }
        Path marker=Files.createTempFile("resusfs-session-", ".txt");Files.delete(marker);
        try(RootSession session=new RootSession(Arrays.asList("sh"),false)) {
            try { session.run("printf x >> '"+marker+"'; sleep 1",60); throw new AssertionError("timeout expected"); }
            catch(IOException expected){check(expected.getMessage().contains("Not retried"),"unknown mutation outcome explicit");}
            session.run("printf connected",2000);
            check(Files.readAllBytes(marker).length==1,"timed-out mutation was not replayed");
            check(session.starts()==2,"explicit subsequent operation reconnects");
        } finally {Files.deleteIfExists(marker);}
        System.out.println("Root session transport tests passed");
    }
}
