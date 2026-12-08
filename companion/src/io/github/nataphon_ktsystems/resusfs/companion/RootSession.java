// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Serialized root transport. Timed-out mutations are never replayed. */
final class RootSession implements Closeable {
    static final class Reply {
        final int code;
        final String output;
        Reply(int code, String output) { this.code=code; this.output=output; }
    }
    private static final Object EOF=new Object();
    private final List<String> command;
    private final boolean requireRoot;
    private Process process;
    private Writer input;
    private BlockingQueue<Object> lines;
    private int starts;

    RootSession() { this(Arrays.asList("su"), true); }
    RootSession(List<String> command, boolean requireRoot) {
        this.command=new ArrayList<>(command); this.requireRoot=requireRoot;
    }
    synchronized int starts() { return starts; }
    synchronized boolean isOpen() { return process!=null && process.isAlive(); }

    synchronized Reply run(String script, long timeoutMillis) throws IOException, InterruptedException {
        if (timeoutMillis<=0) throw new IllegalArgumentException("Positive timeout required");
        long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        if (process==null || !process.isAlive()) {
            close();
            process=new ProcessBuilder(command).redirectErrorStream(true).start(); starts++;
            input=new OutputStreamWriter(process.getOutputStream(),StandardCharsets.UTF_8);
            final BlockingQueue<Object> queue=new LinkedBlockingQueue<>(4096);
            final InputStream stream=process.getInputStream(); lines=queue;
            Thread pump=new Thread(()->{
                try (BufferedReader reader=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8))) {
                    StringBuilder line=new StringBuilder();
                    int character;
                    while ((character=reader.read())!=-1) {
                        if(character=='\n') {
                            if (!queue.offer(line.toString())) { queue.clear(); queue.offer(new IOException("Root output overflow")); return; }
                            line.setLength(0);
                        } else {
                            line.append((char)character);
                            if(line.length()>262144) {queue.clear();queue.offer(new IOException("Root output exceeded limit"));return;}
                        }
                    }
                    if(line.length()>0)queue.offer(line.toString());
                } catch(IOException e) { queue.offer(e); }
                finally { queue.offer(EOF); }
            },"resusfs-root-output");
            pump.setDaemon(true); pump.start();
            if (requireRoot) {
                Reply identity=exchange("id -u",deadline);
                if (identity.code!=0 || !identity.output.trim().equals("0")) {
                    close(); throw new IOException("Root access was not granted");
                }
            }
        }
        return exchange(script,deadline);
    }

    private Reply exchange(String script,long deadline) throws IOException,InterruptedException {
        String token="__RESUSFS_"+UUID.randomUUID().toString().replace("-","")+"__";
        try {
            // Child commands cannot consume the persistent interpreter's input or alter its cwd.
            input.write("(\n"+script+"\n) </dev/null\n");
            input.write("printf '\\n"+token+"%s\\n' \"$?\"\n"); input.flush();
            StringBuilder output=new StringBuilder();
            while (true) {
                long remaining=deadline-System.nanoTime();
                if (remaining<=0) throw new IOException("Root operation timed out; outcome may be unknown. Not retried.");
                Object item=lines.poll(remaining,TimeUnit.NANOSECONDS);
                if (item==null) throw new IOException("Root operation timed out; outcome may be unknown. Not retried.");
                if (item==EOF) throw new IOException("Root shell closed: "+output.toString().trim());
                if (item instanceof IOException) throw (IOException)item;
                String line=(String)item;
                if (line.startsWith(token) && line.substring(token.length()).matches("[0-9]{1,3}"))
                    return new Reply(Integer.parseInt(line.substring(token.length())),output.toString());
                output.append(line).append('\n');
                if (output.length()>262144) throw new IOException("Root output exceeded limit");
            }
        } catch(IOException|InterruptedException e) { close(); throw e; }
    }

    @Override public synchronized void close() {
        if (process!=null) process.destroyForcibly();
        if (input!=null) try { input.close(); } catch(IOException ignored) {}
        process=null; input=null; lines=null;
    }
}
