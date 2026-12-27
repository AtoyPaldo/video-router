package com.videorouter.local;

import java.util.ArrayDeque;

/** One pointer. Coalesce motion, preserve down/up order, never let a new tap overtake a release. */
final class Finger {
    static final class Segment {
        final int x,y;
        final boolean start,end;
        Segment(int x,int y,boolean start,boolean end){
            this.x=x;this.y=y;this.start=start;this.end=end;
        }
    }
    private final ArrayDeque<Segment> queue=new ArrayDeque<>();
    private boolean pressed;
    private Segment live;
    void input(char op,int x,int y){
        if(op=='d'){
            if(pressed || queue.size()>=12)return;
            pressed=true;queue.add(new Segment(x,y,true,false));return;
        }
        if(!pressed)return;
        if(op=='m' || op=='u'){
            Segment last=queue.peekLast();
            if(last!=null && !last.start && !last.end)queue.removeLast();
            boolean up=op=='u';
            if(up)pressed=false;
            queue.add(new Segment(x,y,false,up));
        }
    }
    boolean pressed(){return pressed;}
    Segment next(){
        Segment next;
        while((next=queue.poll())!=null){
            if(!next.start && live==null)continue;
            if(!next.start && !next.end && next.x==live.x && next.y==live.y)continue;
            live=next.end?null:next;
            return next;
        }
        return null;
    }
    void release(){
        pressed=false;queue.clear();
        if(live!=null)queue.add(new Segment(live.x,live.y,false,true));
    }
    void reset(){live=null;queue.clear();pressed=false;}
}
