// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public final class EditorSessionTest {
    public static void main(String[] args)throws Exception{
        EditorSession session=new EditorSession("script:test.sh","original-revision","original\r\n","draft ไทย\r\n");
        session.selectionStart=3;session.selectionEnd=7;
        long first=session.beginSave(session.text);
        try{session.beginSave("duplicate");throw new AssertionError("Duplicate save accepted");}catch(IllegalStateException expected){}
        check(session.isSaving()&&session.text.equals("draft ไทย\r\n"),"pending source preserved");
        AtomicInteger oldEvents=new AtomicInteger(),newEvents=new AtomicInteger();
        Runnable old=oldEvents::incrementAndGet,newScreen=newEvents::incrementAndGet;
        session.observe(old);session.detach(old);
        CountDownLatch finished=new CountDownLatch(1);
        new Thread(()->{session.complete(first,1,"File changed; reload before saving");finished.countDown();}).start();finished.await();
        check(oldEvents.get()==0,"destroyed screen not notified");
        session.observe(newScreen);session.detach(old); // An old teardown must not detach the new screen.
        EditorSession.Outcome failed=session.takeOutcome();
        check(failed!=null&&failed.code==1&&failed.output.contains("changed"),"completion survives the gap between screens");
        check(session.takeOutcome()==null,"outcome consumed once");
        check(session.revision.equals("original-revision")&&session.original.equals("original\r\n"),"conflict baseline unchanged");
        long second=session.beginSave("manual retry");
        session.complete(first,0,"stale completion");check(session.isSaving(),"stale completion cannot finish another attempt");
        session.complete(second,0,"new revision");check(newEvents.get()==1&&!session.isSaving(),"new screen receives one completion");
        check(session.takeOutcome().code==0,"successful result retained");
        session.complete(second,0,"duplicate completion");check(newEvents.get()==1&&session.takeOutcome()==null,"completed mutation not reported twice");
        EditorSession tags=new EditorSession("script:tags.sh","baseline","#tags=old\nprintf 'body'\n","old",true);
        check(tags.tags&&tags.initial.equals("old")&&tags.original.contains("printf 'body'"),"tag editor retains full-source conflict baseline and displayed original separately");
        long tagAttempt=tags.beginSave("new,tools");tags.complete(tagAttempt,1,"conflict");
        check(tags.text.equals("new,tools")&&tags.takeOutcome().code==1,"tag draft preserved on failed save");
        System.out.println("Editor lifecycle model tests passed");
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
