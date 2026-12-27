package com.videorouter.local;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

/** Session-only cookie. The URL never carries viewer credentials. No external content or CORS. */
final class LocalServer implements Closeable {
    private final LiveFeed feed;
    private final TouchChannel touch;
    private final byte[] page;
    private final String session=UUID.randomUUID().toString();
    final String pin=String.format(Locale.US,"%06d",new SecureRandom().nextInt(1000000));
    private final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
    private final ExecutorService workers=new ThreadPoolExecutor(0,6,15,TimeUnit.SECONDS,new SynchronousQueue<>());
    private final ServerSocket listener;
    // SO_TIMEOUT only covers reads. Close a connection left blocked in write after a Wi-Fi loss.
    private final ScheduledExecutorService timeout=Executors.newSingleThreadScheduledExecutor();
    private final ConcurrentMap<Socket,Long> writes=new ConcurrentHashMap<>();
    private int failures;
    private long blockedUntil;
    private volatile long lastSeen;
    private volatile String viewer="";
    private volatile boolean stopped;
    LocalServer(LiveFeed feed,byte[] page,int port) throws IOException {
        this(feed,page,port,null);
    }
    LocalServer(LiveFeed feed,byte[] page,int port,TouchChannel touch) throws IOException {
        this.feed=feed;this.page=page;this.touch=touch;
        listener=new ServerSocket();
        try {
            listener.setReuseAddress(true);
            listener.bind(new InetSocketAddress("0.0.0.0",port));
        }catch(IOException e){listener.close();throw e;}
    }
    String viewer(){return System.nanoTime()-lastSeen<3500000000L?viewer:"";}
    void run() throws IOException {
        timeout.scheduleAtFixedRate(()->{
            long now=System.nanoTime();
            for(Map.Entry<Socket,Long> e:writes.entrySet()){
                if(now-e.getValue()>7000000000L){
                    try{e.getKey().close();}catch(IOException ignored){}
                    writes.remove(e.getKey());
                }
            }
        },2,2,TimeUnit.SECONDS);
        while(!stopped){
            Socket s=listener.accept();
            InetAddress peer=s.getInetAddress();
            if(stopped || !(peer.isSiteLocalAddress() || peer.isLoopbackAddress())){
                s.close();continue;
            }
            sockets.add(s);
            try{workers.execute(()->handle(s));}
            catch(RejectedExecutionException e){sockets.remove(s);s.close();}
        }
    }
    private static String line(InputStream in)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        for(int i=0;i<4096;i++){
            int c=in.read();
            if(c<0)throw new EOFException();
            if(c=='\n')return bytes.toString("US-ASCII").trim();
            bytes.write(c);
        }
        throw new IOException("Long header");
    }
    private static void write(OutputStream out,String s)throws IOException{out.write(s.getBytes(StandardCharsets.US_ASCII));}
    private static void headers(OutputStream out,String status,String type,int length,String extra)throws IOException{
        write(out,"HTTP/1.1 "+status+"\r\nContent-Type: "+type+"\r\nCache-Control: no-store\r\n"+
                "Connection: close\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\n"+
                "Referrer-Policy: no-referrer\r\nCross-Origin-Resource-Policy: same-origin\r\n"+
                "Content-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; "+
                "img-src blob: data:; font-src data:; media-src blob:; connect-src 'self' ws:; frame-ancestors 'none'; base-uri 'none'; form-action 'none'\r\n"+
                (length<0?"Transfer-Encoding: chunked\r\n":"Content-Length: "+length+"\r\n")+extra+"\r\n");
    }
    private static void reply(OutputStream out,String status)throws IOException{
        headers(out,status,"text/plain",0,"");out.flush();
    }
    private static void chunk(OutputStream out,byte[] data)throws IOException{
        write(out,Integer.toHexString(data.length)+"\r\n");out.write(data);write(out,"\r\n");out.flush();
    }
    private synchronized String pair(String code){
        if(System.nanoTime()<blockedUntil)return "429 Too Many Requests";
        if(!pin.equals(code)){
            if(++failures>=5){failures=0;blockedUntil=System.nanoTime()+30000000000L;}
            return "403 Forbidden";
        }
        failures=0;return "200 OK";
    }
    private void seen(Socket s,TouchChannel.Frame geometry){
        writes.put(s,System.nanoTime());viewer=s.getInetAddress().getHostAddress();lastSeen=System.nanoTime();
        if(touch!=null)touch.streamed(geometry,viewer);
    }
    private void handle(Socket s){
        try(Socket socket=s) {
            socket.setSoTimeout(4000);socket.setTcpNoDelay(true);socket.setSendBufferSize(192*1024);
            InputStream in=new BufferedInputStream(s.getInputStream());
            OutputStream out=new BufferedOutputStream(s.getOutputStream(),16384);
            String[] r=line(in).split(" ");
            if(r.length!=3)return;
            Map<String,String> h=new HashMap<>();
            for(int i=0;i<=48;i++){
                if(i==48)return;
                String l=line(in); if(l.isEmpty())break;
                int sep=l.indexOf(':'); if(sep<1)return;
                h.put(l.substring(0,sep).toLowerCase(Locale.ROOT),l.substring(sep+1).trim());
            }
            String host=s.getLocalAddress().getHostAddress()+":"+s.getLocalPort();
            if(!host.equals(h.get("host")) || (h.containsKey("origin") && !("http://"+host).equals(h.get("origin")))){
                reply(out,"403 Forbidden");return;
            }
            if("GET".equals(r[0]) && "/".equals(r[1])){
                headers(out,"200 OK","text/html; charset=utf-8",page.length,"");
                out.write(page);out.flush();return;
            }
            if("POST".equals(r[0]) && "/pair".equals(r[1]) && h.containsKey("x-pin")){
                String status=pair(h.get("x-pin"));
                headers(out,status,"text/plain",0,status.startsWith("200")?
                    "Set-Cookie: vr="+session+"; HttpOnly; Path=/; SameSite=Strict\r\n":"");
                out.flush();return;
            }
            if(!"GET".equals(r[0]) || !("/stream".equals(r[1]) || "/photo".equals(r[1]) || "/touch".equals(r[1]))){
                reply(out,"404 Not Found");return;
            }
            if(!Arrays.asList(h.getOrDefault("cookie","").split(";\\s*")).contains("vr="+session)){
                reply(out,"401 Unauthorized");return;
            }
            if("/touch".equals(r[1])){
                if(touch==null || !("http://"+host).equals(h.get("origin"))){
                    reply(out,"403 Forbidden");return;
                }
                touch.upgrade(s,in,out,h);return;
            }
            TouchChannel.Frame geometry=touch==null?null:touch.geometry();
            String frameHeader=TouchChannel.header(geometry);
            writes.put(s,System.nanoTime());
            if(feed.legacy){
                byte[] img=feed.jpeg;
                if(img==null){reply(out,"503 Starting");return;}
                headers(out,"200 OK","image/jpeg",img.length,frameHeader);out.write(img);out.flush();seen(s,geometry);return;
            }
            if("/photo".equals(r[1])){reply(out,"409 Restart");return;}
            LiveFeed.Session live=feed.subscribe();
            if(live==null){reply(out,"503 Busy");return;}
            try{
                headers(out,"200 OK",live.config.mime,-1,frameHeader);
                chunk(out,live.config.init);
                while(!stopped && !live.ended){
                    byte[] data=live.take();
                    if(data==null || data.length==0)break;
                    chunk(out,data);seen(s,geometry);
                }
                chunk(out,new byte[0]);
            }finally{feed.release(live);}
        }catch(IOException ignored){}catch(InterruptedException e){Thread.currentThread().interrupt();}
        finally{writes.remove(s);sockets.remove(s);}
    }
    @Override public void close(){
        stopped=true;
        if(touch!=null)touch.close();
        try{listener.close();}catch(IOException ignored){}
        for(Socket s:sockets)try{s.close();}catch(IOException ignored){}
        timeout.shutdownNow();workers.shutdownNow();
    }
}
