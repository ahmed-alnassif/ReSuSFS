// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;

/** UTF-8 text transfer with explicit byte limits; callers perform I/O off main. */
final class TextFiles {
    static final int MAX_BYTES=8*1024*1024;
    static String read(InputStream input)throws IOException{
        try(ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            byte[] block=new byte[16384];int count;
            while((count=input.read(block))!=-1){if(bytes.size()+count>MAX_BYTES)throw new IOException("Text file exceeds 8 MiB");bytes.write(block,0,count);}
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
        }
    }
    static void write(OutputStream output,String text)throws IOException{
        if(text.length()>MAX_BYTES)throw new IOException("Text file exceeds 8 MiB");
        ByteBuffer bytes=StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(text));
        if(bytes.remaining()>MAX_BYTES)throw new IOException("UTF-8 text exceeds 8 MiB");
        byte[] block=new byte[Math.min(16384,bytes.remaining())];
        while(bytes.hasRemaining()){int count=Math.min(block.length,bytes.remaining());bytes.get(block,0,count);output.write(block,0,count);}
    }
}
