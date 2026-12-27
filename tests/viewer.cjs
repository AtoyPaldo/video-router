// Receiver logic smoke test in Node 20+. Simulated DOM, fetch and MSE (no real browser decoder).
const vm=require('node:vm'),fs=require('node:fs'),assert=require('node:assert/strict');
const html=fs.readFileSync(__dirname+'/../app/src/main/assets/receiver.html','utf8');
const ids={};
for(const [,id] of html.matchAll(/ id="([\w]+)"/g)){
  const classes=new Set();
  ids[id]=Object.assign(new EventTarget(),{
    hidden:false, pause(){},load(){},removeAttribute(){},focus(){},
    classList:{toggle(x,b=!classes.has(x)){if(b)classes.add(x);else classes.delete(x);return b;},
      remove(x){classes.delete(x);},add(x){classes.add(x);},contains(x){return classes.has(x);}}
  });
}
let tick,elapsed=0;
const stats={totalVideoFrames:0,droppedVideoFrames:0};
ids.player.getVideoPlaybackQuality=()=>stats;
let paired=false,streams=0,types=[],timers=[],endStream,ws;
const tokens=['11111111-1111-1111-1111-111111111111','22222222-2222-2222-2222-222222222222'];
class TestSocket{
  constructor(url,protocol){this.url=url;this.protocol=protocol;this.readyState=1;this.sent=[];ws=this;}
  send(text){this.sent.push(text);}
  close(){this.readyState=3;}
}
let offset={left:0,top:50,width:1600,height:900};
ids.player.getBoundingClientRect=()=>offset;
ids.player.setPointerCapture=id=>{ids.player.capture=id;};
ids.player.hasPointerCapture=id=>ids.player.capture===id;
ids.player.releasePointerCapture=()=>{ids.player.capture=null;};
const pointer=(name,x,y,extra={})=>ids.player.dispatchEvent(Object.assign(new Event(name,{cancelable:true}),
  {button:0,buttons:1,pointerType:'mouse',isPrimary:true,pointerId:2,clientX:x,clientY:y},extra));
const document=Object.assign(new EventTarget(),{getElementById:id=>ids[id]});
ids.stage.requestFullscreen=async()=>{document.fullscreenElement=ids.stage;document.dispatchEvent(new Event('fullscreenchange'));};
ids.player.play=async()=>ids.player.onplaying();
class MediaSource extends EventTarget{
  static isTypeSupported(){return true;}
  constructor(){super();queueMicrotask(()=>this.dispatchEvent(new Event('sourceopen')));}
  addSourceBuffer(type){
    types.push(type);
    const b=new EventTarget();
    b.appendBuffer=()=>{
      ids.player.buffered={length:1,start(){return 0;},end(){return .3;}};
      ids.player.videoWidth=streams===1?720:1280;
      ids.player.videoHeight=streams===1?1280:720;
      ids.player.currentTime=0;
      queueMicrotask(()=>b.dispatchEvent(new Event('updateend')));
    };
    return b;
  }
}
async function fetch(path,options){
  if(path==='/pair'){paired=options.headers['X-Pin']==='123456';return {ok:paired};}
  if(!paired)return {status:401};
  streams++;
  let first=true;
  return {ok:true,headers:{get:k=>k==='X-VR-Frame'?tokens[streams-1]+(streams===1?' 720 1280':' 1280 720'):'video/mp4; codecs="avc1.42C01F,mp4a.40.2"'},body:{
    getReader:()=>({read:async()=>{
      if(first){first=false;return {value:new Uint8Array([1]),done:false};}
      return new Promise(r=>{endStream=()=>r({done:true});});
    }})
  }};
}
const context={document,MediaSource,WebSocket:TestSocket,location:{host:'127.0.0.1:8080'},window:Object.assign(new EventTarget(),{MediaSource}),URL:{createObjectURL:()=>'blob:test',revokeObjectURL(){}},
  performance:{now:()=>elapsed},AbortController,AbortSignal,fetch,clearInterval(){},setInterval(fn){tick=fn;},setTimeout(fn){timers.push(fn);},clearTimeout(){}};
