"use strict";
const $=id=>document.getElementById(id),B=document.body,cv=$("c"),g=cv.getContext("2d");
const LOOKS={unit:"1 The unit",metro:"2 The network",term:"3 The terminal"},VIEWS={write:"Write",trade:"Watch a trade",speed:"Speed run"};
const SRC=`import java.util.*;

public class Exchange {

    // The best buyer should come out first.
    private final PriorityQueue<Order> bids = new PriorityQueue<>(
            (a, b) -> Integer.compare(a.price(), b.price()));

    private final List<Trade> trades = new ArrayList<>();

    /** A buyer joins the queue. */
    public void buy(Order order) {
        bids.offer(order);
    }

    /** Sell to the best buyer, if they will pay enough. */
    public void sell(Order order) {
        Order best = bids.peek();
        if (best == null || best.price() < order.price()) return;
        bids.poll();
        trades.add(new Trade(best, order));
    }
}
`;
const ed=CodeMirror($("editor"),{value:SRC,mode:"text/x-java",theme:"x",lineNumbers:true,indentUnit:4,matchBrackets:true,autoCloseBrackets:true,extraKeys:{"Cmd-Enter":compile,"Ctrl-Enter":compile}});
// The mockup doesn't run Java. It only recognises whether the comparator puts b before a.
const fixed=()=>{const s=ed.getValue().replace(/\s+/g,"");return /compare\(b\.price\(\),a\.price\(\)\)|b\.price\(\)-a\.price\(\)|comparingInt\(Order::price\)\.reversed|reverseOrder\(/.test(s)};
let ok=false,t=0,last=performance.now(),compiled=false;

// ---- one shared story, drawn three ways
const BUY=[["Theo",2530],["Ivo",2510],["June",2525],["Mara",2540],["Sol",2520],["Kit",2515]].map(([n,p])=>({n,p}));
const money=c=>(c/100).toFixed(2),cl=(v,a=0,b=1)=>Math.max(a,Math.min(b,v)),ez=v=>{v=cl(v);return v*v*(3-2*v)},seg=(a,b)=>ez((t-a)/(b-a)),mix=(a,b,k)=>a+(b-a)*k;
function heap(cmp){const h=[];const up=i=>{while(i){const p=i-1>>1;if(cmp(h[i],h[p])>=0)break;[h[i],h[p]]=[h[p],h[i]];i=p}};
  const down=i=>{for(;;){let m=i;for(const c of[2*i+1,2*i+2])if(c<h.length&&cmp(h[c],h[m])<0)m=c;if(m===i)return;[h[i],h[m]]=[h[m],h[i]];i=m}};
  BUY.forEach(b=>{h.push(b);up(h.length-1)});const before=[...h],top=h[0];h[0]=h.pop();down(0);return{before,after:[...h],top}}
let H;const setCode=v=>{ok=v;H=heap(v?(a,b)=>b.p-a.p:(a,b)=>a.p-b.p)};setCode(false);
const STEPS=[[0,"sell(order)","Nils wants to sell 60 shares for at least 25.10."],[2,"Order best = bids.peek();","Your method asks the queue: who's the best buyer?"],[3.6,"bids.poll();",()=>`Your queue hands over ${H.top.n}, at ${money(H.top.p)}.`],[5.8,"trades.add(new Trade(best, order));",()=>ok?"Mara had the highest price, so that's a fair trade. You earn a 60 cent fee.":"Mara was offering 25.40. Nils lost 30 cents a share, so you refund $18.00."]];
// Speed run: load climbs steadily, this version keeps up to 38.4k orders a second.
const CAP=38.4,OLD=24.1,END=12,load=x=>4+x/END*52,served=x=>Math.min(load(x),CAP),T0=(CAP-4)/52*END,backlog=x=>x<T0?0:(x-T0)**2*2.17;
const PALETTE={unit:{ink:"#1c1b19"},metro:{ink:"#22252b"},term:{ink:"#ffd9a0"}};

let W,Hh,S,ox,oy;
const font=(px,w=500,f)=>`${w} ${px}px ${f||getComputedStyle(B).getPropertyValue("--ui")}`;
let UI="",MONO="";
function rr(x,y,w,h,r,fill,stroke,lw=2){g.beginPath();g.roundRect(x,y,w,h,r);if(fill){g.fillStyle=fill;g.fill()}if(stroke){g.strokeStyle=stroke;g.lineWidth=lw;g.stroke()}}
function tx(s,x,y,px,c,al="left",w=500,f=UI){g.font=`${w} ${px}px ${f}`;g.fillStyle=c;g.textAlign=al;g.textBaseline="middle";g.fillText(s,x,y)}
function ln(pts,c,w,dash){g.beginPath();pts.forEach(([x,y],i)=>i?g.lineTo(x,y):g.moveTo(x,y));g.strokeStyle=c;g.lineWidth=w;g.lineJoin=g.lineCap="round";g.setLineDash(dash||[]);g.stroke();g.setLineDash([])}
function dot(x,y,r,f,s,lw=6){g.beginPath();g.arc(x,y,r,0,7);if(f){g.fillStyle=f;g.fill()}if(s){g.strokeStyle=s;g.lineWidth=lw;g.stroke()}}
function along(pts,k){let L=0;const d=pts.slice(1).map((p,i)=>{const l=Math.hypot(p[0]-pts[i][0],p[1]-pts[i][1]);L+=l;return l});let r=cl(k)*L;for(let i=0;i<d.length;i++){if(r<=d[i])return[mix(pts[i][0],pts[i+1][0],r/d[i]),mix(pts[i][1],pts[i+1][1],r/d[i])];r-=d[i]}return pts.at(-1)}
function node(b,slots){const i=H.before.indexOf(b),j=H.after.indexOf(b),a=slots[i];if(j<0)return a;const k=seg(4.7,5.5),z=slots[j];return[mix(a[0],z[0],k),mix(a[1],z[1],k)]}
const wrong=()=>!ok&&t>5.8,parent=i=>i-1>>1;

// ---------- 1 the unit
const O="#ff4a12",Y="#ffc21a",BL="#2f7bf6",K="#1c1b19";
function card(x,y,b,sell,s=1){const w=132*s,h=66*s;g.save();g.translate(x-w/2,y-h/2);rr(0,3,w,h,7,"#0003");rr(0,0,w,h,7,sell?O:Y);g.fillStyle="#1c1b19";for(let i=0;i<7;i++)if((b.p>>i&1)||i===0)g.fillRect(w-14,8+i*7*s,6,4*s);tx(b.n,12,21*s,17*s,K,"left",500);tx(money(b.p),12,45*s,20*s,K,"left",500,MONO);g.restore()}
function module(x,w,name,sub,off){rr(x,70,w,400,16,off?"#e2dfd7":"#f4f2ec","#c4c0b6",1.5);if(!off){tx(name,x+20,98,19,K,"left",500);tx(sub,x+w-20,98,14,"#7b776e","right",400)}for(const[a,b]of[[x+12,458],[x+w-12,458]])dot(a,b,3,"#b3afa5")}
function screen(x,w,y=122,h=224){rr(x+16,y,w-32,h,10,"#17181a")}
function chassis(){rr(34,26,1372,586,34,"#efede7");rr(34,26,1372,586,34,null,"#fff",2);
  tx("bids only",70,50,15,"#7b776e");tx("cash",1210,50,15,"#7b776e","right");tx("$"+(t>5.8&&B.dataset.view==="trade"?(ok?"1,285.20":"1,266.60"):"1,284.60"),1372,50,20,K,"right",500,MONO);
  ["cancel","market depth","reports","safe storage","network"].forEach((n,i)=>{const x=60+i*265;rr(x,494,250,92,14,"#e3e0d8","#cbc7bd",1.5);tx(n,x+20,522,16,"#8d897f");tx("chapter "+[4,5,8,10,11][i],x+20,548,14,"#a39f95");dot(x+232,512,3,"#b3afa5");dot(x+232,568,3,"#b3afa5")})}
function unitTrade(){chassis();module(60,250,"wire","orders in");module(326,250,"sell()","your method");module(592,470,"bids","PriorityQueue");module(1078,302,"trades","ArrayList");
  screen(60,250);screen(326,250);screen(592,470);screen(1078,302);rr(76,380,1288,64,10,"#26272a");for(let i=0;i<43;i++){g.fillStyle="#3b3d41";const X=90+i*30+((t*20)%30)*(t<7?1:0);if(X<1350)g.fillRect(X,410,10,3)}
  const a=seg(.2,1.4),k=seg(1.4,2.2);tx("Nils",92,160,30,O,"left",500);tx("sell 60",92,200,24,"#f4f1ea",undefined,400);tx("at 25.10+",92,234,24,"#f4f1ea",undefined,400);
  if(t>2){tx("best buyer?",358,160,20,"#f4f1ea");tx(t>4.4?money(H.top.p):"--.--",358,210,44,t>5.8?(ok?"#3ddc8c":O):Y,"left",500,MONO);if(t>4.6)tx("≥ 25.10",358,262,22,"#a5a199","left",400,MONO)}
  const SL=[[827,162],[727,232],[927,232],[667,304],[787,304],[877,304]];
  H.before.forEach((b,i)=>{if(i){const p=SL[parent(i)],s=SL[i];if(i<(t>5?5:6))ln([[p[0],p[1]+17],[p[0],mix(p[1],s[1],.5)],[s[0],mix(p[1],s[1],.5)],[s[0],s[1]-17]],"#4a4d52",2)}});
  BUY.forEach(b=>{if(b===H.top)return;const[x,y]=node(b,SL),mis=wrong()&&b.n==="Mara";rr(x-47,y-18,94,36,6,mis?"#3ddc8c":"#2a2c30",mis?null:"#5a5d63",1.5);tx(money(b.p),x,y+1,18,mis?K:"#f4f1ea","center",500,MONO);if(mis){tx("Mara should be next",620,146,17,"#3ddc8c")}});
  const p=seg(3.6,4.5),go=seg(5.0,5.8),ox2=mix(827,1180,go);
  let nx=mix(-20,185,a);nx=mix(nx,451,k);nx=mix(nx,660,seg(4.2,5));nx=mix(nx,1300,go);if(t<5.9)card(nx,412,{n:"Nils",p:2510},true,.86);
  if(t<5.9){if(p>0)card(ox2,mix(162,412,p),H.top,false,.86);else{rr(780,144,94,36,6,Y);tx(money(H.top.p),827,163,18,K,"center",500,MONO)}}
  if(t>5.8){const r=seg(5.8,6.4);g.save();g.beginPath();g.rect(1094,122,270,224);g.clip();g.translate(0,(1-r)*200);rr(1112,140,234,188,4,"#fbfaf7");tx("60 shares",1130,168,18,K);tx(H.top.n+" → Nils",1130,198,18,K);tx(money(H.top.p),1130,240,36,K,"left",500,MONO);tx(ok?"fee  +$0.60":"refund  −$18.00",1130,298,20,ok?"#0d8a52":"#d63a06","left",500);g.restore()}else tx("waiting",1112,160,18,"#6d7077")}
function chart(x,y,w,h,c,x1){const X=v=>x+v/END*w,Y=v=>y+h-v/60*h;for(const v of[20,40,60]){ln([[x,Y(v)],[x+w,Y(v)]],c.grid,1);tx(v+"k",x-10,Y(v),14,c.txt,"right",400)}
  ln([[x,Y(OLD)],[x+w,Y(OLD)]],c.old,2,[7,8]);tx("your last best, 24.1k",x+w,Y(OLD)+16,15,c.txt,"right");
  const L=[],Q=[];for(let i=0;i<=x1;i+=.1){L.push([X(i),Y(load(i))]);Q.push([X(i),Y(served(i))])}if(L.length>1){ln(L,c.load,3);if(x1>T0){g.beginPath();[...L.filter((_,i)=>i*.1>=T0),...Q.filter((_,i)=>i*.1>=T0).reverse()].forEach(([a,b],i)=>i?g.lineTo(a,b):g.moveTo(a,b));g.fillStyle=c.gap;g.fill()}ln(Q,c.mine,5);const e=L.at(-1),m=Q.at(-1);dot(m[0],m[1],7,c.mine);if(x1>T0+1){tx("arriving",e[0]-14,e[1]-8,16,c.load,"right",500);tx("handled",m[0]-8,m[1]+22,16,c.mine,"right",600)}}}
const spd=()=>Math.min(t,END),big=x=>Math.round(served(x)*1000/100)*100;
function flow(x,n,speed,fn){for(let i=0;i<n;i++)fn(((i/n+t*speed)%1+1)%1,i)}
function unitSpeed(){chassis();const x=spd(),bk=backlog(x);module(60,250,"wire","orders in");module(326,250,"bids",x>T0+.8?"overloaded":"PriorityQueue");module(592,788,"throughput","orders per second");screen(60,250);screen(326,250);
  rr(608,122,756,322,10,"#17181a");chart(680,150,660,264,{grid:"#2c2e32",txt:"#8f8c85",old:"#6d7077",load:"#f4f1ea",mine:Y,gap:"#ff4a1255"},x);
  tx(Math.round(load(x))+"k",92,190,64,"#f4f1ea","left",500);tx("arriving each second",92,250,18,"#a5a199");tx(x>T0?Math.round(40+bk*9)+" ms":"0.3 ms",358,190,50,x>T0?O:"#3ddc8c","left",500);tx("wait per order",358,250,18,"#a5a199");
  rr(76,380,484,64,10,"#26272a");const n=Math.round(mix(3,12,load(x)/56));flow(0,n,.5,k=>{const X=mix(80,x>T0?330-Math.min(150,bk*9):540,k);rr(X,396,18,32,3,O)});
  const pile=Math.min(34,Math.floor(bk*1.6));for(let i=0;i<pile;i++){const c=i%17,r=1-(i/17|0);rr(340-c*15,396-r*10+(pile>17?5:10)-10,18,32,3,O,"#26272a",1.5)}if(x>T0)flow(1,5,.5,k=>rr(mix(380,540,k),396,18,32,3,Y))}

// ---------- 2 the network
const M="#22252b",R="#e2373f",BU="#1c7fd0",GR="#c9c3b3",PA="#fffdf7";
function station(x,y,r=22,c=M){dot(x,y,r,PA,c,9)}
function pass(x,y,b,sell,s=1){g.fillStyle=sell?R:BU;g.save();g.translate(x,y);if(sell){g.beginPath();g.roundRect(-31*s,-22*s,62*s,44*s,5);g.fill()}else dot(0,0,30*s,BU);g.strokeStyle=PA;g.lineWidth=4;if(sell)g.stroke();tx(money(b.p),0,1,17*s,"#fff","center",700);g.restore()}
const LINE=[[-60,470],[170,470],[250,390],[1130,390],[1210,470],[1500,470]];
function future(){const f=(p,n,c,x,y,a)=>{ln(p,"#e2dccd",11,[2,20]);dot(...p.at(-1),13,"#f6f2e8","#d8d2c2",6);tx(n,x,y,16,"#a19b8a",a,600);tx("chapter "+c,x,y+20,14,"#b3ad9c",a)};
  f([[790,390],[870,470],[870,540]],"cancel",4,895,530,"left");f([[400,390],[320,310],[320,170],[250,100]],"market depth",5,225,92,"right");f([[1130,390],[1220,300],[1220,210]],"reports",8,1245,200,"left")}
function metroTrade(){future();ln(LINE,R,14);
  const hub=[720,390],SL=[[720,275],[590,190],[850,190],[500,95],[680,95],[780,95]];
  const E=i=>{const a=SL[parent(i)],b=SL[i],d=Math.sign(b[0]-a[0])*Math.min(Math.abs(b[0]-a[0]),Math.abs(b[1]-a[1]));return[a,[b[0]-d,a[1]],b]};
  ln([hub,SL[0]],BU,12);for(let i=1;i<(t>5?5:6);i++)ln(E(i),BU,9);
  const lab=(x,y,n,s)=>{station(x,y);tx(n,x,y+70,19,M,"center",700,MONO);tx(s,x,y+95,15,"#858070","center")};lab(400,390,"sell()","your method");lab(720,390,"bids","your PriorityQueue");lab(1060,390,"trades","your list");
  BUY.forEach(b=>{if(b===H.top)return;const[x,y]=node(b,SL),m=wrong()&&b.n==="Mara";if(m){const q=.5+.5*Math.sin(t*5);dot(x,y,46+q*5,null,"#1f9d61",6)}pass(x,y,b,false,.95);const rt=b===(t>5?H.after:H.before)[0];tx(b.n,x+(rt?24:38),y+(rt?36:1),16,M,"left",600);if(m)tx("should be next",x,y-66,17,"#1f9d61","center",700)});
  let k=mix(.0,.297,seg(.1,1.8));k=mix(k,.5+.003,seg(3.9,4.6));k=mix(k,.735,seg(5,5.8));const[nx,ny]=along(LINE,k);
  const out=seg(3.6,4.5),bx=out<1?SL[0][0]:along(LINE,Math.max(k,.503))[0]-(t>5?0:0),by=mix(275,390,out);
  if(t>5.6){const z=wrong()?R:"#1f9d61",r=seg(5.8,6.3);dot(1060,390,22+r*28,null,z,7);if(r>0){g.globalAlpha=r;tx(ok?"+$0.60":"−$18.00",1060,318,38,z,"center",700);tx(ok?"fee":"refund",1060,286,17,z,"center",600);g.globalAlpha=1}}
  if(out>0)pass(bx+(t>4.6?34:0),by,H.top,false,.95);else{pass(720,275,H.top,false,.95);tx(H.top.n,744,311,16,M,"left",600)}
  pass(nx-(t>4.2?seg(4.2,4.6)*34:0),ny,{p:2510},true);if(t<4)tx("Nils",nx,ny-38,17,M,"center",700)}
function metroSpeed(){const x=spd(),bk=backlog(x);ln([[-60,250],[1500,250]],R,14);const st=(X,n)=>{station(X,250);tx(n,X,322,19,M,"center",700,MONO)};
  const lim=x>T0?640-Math.min(230,bk*13):720;const n=Math.round(mix(5,24,load(x)/56));flow(0,n,.3,(k,i)=>{const X=mix(-40,x>T0?lim:1460,k);i%2?dot(X,250,12,BU,PA,3):rr(X-11,239,22,22,3,R,PA,3)});
  if(x>T0)flow(0,14,.3,(k,i)=>{const X=mix(730,1460,k);i%2?dot(X,250,12,BU,PA,3):rr(X-11,239,22,22,3,R,PA,3)});
  st(300,"buy() / sell()");st(720,"bids");st(1140,"trades");
  const pile=Math.min(48,Math.floor(bk*2.3)),full=cl(bk/20);for(let i=0;i<pile;i++){const c=i%12,r=i/12|0,X=688-c*27,Y=208-r*27;i%2?dot(X,Y,10,BU):rr(X-9,Y-9,18,18,2,R)}
  if(full){g.beginPath();g.arc(720,250,46,-Math.PI/2,-Math.PI/2+full*6.283);g.strokeStyle=R;g.lineWidth=11;g.lineCap="butt";g.stroke();tx("Crowded: "+Math.round(40+bk*9)+" ms wait",780,196,19,R,"left",700)}
  chart(110,370,1230,210,{grid:"#e6e0d1",txt:"#858070",old:"#b3ad9c",load:M,mine:BU,gap:"#e2373f30"},x)}

// ---------- 3 the terminal
const A="#ff9d1e",CR="#fff3df",DI="#a58a5e",G2="#54e0a0",RE="#ff5340",CY="#6fd0e8",DIN='"DIN Condensed","Avenir Next Condensed",sans-serif';
const off=document.createElement("canvas").getContext("2d",{willReadFrequently:true});const ledCache={};
function led(s){if(ledCache[s])return ledCache[s];const h=17;off.canvas.width=400;off.canvas.height=h;off.font='700 17px "Helvetica Neue",Arial,sans-serif';off.textBaseline="alphabetic";off.fillStyle="#fff";off.fillText(s,0,15);const w=Math.ceil(off.measureText(s).width)+1,d=off.getImageData(0,0,Math.min(400,w),h).data,p=[];for(let y=0;y<h;y++)for(let x=0;x<Math.min(400,w);x++)if(d[(y*Math.min(400,w)+x)*4+3]>110)p.push([x,y]);if(Object.keys(ledCache).length>300)for(const k in ledCache)delete ledCache[k];return ledCache[s]={p,w}}
function wall(parts){const P=9,X=40,Y=26,C=151,Rr=17;g.fillStyle="#1d170d";for(let y=0;y<Rr;y++)for(let x=0;x<C;x++)g.fillRect(X+x*P+2,Y+y*P+2,4,4);
  for(const[s,x0,c]of parts){const L=led(s);g.fillStyle=c;g.shadowColor=c;g.shadowBlur=7;g.beginPath();for(const[x,y]of L.p){const q=x+Math.round(x0);if(q>=0&&q<C)g.rect(X+q*P+1,Y+y*P+1,6.5,6.5)}g.fill();g.shadowBlur=0}}
function pane(x,y,w,h,n,ch){ln([[x,y],[x+w,y],[x+w,y+h],[x,y+h],[x,y]],"#2b2214",1.5);if(ch){g.save();g.beginPath();g.rect(x,y,w,h);g.clip();for(let i=-h;i<w;i+=16)ln([[x+i,y+h],[x+i+h,y]],"#17120a",1);g.restore();tx(n,x+16,y+24,16,"#8a7450");tx("chapter "+ch,x+16,y+46,14,"#6d5a3d")}else tx(n,x+16,y+22,16,DI)}
function termTrade(){const bad=wrong(),done=t>5.8;wall(done?[[ok?"SOLD 25.40":"SOLD 25.10",0,bad?RE:G2],[ok?"+0.60":"-18.00",ok?106:101,bad?RE:G2]]:t>3.6?[["BEST BID",3,A],[money(H.top.p),104,CR]]:[["NILS SELLS 60",3,A],["@25.10",98-2,CR]]);
  pane(40,200,910,398,"Buyers waiting, highest price at the top");pane(966,200,434,192,"Trades");pane(966,406,210,192,"Market depth",5);pane(1190,406,210,192,"Reports",8);
  const rows=[...BUY].sort((a,b)=>b.p-a.p),ord=[],h=[...H.before].sort((a,b)=>ok?b.p-a.p:a.p-b.p);rows.forEach((b,i)=>{const y=262+i*54,rank=h.indexOf(b),taken=b===H.top&&t>3.6,k=taken?seg(3.6,4.6):0,m=bad&&b.n==="Mara";
    if(taken){g.fillStyle=done?(ok?"#0f2d1f":"#37130d"):"#33240c";g.fillRect(42,y-25,906,50)}if(m){g.fillStyle="#0f2d1f";g.fillRect(42,y-25,906,50)}
    const c=m||taken&&done&&ok?G2:taken?(done?RE:CR):CR;tx(money(b.p),66,y+3,42,c,"left",700,DIN);tx(b.n,180,y,20,c,"left",500);
    const q=[50,80,120,100,60,40][BUY.indexOf(b)];for(let j=0;j<q/5;j++){g.fillStyle=taken?c:m?G2:"#b8731a";const gone=taken&&j>=q/5*(1-k*.75);if(!gone)g.fillRect(280+j*15,y-12,11,24)}
    if(t>1.8){g.globalAlpha=seg(1.8,2.4);tx(rank===0?"your queue gives this first":"#"+(rank+1),928,y,rank?20:17,rank?DI:c,"right",500);g.globalAlpha=1}if(m)tx("should be first",690,y,17,G2,"left",600)});
  if(done){tx(money(H.top.p),986,282,72,bad?RE:G2,"left",700,DIN);tx(H.top.n+" bought 60 from Nils",1130,264,18,CR);tx(ok?"You earned a $0.60 fee":"You refunded $18.00",1130,292,18,bad?RE:G2)}else tx(t>4.2?"matching…":"none yet",986,264,18,"#8a7450");
  ["09:31  June  25.35  40","09:30  Theo  25.35  15"].forEach((s,i)=>tx(s,986,336+i*26,15,"#a58a5e","left",400,MONO))}
function termSpeed(){const x=spd(),bk=backlog(x);wall([[big(x).toLocaleString("en-US"),3,x>OLD/52*END-.9?G2:A],[x>=T0?"MAX":"/ SEC",100,x>=T0?RE:DI]]);pane(40,200,900,398,"How long each order waits. Brighter means more orders");pane(956,200,444,398,"Orders per second");
  const C=72,Ro=17,ms=["1 s","100 ms","10 ms","1 ms","0.1 ms"];ms.forEach((s,i)=>tx(s,104,246+i*78,14,DI,"right",400));
  for(let c=0;c<C;c++){const q=c/C*END;if(q>x)break;const wait=q<T0?.3*(1+q/14):3+backlog(q)*24,mid=(3-Math.log10(wait))/4*(Ro-1),sp=q<T0?1.1:1.1+Math.min(3,(q-T0));for(let r=0;r<Ro;r++){const n=Math.abs(Math.sin(c*12.9+r*78.2)*43758.5)%1,v=Math.exp(-(((r-mid)/sp)**2))*(.65+n*.5);if(v<.05){g.fillStyle="#15110a"}else{const hot=r<Ro*.6;g.fillStyle=hot?`rgba(255,${Math.round(mix(60,190,v))},${Math.round(mix(40,110,v))},${cl(.25+v)})`:`rgba(${Math.round(mix(180,255,v))},${Math.round(mix(100,225,v))},${Math.round(mix(20,150,v))},${cl(.2+v)})`}g.fillRect(116+c*11.2,238+r*20,9.4,17.5)}}
  chart(1010,250,366,310,{grid:"#231b10",txt:"#a58a5e",old:"#7d6640",load:CR,mine:A,gap:"#ff534044"},x)}

const DRAW={unit:[unitTrade,unitSpeed],metro:[metroTrade,metroSpeed],term:[termTrade,termSpeed]};
function frame(now){requestAnimationFrame(frame);const dt=Math.min(.05,(now-last)/1000);last=now;const v=B.dataset.view;if(v==="write")return;
  t=Math.min(t+dt,v==="trade"?9:END+.01);const d=Math.min(2,devicePixelRatio||1),w=Math.round(cv.clientWidth*d),h=Math.round(cv.clientHeight*d);if(cv.width!==w||cv.height!==h){cv.width=w;cv.height=h}
  const cs=getComputedStyle(B);UI=cs.getPropertyValue("--ui");MONO=cs.getPropertyValue("--mono");g.setTransform(1,0,0,1,0,0);g.clearRect(0,0,w,h);
  const room=h-120*d,s=Math.min(w/1440,room/620);g.setTransform(s,0,0,s,(w-1440*s)/2,Math.max(0,(room-620*s)/2));DRAW[B.dataset.look][v==="trade"?0:1]();words(v)}
let said="";
function words(v){let c,s,i=0,hud;if(v==="trade"){STEPS.forEach((q,j)=>{if(t>=q[0])i=j});c=STEPS[i][1];s=STEPS[i][2];if(typeof s==="function")s=s();hud=t>5.8?(ok?"$1,285.20":"$1,266.60"):"$1,284.60";hud=[hud,"cash"]}
  else{const x=spd();c="";s=x>=END?"Your exchange held 38,400 orders a second. That beats your last version by 59%.":x>T0+.6?"Past your limit. Orders are arriving faster than your queue can sort them.":x>4.7?"You've passed your old best. The load keeps climbing.":"Orders are arriving faster and faster. How long can your code keep up?";hud=[big(x).toLocaleString("en-US"),"orders handled each second"]}
  const key=c+s+i+hud;if(key===said)return;said=key;$("line").textContent=c;$("line").hidden=!c;$("says").textContent=s;$("hud").replaceChildren(hud[0],Object.assign(document.createElement("small"),{textContent:hud[1]}));[...$("steps").children].forEach((b,j)=>b.setAttribute("aria-pressed",j===i))}
function show(){B.dataset.view==="write"?setTimeout(()=>ed.refresh()):0;said="";$("steps").hidden=B.dataset.view!=="trade";for(const[k,box]of[["look","looks"],["view","views"]])[...$(box).children].forEach(b=>b.setAttribute("aria-pressed",b.dataset.k===B.dataset[k]));history.replaceState(null,"","#"+B.dataset.look+"/"+B.dataset.view)}
function view(v){B.dataset.view=v;t=0;show()}
function tests(r){$("tests").replaceChildren(...[["buy adds an order",1],["highest price comes out first",r],["no trade when the price is too low",1]].map(([s,k])=>{const l=document.createElement("li");l.className=r===null?"":k?"ok":"no";l.append(document.createElement("i"),s);return l}))}
let mark=null;
function compile(){const b=$("compile");if(b.classList.contains("busy"))return;b.classList.add("busy");b.firstChild.textContent="Compiling";setTimeout(()=>{setCode(fixed());compiled=true;tests(ok);if(mark)ed.removeLineClass(mark,"background","bad");mark=null;if(!ok){const i=ed.getValue().split("\n").findIndex(l=>/compare|->/.test(l));if(i>=0)mark=ed.addLineClass(i,"background","bad")}setTimeout(()=>{b.classList.remove("busy");b.firstChild.textContent="Compile";view("trade")},700)},450)}
const mk=(box,o,f)=>Object.entries(o).forEach(([k,n])=>{const b=document.createElement("button");b.textContent=n;b.dataset.k=k;b.onclick=()=>f(k);$(box).append(b)});
mk("looks",LOOKS,k=>{B.dataset.look=k;t=0;show()});mk("views",VIEWS,view);
STEPS.forEach((q,i)=>{const b=document.createElement("button");b.textContent=i+1;b.setAttribute("aria-label","Go to step "+(i+1));b.onclick=()=>t=q[0];$("steps").append(b)});
$("compile").onclick=compile;$("again").onclick=()=>t=0;$("back").onclick=()=>view("write");tests(null);
const[l0,v0]=location.hash.slice(1).split("/");if(LOOKS[l0])B.dataset.look=l0;if(VIEWS[v0])B.dataset.view=v0;show();requestAnimationFrame(frame);
