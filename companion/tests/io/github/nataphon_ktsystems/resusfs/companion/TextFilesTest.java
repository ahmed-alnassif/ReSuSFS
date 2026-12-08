// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;
import java.io.*;
import java.nio.charset.StandardCharsets;
public final class TextFilesTest {
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    public static void main(String[] args)throws Exception{
        String value="#!/system/bin/sh\r\n# ไทย\r\necho '$()'";
        ByteArrayOutputStream output=new ByteArrayOutputStream();TextFiles.write(output,value);
        check(TextFiles.read(new ByteArrayInputStream(output.toByteArray())).equals(value),"exact UTF-8/CRLF/no-final-newline round trip");
        try{TextFiles.read(new ByteArrayInputStream(new byte[]{(byte)0xc3,0x28}));throw new AssertionError("invalid UTF-8 accepted");}catch(IOException expected){}
        try{TextFiles.read(new ByteArrayInputStream(new byte[TextFiles.MAX_BYTES+1]));throw new AssertionError("oversized input accepted");}catch(IOException expected){}
        StringBuilder large=new StringBuilder();for(int i=0;i<TextFiles.MAX_BYTES/3+1;i++)large.append('ก');
        try{TextFiles.write(new ByteArrayOutputStream(),large.toString());throw new AssertionError("UTF-8 byte limit ignored");}catch(IOException expected){}
        try{TextFiles.write(new ByteArrayOutputStream(),"\ud800");throw new AssertionError("invalid surrogate silently replaced");}catch(IOException expected){}
        check(new String(output.toByteArray(),StandardCharsets.UTF_8).equals(value),"payload never treated as shell text");
        System.out.println("Text file transfer tests passed");
    }
}