const flush=()=>new Promise(r=>setImmediate(r));
(async()=>{
  vm.runInNewContext(html.split('<script>')[1].split('</script>')[0],context);
  await flush();assert.equal(ids.pair.hidden,false);
  const map=context.pointOnPhone;
  assert.equal(map(offset,720,1280,720,1280,false,50,500),null);
  assert.equal(String(map(offset,720,1280,720,1280,false,800,500)),'50000,50000');
  assert.equal(String(map(offset,720,1280,720,1280,true,0,50)),'0,34180');
  assert.equal(String(map(offset,720,1280,720,1280,true,1600,950)),'100000,65820');
  assert.equal(String(map(offset,1280,720,1280,720,false,800,950)),'50000,100000');
  assert.equal(String(map(offset,1280,720,1280,720,false,-55,1800,true)),'0,100000');
  // Codec is slightly wider than Android source; skip the inner matte as well.
  assert.equal(map({left:0,top:0,width:1088,height:2400},1088,2400,1080,2400,false,2,1000),null);
  ids.code.value='123456';await ids.pair.onsubmit({preventDefault(){}});await flush();
  assert.match(ids.status.textContent,/720 × 1280/);assert.equal(ids.player.muted,true);
  stats.totalVideoFrames=120;stats.droppedVideoFrames=5;elapsed+=1000;tick();
  assert.match(ids.status.textContent,/115 fps · 5 dropped/);
  ids.sound.onclick();assert.equal(ids.player.muted,false);
  ids.touch.onclick();
  assert.equal(ws.protocol,'vr-'+tokens[0]);
  ws.onmessage({data:'wait 2314'});
  pointer('pointerdown',800,500);assert.equal(ws.sent.length,0);
  ws.onmessage({data:'on'});assert.equal(ids.touch.textContent,'Touch on');
  pointer('pointerdown',60,200);assert.equal(ws.sent.length,0);
  pointer('pointerdown',800,500);elapsed+=25;pointer('pointermove',800,725);pointer('pointerup',800,950);
  assert.deepEqual(ws.sent,['d '+tokens[0]+' 50000 50000','m '+tokens[0]+' 50000 75000','u '+tokens[0]+' 50000 100000']);
  pointer('pointerdown',800,500);pointer('pointercancel',800,500);assert.equal(ws.sent.at(-1),'cancel');
  pointer('pointerdown',800,500);context.window.dispatchEvent(new Event('blur'));assert.equal(ws.sent.at(-1),'cancel');
  ids.fit.onclick();assert(ids.stage.classList.contains('fill'));
  pointer('pointerdown',0,50);pointer('pointerup',0,50);
  assert.equal(ws.sent.at(-1),'u '+tokens[0]+' 0 34180');
  ids.player.ondblclick();assert(!document.fullscreenElement);
  await ids.full.onclick();assert.equal(document.fullscreenElement,ids.stage);
  endStream();await flush();timers.pop()();await flush();
  assert.match(ids.status.textContent,/1280 × 720/);assert.equal(document.fullscreenElement,ids.stage);
  assert.equal(ids.player.muted,false);
  pointer('pointerdown',800,500);pointer('pointerup',800,500);
  assert.equal(ws.sent.at(-1),'u '+tokens[1]+' 50000 50000');
  pointer('wheel',800,500,{deltaY:100});timers.pop()();
  assert.equal(ws.sent.at(-1),'u '+tokens[1]+' 50000 32000');
  ids.touch.onclick();assert.equal(ws.readyState,3);
  const num=ws.sent.length;pointer('pointerdown',800,500);assert.equal(ws.sent.length,num);
  console.log('PASS touch map: approval, bars, codec padding, fit, fill, rotation, drag, wheel, cancel, blur, stop');
  paired=false;ids.retry.onclick();await flush();assert.equal(ids.pair.hidden,false);
  console.log('PASS simulated receiver: pairing, sound, fit/fill, retained fullscreen, stream replacement and expired session');
})().catch(e=>{console.error(e);process.exitCode=1;});
