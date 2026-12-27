package com.videorouter.local;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Real loopback server, pairing cookie and masked frames. The target is simulated, no OS input. */
public final class ControlCheck {
    static final int PORT=18770;
    static final String BASE="http://127.0.0.1:"+PORT;
    static final class Sink implements TouchChannel.Target {
        volatile boolean open=true;
        volatile int releases;
        final List<String> events=Collections.synchronizedList(new ArrayList<>());
        public boolean unlocked(){return open;}
        public void release(){releases++;}
        public void input(TouchChannel c,long id,TouchChannel.Frame f,char op,int x,int y){
            check(c.permitted(id,f));events.add(""+op+":"+x+":"+y);
        }
    }
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static class Client implements AutoCloseable {
        final Socket s;final InputStream in;final OutputStream out;
        Client(String cookie,String origin,String frame,int expect)throws Exception{
            s=new Socket("127.0.0.1",PORT);s.setSoTimeout(2000);s.setTcpNoDelay(true);
            in=s.getInputStream();out=s.getOutputStream();
            out.write(("GET /touch HTTP/1.1\r\nHost: 127.0.0.1:"+PORT+"\r\nCookie: "+cookie+
                "\r\nOrigin: "+origin+"\r\nUpgrade: websocket\r\nConnection: keep-alive, Upgrade\r\n"+
                "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Protocol: vr-"+frame+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            StringBuilder b=new StringBuilder();
            while(!b.toString().endsWith("\r\n\r\n")){
                int ch=in.read();if(ch<0)throw new EOFException();b.append((char)ch);
                check(b.length()<4096);
            }
            check(b.toString().startsWith("HTTP/1.1 "+expect+" "));
            if(expect==101)check(b.toString().contains("s3pPLMBiTxaQ9kYGzzhZRbK+xOo="));
        }
        void send(String data)throws IOException{
            byte[] m=data.getBytes(StandardCharsets.US_ASCII);
            ByteArrayOutputStream b=new ByteArrayOutputStream();
            b.write(129);b.write(128+m.length);b.write(new byte[]{1,2,3,4});
            for(int i=0;i<m.length;i++)b.write(m[i]^(i%4+1));
            out.write(b.toByteArray());out.flush();
        }
        String text()throws IOException{
            check(in.read()==129);int size=in.read();check(size<126 && size>=0);
            return new String(in.readNBytes(size),StandardCharsets.US_ASCII);
        }
        public void close()throws IOException{s.close();}
    }
    static String getFrame(String cookie)throws Exception{
        HttpURLConnection url=(HttpURLConnection)URI.create(BASE+"/stream").toURL().openConnection();
        url.setRequestProperty("Cookie",cookie);url.setReadTimeout(2000);
        try(InputStream in=url.getInputStream()){check(in.readAllBytes().length==2);}
        return url.getHeaderField("X-VR-Frame").split(" ")[0];
    }
    public static void main(String[] args)throws Exception{
        Finger f=new Finger();f.input('m',2,3);check(f.next()==null);
        f.input('d',12,13);f.input('m',30,31);f.input('m',40,41);f.input('u',50,51);
        check(f.next().start);Finger.Segment last=f.next();check(last.x==50 && last.end && f.next()==null);
        f.input('d',9,9);check(f.next().start);
        f.input('m',9,9);check(f.next()==null && f.pressed());
        f.input('m',100,200);check(f.next().y==200);
        f.release();check(f.next().end && !f.pressed());
        f.input('d',0,0);f.input('u',0,0);f.input('d',22,22);f.input('u',22,22);
        check(f.next().start && f.next().end && f.next().start && f.next().end);
        Sink sink=new Sink();TouchChannel room=new TouchChannel(sink);
        LiveFeed feed=new LiveFeed();feed.reset(true);feed.jpeg=new byte[]{5,4};
        room.layout(1080,2400);
        try(LocalServer server=new LocalServer(feed,new byte[0],PORT,room)){
            new Thread(()->{try{server.run();}catch(IOException ignored){}}).start();
            HttpURLConnection pair=(HttpURLConnection)URI.create(BASE+"/pair").toURL().openConnection();
            pair.setRequestMethod("POST");pair.setRequestProperty("X-Pin",server.pin);check(pair.getResponseCode()==200);
            String cookie=pair.getHeaderField("Set-Cookie").split(";")[0];
            String id=getFrame(cookie);
            new Client("x",BASE,id,401).close();
            new Client(cookie,"http://elsewhere.invalid",id,403).close();
            new Client(cookie,BASE,UUID.randomUUID().toString(),409).close();
            TouchChannel.Request displayed;
            try(Client pc=new Client(cookie,BASE,id,101)){
                displayed=room.request();String wait="wait "+displayed.number;
                check(pc.text().equals(wait));
                pc.send("d "+id+" 1 2");check(pc.text().equals(wait)&&sink.events.isEmpty());
                new Client(cookie,BASE,id,409).close();
                check(room.approve(displayed));
                pc.send("?");check(pc.text().equals("on"));
                pc.send("d "+id+" 0 30000");pc.send("m "+id+" 50000 50000");pc.send("u "+id+" 100000 99999");
                pc.send("?");check(pc.text().equals("on"));
                check(sink.events.equals(Arrays.asList("d:0:30000","m:50000:50000","u:100000:99999")));
                room.layout(2400,1080);String next=getFrame(cookie);
                pc.send("d "+id+" 1 1");check(pc.text().equals("pause") && sink.events.size()==3);
                pc.send("d "+next+" 1000 2000");pc.send("cancel");pc.send("?");check(pc.text().equals("on"));
                check(sink.events.size()==4 && sink.releases>=3);
                room.revoke();check(pc.in.read()==-1 && !room.active());
                id=next;
            }
            try(Client pc=new Client(cookie,BASE,id,101)){
                check(pc.text().startsWith("wait "));check(!room.approve(displayed));
                check(room.approve(room.request()));
                pc.send("d "+id+" -1 10");check(pc.in.read()==-1);
            }
            try(Client pc=new Client(cookie,BASE,id,101)){
                check(pc.text().startsWith("wait "));check(room.approve(room.request()));
                sink.open=false;pc.send("d "+id+" 1 10");check(pc.in.read()==-1);
                check(sink.events.size()==4);
            }
        }
        System.out.println("PASS touch: origin, pairing, approval, single PC, drag, holds, fast taps, stale geometry, cancel, revocation, invalid points and lock");
    }
}
