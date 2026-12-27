package com.videorouter.local;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;

/**
 * One short-lived, physically approved control connection. Video keeps its own socket.
 * The HTTP server checks the session cookie, host and origin before invoking upgrade().
 * An open socket alone never grants permission to dispatch a gesture.
 */
final class TouchChannel implements Closeable {
    interface Target {
        boolean unlocked();
        void input(TouchChannel channel, long grant, Frame geometry, char kind, int x, int y);
        void release();
    }
    static final class Frame {
        final int width,height;
        final String id=UUID.randomUUID().toString();
        Frame(int w,int h){width=w;height=h;}
    }
    static final class Request {
        final String ip,number;
        final long issued=System.nanoTime();
        boolean approved;
        Request(String ip){this.ip=ip;number=String.format(Locale.US,"%04d",RANDOM.nextInt(10000));}
    }
    private static final SecureRandom RANDOM=new SecureRandom();
    private final Target target;
    private volatile Frame frame;
    private volatile long seen;
    private volatile String viewer="";
    private boolean closed;
    private long grant;
    private Request owner;
    private Socket client;
    TouchChannel(Target target){this.target=target;}

    synchronized void layout(int w,int h){
        if(closed)return;
        grant++;target.release();
        frame=new Frame(w,h);
        seen=0;
    }
    Frame geometry(){return frame;}
    static String header(Frame f){
        return f==null?"":"X-VR-Frame: "+f.id+" "+f.width+" "+f.height+"\r\n";
    }
    void streamed(Frame f,String ip){
        if(f==frame && f!=null){viewer=ip;seen=System.nanoTime();}
    }
    private boolean viewing(String ip){return seen!=0 && ip.equals(viewer) && System.nanoTime()-seen<4500000000L;}
    synchronized Request request(){return owner;}
    synchronized boolean active(){return owner!=null && owner.approved;}
    synchronized boolean approve(Request displayed){
        if(closed || displayed==null || owner!=displayed || owner.approved || !target.unlocked() ||
            !viewing(owner.ip) || System.nanoTime()-owner.issued>45000000000L)return false;
        owner.approved=true;grant++;return true;
    }
    synchronized boolean permitted(long id,Frame f){
        return !closed && grant==id && f==frame && active() && viewing(owner.ip);
    }
    synchronized void revoke(){
        Socket previous=client;
        client=null;owner=null;grant++;
        target.release();
        if(previous!=null)try{previous.close();}catch(IOException ignored){}
    }
    @Override public synchronized void close(){closed=true;revoke();frame=null;}
    private synchronized void finish(Request r){if(owner==r)revoke();}
    private synchronized Request claim(Socket socket,String id){
        String ip=socket.getInetAddress().getHostAddress();
        if(closed || owner!=null || frame==null || !frame.id.equals(id) || !viewing(ip) || !target.unlocked())return null;
        owner=new Request(ip);client=socket;return owner;
    }
    private synchronized String consume(Request request,String data){
        if(closed || request!=owner || !target.unlocked())return "stop";
        if(!owner.approved && System.nanoTime()-owner.issued>45000000000L)return "stop";
        if(!viewing(owner.ip)){
            // Keep an approved socket briefly through rotation, but never dispatch into a stale frame.
            if(seen!=0 || frame==null)return "stop";
            return "pause";
        }
        if(data.equals("?"))return owner.approved?"on":"wait "+owner.number;
        if(!owner.approved)return "wait "+owner.number;
        if(data.equals("cancel")){grant++;target.release();return null;}
        String[] a=data.split(" ",-1);
        if(a.length!=4 || a[0].length()!=1 || "dmu".indexOf(a[0].charAt(0))<0)return "stop";
        Frame f=frame;
        if(!a[1].equals(f.id))return "pause";
        int x,y;
        try{x=Integer.parseInt(a[2]);y=Integer.parseInt(a[3]);}
        catch(NumberFormatException bad){return "stop";}
        if(x<0 || x>100000 || y<0 || y>100000)return "stop";
        target.input(this,grant,f,a[0].charAt(0),x,y);
        return null;
    }
    static String acceptKey(String key)throws IOException{
        try{
            byte[] decoded=Base64.getDecoder().decode(key);
            if(decoded.length!=16)throw new IOException("Invalid key length");
            byte[] bytes=(key+"258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII);
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(bytes));
        }catch(java.security.NoSuchAlgorithmException|IllegalArgumentException bad){throw new IOException(bad);}
    }
    private static void output(OutputStream out,int opcode,byte[] bytes)throws IOException{
        out.write(128|opcode);out.write(bytes.length);out.write(bytes);out.flush();
    }
    // Only small masked, final text messages are part of this input protocol.
    private static int octet(InputStream in)throws IOException{
        int b=in.read();if(b<0)throw new EOFException();return b;
    }
    void upgrade(Socket s,InputStream in,OutputStream out,Map<String,String> h)throws IOException{
        String protocol=h.getOrDefault("sec-websocket-protocol","");
        String key=h.getOrDefault("sec-websocket-key","");
        if(!"websocket".equalsIgnoreCase(h.get("upgrade")) ||
           !Arrays.asList(h.getOrDefault("connection","").toLowerCase(Locale.ROOT).split("\\s*,\\s*")).contains("upgrade") ||
           !"13".equals(h.get("sec-websocket-version")) || !protocol.matches("vr-[a-f0-9-]{36}"))return;
        String accept=acceptKey(key);
        Request r=claim(s,protocol.substring(3));
        if(r==null){out.write("HTTP/1.1 409 Conflict\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));out.flush();return;}
        try{
            s.setSoTimeout(3500);
            out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"+
                "Sec-WebSocket-Accept: "+accept+"\r\nSec-WebSocket-Protocol: "+protocol+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            output(out,1,("wait "+r.number).getBytes(StandardCharsets.US_ASCII));
            int count=0;
            long window=System.nanoTime(),lastVideo=window;
            for(;;){
                int op=octet(in),len=octet(in);
                if((len&128)==0 || (len&127)>125 || (op!=129 && op!=136 && op!=137 && op!=138))break;
                byte[] mask=new byte[4],bytes=new byte[len&127];
                for(int i=0;i<4;i++)mask[i]=(byte)octet(in);
                for(int i=0;i<bytes.length;i++)bytes[i]=(byte)(octet(in)^mask[i%4]);
                long now=System.nanoTime();
                if(now-window>1000000000L){count=0;window=now;}
                if(++count>240)break;
                if(viewing(r.ip))lastVideo=now;
                if(now-lastVideo>5000000000L)break;
                if(op==136){output(out,8,new byte[0]);break;}
                if(op==137){output(out,10,bytes);continue;}
                if(op==138)continue;
                String answer=consume(r,new String(bytes,StandardCharsets.US_ASCII));
                if("stop".equals(answer))break;
                if(answer!=null)output(out,1,answer.getBytes(StandardCharsets.US_ASCII));
            }
        }finally{finish(r);}
    }
}
