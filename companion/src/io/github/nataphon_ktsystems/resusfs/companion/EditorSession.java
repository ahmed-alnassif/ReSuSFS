// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;

import java.util.Objects;

/** In-memory editor state retained across configuration changes; contains no View or Activity. */
final class EditorSession {
    static final class Outcome {
        final int code;
        final String output;
        Outcome(int code,String output){this.code=code;this.output=output;}
    }
    final String key,revision,original,initial;
    final boolean tags;
    String text;
    int selectionStart,selectionEnd,scrollX,scrollY,outerScroll;
    private boolean saving;
    private long attempt;
    private Outcome outcome;
    private Runnable observer;

    EditorSession(String key,String revision,String original,String text){this(key,revision,original,text,false);}
    EditorSession(String key,String revision,String original,String text,boolean tags){
        this.tags=tags;this.initial=tags?ScriptText.tags(original):original;
        this.key=Objects.requireNonNull(key);this.revision=Objects.requireNonNull(revision);
        this.original=Objects.requireNonNull(original);this.text=Objects.requireNonNull(text);
    }
    synchronized boolean isSaving(){return saving;}
    synchronized long beginSave(String edited){
        if(saving)throw new IllegalStateException("A save is already pending");
        text=Objects.requireNonNull(edited);saving=true;outcome=null;return ++attempt;
    }
    void complete(long completedAttempt,int code,String output){
        Runnable notify;
        synchronized(this){
            if(!saving||completedAttempt!=attempt)return;
            saving=false;outcome=new Outcome(code,Objects.requireNonNull(output));notify=observer;
        }
        if(notify!=null)notify.run();
    }
    synchronized Outcome takeOutcome(){Outcome answer=outcome;outcome=null;return answer;}
    synchronized void observe(Runnable listener){observer=listener;}
    synchronized void detach(Runnable listener){if(observer==listener)observer=null;}
}
