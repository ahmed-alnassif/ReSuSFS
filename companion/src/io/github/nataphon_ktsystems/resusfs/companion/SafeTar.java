// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Bounded tar.gz inspection/extraction into a fresh, unprivileged directory. */
final class SafeTar {
    static final long MAX_FILE=8*1024*1024, MAX_TOTAL=32*1024*1024;
    static final int MAX_ENTRIES=2048;
    static final class Entry {
        final String path,sha256;final long size;
        Entry(String path,long size,String sha256){this.path=path;this.size=size;this.sha256=sha256;}
    }
    static final class Plan {
        final List<Entry> files=new ArrayList<>();long bytes;
    }
    static Plan extract(InputStream compressed,Path directory)throws IOException {
        if(Files.exists(directory,LinkOption.NOFOLLOW_LINKS))throw new IOException("Staging directory must be new");
        Files.createDirectory(directory);
        Plan plan=new Plan();Set<String> names=new HashSet<>(),files=new HashSet<>();
        int entries=0;String nextName=null;Map<String,String> pax=new HashMap<>();
        InputStream bounded=new FilterInputStream(compressed){
            long consumed;
            private void account(int count)throws IOException{if(count>0&&(consumed+=count)>32*1024*1024)throw new IOException("Compressed archive exceeds 32 MiB");}
            @Override public int read()throws IOException{int value=in.read();if(value!=-1)account(1);return value;}
            @Override public int read(byte[] bytes,int offset,int length)throws IOException{int count=in.read(bytes,offset,length);account(count);return count;}
        };
        try(InputStream input=new GZIPInputStream(bounded)){
            byte[] header=new byte[512];
            while(true){
                readFully(input,header,512);
                if(zero(header)){
                    readFully(input,header,512);if(!zero(header))throw new IOException("Invalid tar end marker");
                    if(nextName!=null||!pax.isEmpty())throw new IOException("Dangling archive metadata");
                    // Consume gzip footer/CRC. Permit bounded zero padding only.
                    int value,padding=0;while((value=input.read())!=-1){if(value!=0||++padding>1024*1024)throw new IOException("Unexpected data after tar end");}
                    return plan;
                }
                if(++entries>MAX_ENTRIES)throw new IOException("Too many archive entries");
                checksum(header);
                long size=octal(header,124,12);
                if(size>MAX_FILE)throw new IOException("Archive member exceeds 8 MiB");
                char type=(char)header[156];
                if(type=='L'||type=='x'){
                    if(nextName!=null||!pax.isEmpty()||size>4096)throw new IOException("Unsupported nested or oversized tar metadata");
                    byte[] metadata=new byte[(int)size];readFully(input,metadata,metadata.length);skipPadding(input,size);
                    if(type=='L'){int end=metadata.length;while(end>0&&(metadata[end-1]==0))end--;nextName=utf8(metadata,0,end);}
                    else pax=parsePax(metadata);
                    continue;
                }
                if(type!=0&&type!='0'&&type!='5')throw new IOException("Links and special archive entries are not supported");
                String prefix=field(header,345,155),name=field(header,0,100);
                if(!prefix.isEmpty())name=prefix+"/"+name;
                if(nextName!=null)name=nextName;
                if(pax.containsKey("path"))name=pax.get("path");
                nextName=null;pax.clear();
                name=path(name,type=='5');
                if(type=='5'){
                    if(size!=0)throw new IOException("Directory contains archive payload");
                    if(!name.isEmpty()){
                        checkParents(name,files);
                        if(files.contains(name))throw new IOException("Directory/file collision");
                        names.add(name);Files.createDirectories(directory.resolve(name));
                    }
                    continue;
                }
                if(name.isEmpty()||!names.add(name))throw new IOException("Duplicate or empty archive file path");
                checkParents(name,files);files.add(name);
                plan.bytes+=size;if(plan.bytes>MAX_TOTAL)throw new IOException("Archive exceeds 32 MiB expanded data");
                Path destination=directory.resolve(name);
                if(destination.getParent()!=null)Files.createDirectories(destination.getParent());
                MessageDigest digest=digest();
                try(OutputStream output=Files.newOutputStream(destination,StandardOpenOption.CREATE_NEW)){
                    byte[] buffer=new byte[8192];long remaining=size;
                    while(remaining>0){int count=input.read(buffer,0,(int)Math.min(buffer.length,remaining));if(count<0)throw new EOFException("Truncated file payload");output.write(buffer,0,count);digest.update(buffer,0,count);remaining-=count;}
                }
                skipPadding(input,size);plan.files.add(new Entry(name,size,hex(digest.digest())));
            }
        }catch(IOException|RuntimeException e){try{deleteTree(directory);}catch(IOException cleanup){e.addSuppressed(cleanup);}throw e;}
    }
    static String path(String name,boolean directory)throws IOException{
        if(name.startsWith("/")||name.indexOf('\\')>=0)throw new IOException("Absolute or Windows archive path");
        while(name.startsWith("./"))name=name.substring(2);
        if(directory)while(name.endsWith("/"))name=name.substring(0,name.length()-1);
        if(directory&&(name.isEmpty()||name.equals(".")))return "";
        if(name.length()>1024)throw new IOException("Archive path too long");
        for(int i=0;i<name.length();i++)if(Character.isISOControl(name.charAt(i)))throw new IOException("Control character in archive path");
        for(String part:name.split("/",-1))if(part.isEmpty()||part.equals(".")||part.equals(".."))throw new IOException("Unsafe archive path component");
        if(name.startsWith(".companion-"))throw new IOException("Archive includes private companion runtime/recovery data; use a fresh native export");
        return name;
    }
    private static void checkParents(String name,Set<String> files)throws IOException{
        int index=name.indexOf('/');while(index>=0){if(files.contains(name.substring(0,index)))throw new IOException("File is an ancestor of another archive member");index=name.indexOf('/',index+1);}
    }
    private static Map<String,String> parsePax(byte[] bytes)throws IOException{
        Map<String,String> result=new HashMap<>();int offset=0;
        while(offset<bytes.length){int space=offset;while(space<bytes.length&&bytes[space]!=' ')space++;
            if(space==bytes.length)throw new IOException("Invalid PAX record");int length;
            try{length=Integer.parseInt(new String(bytes,offset,space-offset,StandardCharsets.US_ASCII));}catch(NumberFormatException e){throw new IOException("Invalid PAX length",e);}
            if(length<=space-offset+2||length>bytes.length-offset||bytes[offset+length-1]!='\n')throw new IOException("Invalid PAX bounds");
            String record=utf8(bytes,space+1,offset+length-space-2);int equals=record.indexOf('=');if(equals<1)throw new IOException("Invalid PAX value");
            String key=record.substring(0,equals),value=record.substring(equals+1);
            if(!Arrays.asList("path","mtime","atime","ctime","uid","gid","uname","gname").contains(key))throw new IOException("Unsupported PAX attribute: "+key);
            if(result.put(key,value)!=null)throw new IOException("Duplicate PAX attribute");offset+=length;
        }return result;
    }
    private static void checksum(byte[] header)throws IOException{
        long expected=octal(header,148,8),sum=0;for(int i=0;i<header.length;i++)sum+=i>=148&&i<156?32:header[i]&255;
        if(sum!=expected)throw new IOException("Tar header checksum mismatch");
    }
    private static long octal(byte[] data,int offset,int length)throws IOException{
        long number=0;boolean ended=false;
        for(int i=offset;i<offset+length;i++){int value=data[i]&255;if(value==0||value==32){if(number!=0)ended=true;continue;}if(ended||value<'0'||value>'7')throw new IOException("Invalid tar numeric field");number=number*8+value-'0';if(number>MAX_TOTAL*2)throw new IOException("Oversized tar numeric field");}return number;
    }
    private static String field(byte[] data,int offset,int length)throws IOException{int end=offset;while(end<offset+length&&data[end]!=0)end++;return utf8(data,offset,end-offset);}
    private static String utf8(byte[] data,int offset,int length)throws IOException{try{return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data,offset,length)).toString();}catch(CharacterCodingException e){throw new IOException("Archive path/metadata is not UTF-8",e);}}
    private static void readFully(InputStream input,byte[] buffer,int length)throws IOException{int offset=0;while(offset<length){int count=input.read(buffer,offset,length-offset);if(count<0)throw new EOFException("Truncated tar archive");offset+=count;}}
    private static void skipPadding(InputStream input,long size)throws IOException{int count=(int)((512-size%512)%512);readFully(input,new byte[count],count);}
    private static boolean zero(byte[] bytes){for(byte value:bytes)if(value!=0)return false;return true;}
    private static MessageDigest digest(){try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
    private static String hex(byte[] bytes){StringBuilder text=new StringBuilder();for(byte value:bytes)text.append(String.format(Locale.ROOT,"%02x",value&255));return text.toString();}
    static void deleteTree(Path directory)throws IOException{
        if(!Files.exists(directory,LinkOption.NOFOLLOW_LINKS))return;
        try(java.util.stream.Stream<Path> paths=Files.walk(directory)){for(Path path:(Iterable<Path>)paths.sorted(Comparator.reverseOrder())::iterator)Files.deleteIfExists(path);}
    }
}
