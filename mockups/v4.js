"use strict";
const $=id=>document.getElementById(id),B=document.body,el=(t,p={},...k)=>{const e=Object.assign(document.createElement(t),p);e.append(...k);return e};
const NAME={backwards:"Backwards queue",fixed:"Fixed queue"},usd=c=>(c/100).toFixed(2);
let id="backwards",view="watch",n=0,part=0,play=true,speed=1,E;
const ed=CodeMirror($("editor"),{mode:"text/x-java",theme:"x",lineNumbers:true,readOnly:true});
const wall=$("wall"),w2=wall.getContext("2d"),off=document.createElement("canvas").getContext("2d",{willReadFrequently:true});
function glyphs(s){off.canvas.width=420;off.canvas.height=17;off.font='700 17px "Helvetica Neue",Arial,sans-serif';off.fillStyle="#fff";off.fillText(s,0,15);const w=Math.min(420,Math.ceil(off.measureText(s).width)+1),d=off.getImageData(0,0,w,17).data,p=[];for(let y=0;y<17;y++)for(let x=0;x<w;x++)if(d[(y*w+x)*4+3]>110)p.push([x,y]);return{p,w}}
function led(a,b,ca,cb){const P=8,W=Math.max(170,Math.round(wall.clientWidth/wall.clientHeight*19));wall.setAttribute("aria-label",a+" "+b);wall.width=W*P;wall.height=19*P;w2.fillStyle="#1d170d";for(let y=0;y<19;y++)for(let x=0;x<W;x++)w2.fillRect(x*P+2,y*P+2,3.5,3.5);
  for(const[s,c,right]of[[a,ca,0],[b,cb,1]]){const g=glyphs(s),x0=right?W-g.w:1;w2.fillStyle=w2.shadowColor=c;w2.shadowBlur=6;w2.beginPath();for(const[x,y]of g.p)w2.rect((x+x0)*P+1,(y+1)*P+1,6,6);w2.fill();w2.shadowBlur=0}}
// Two beats per order: it arrives, then your code has dealt with it.
function entry(e,i,done){const li=el("li",{onclick:()=>{n=i;part=1;play=false;draw()}},el("i",{},String(i+1)),el("b",{},e.name),e.sell?` wants to sell for at least ${usd(e.price)}`:` wants to buy for up to ${usd(e.price)}`);if(!done)return li;
  if(e.error)li.append(el("span",{className:"err"},e.error));
  else if(!e.sell)li.append(el("span",{className:"did"},`Joined the queue. ${e.waiting.length} waiting`));
  else if(e.buyer)li.append(el("span",{className:"deal"},`Sold to ${e.buyer} for ${usd(e.paid)}`));else li.append(el("span",{className:"none"},"No trade"));
  if(e.sell&&e.best&&e.bestPrice!==e.paid&&(e.buyer||e.bestPrice>=e.price))li.append(el("span",{className:"fact"},`Highest offer waiting was ${usd(e.bestPrice)}, from ${e.best}`));return li}
function draw(){const e=E[n],done=part===1;
  $("log").replaceChildren(...E.slice(0,n+1).map((x,i)=>entry(x,i,i<n||done)));$("log").lastChild.className="now";$("log").scrollTop=1e6;
  const c=[];E.slice(0,done?n+1:n).forEach((x,i)=>x.prints.forEach(p=>c.push(el("li",{className:i===n?"now":""},el("i",{},String(i+1)),el("span",{},p)))));$("con").replaceChildren(...c);$("con").scrollTop=1e6;
  book(done?e.waiting:n?E[n-1].waiting:[],done&&!e.sell?e:null);
  led(done&&e.buyer?`SOLD ${usd(e.paid)}`:done&&e.sell?"NO TRADE":`${e.name.toUpperCase()} ${e.sell?"SELLS":"BUYS"}`,done&&e.buyer?e.buyer.toUpperCase():usd(e.price),done&&e.sell&&!e.buyer?"#ff5340":done&&e.buyer?"#fff3df":e.sell?"#ff9d1e":"#54e0a0","#a58a5e");
  $("count").textContent=`Order ${n+1} of ${E.length}`;$("play").textContent=play?"Pause":n===E.length-1&&done?"Replay":"Play"}
const rows=new Map();
function book(q,fresh){const seen=new Set();q.forEach(([name,price],i)=>{const k=name+price;seen.add(k);let r=rows.get(k);if(!r){r=el("div",{className:"b"},el("i"),el("b",{},usd(price)),el("span",{},name));r.style.top=i*38+"px";$("book").append(r);rows.set(k,r)}r.firstChild.textContent=i+1;r.style.top=i*38+"px";r.className="b"+(fresh&&fresh.name===name&&fresh.price===price?" in":"")});
  for(const[k,r]of rows)if(!seen.has(k)){r.className="b out";rows.delete(k);setTimeout(()=>r.remove(),420)}}
const g=$("g"),c=g.getContext("2d");
// The graph only ever holds what has already happened, and the newest stretch draws in.
let grow=1,lastShown="";
function graph(dt){const d=Math.min(2,devicePixelRatio||1),W=g.width=Math.max(1,g.clientWidth*d|0),H=g.height=Math.max(1,g.clientHeight*d|0),shown=E.slice(0,part?n+1:n).map((e,i)=>({...e,i})).filter(e=>e.buyer),key=id+shown.length;if(key!==lastShown){lastShown=key;grow=0}grow=Math.min(1,grow+dt*2.5);
  const L=54*d,all=E.filter(e=>e.sell).flatMap(e=>[e.paid,e.bestPrice]).filter(Boolean),lo=Math.floor(Math.min(...all)/10)*10-5,hi=Math.ceil(Math.max(...all)/10)*10+5,X=i=>L+(i+.5)/E.length*(W-L-8*d),Y=v=>H-6*d-(v-lo)/(hi-lo)*(H-12*d);
  c.font=`${13*d}px Menlo,monospace`;c.textAlign="right";c.textBaseline="middle";const st=hi-lo>70?20:10;for(let v=Math.ceil(lo/st)*st;v<=hi;v+=st){c.fillStyle="#2b2214";c.fillRect(L,Y(v),W-L,d);c.fillStyle="#a58a5e";c.fillText(usd(v),L-8*d,Y(v))}
  for(const[k,col,w]of[["bestPrice","#6fd0e8",2],["paid","#ff9d1e",3]]){c.strokeStyle=c.fillStyle=col;c.lineWidth=w*d;c.lineJoin="round";c.beginPath();let x,y;shown.forEach((e,j)=>{let a=X(e.i),b=Y(e[k]);if(j&&j===shown.length-1){const p=shown[j-1];a=X(p.i)+(a-X(p.i))*grow;b=Y(p[k])+(b-Y(p[k]))*grow}j?c.lineTo(a,b):c.moveTo(a,b);x=a;y=b});c.stroke();if(shown.length){c.beginPath();c.arc(x,y,5*d,0,7);c.fill()}}}
function step(d){if(d>0){if(!part)part=1;else if(n<E.length-1){n++;part=0}else play=false}else if(part)part=0;else if(n){n--;part=1}draw()}
function go(i,v){id=i;view=v;E=DAYS[id].events;B.dataset.view=v;B.dataset.look=v==="write"?"unit":"term";ed.setValue(DAYS[id].source);for(const x of $("runs").children)x.setAttribute("aria-pressed",x.dataset.k===id);for(const x of $("views").children)x.setAttribute("aria-pressed",x.dataset.k===view);history.replaceState(null,"","#"+id+"/"+view);
  if(v==="watch"){n=part=0;at=0;play=true;rows.clear();$("book").replaceChildren();draw()}else setTimeout(()=>ed.refresh())}
const mk=(box,k,t,f)=>{const b=el("button",{onclick:f},t);b.dataset.k=k;$(box).append(b)};let at=0;
for(const k in DAYS)mk("runs",k,NAME[k],()=>go(k,view));mk("views","write","Code",()=>go(id,"write"));mk("views","watch","Run",()=>go(id,"watch"));
$("compile").onclick=()=>go(id,"watch");$("back").onclick=()=>go(id,"write");
$("next").onclick=()=>{play=false;if(!part)step(1);else{step(1);step(1)}play=false;draw()};$("prev").onclick=()=>{play=false;if(n){n--;part=1}else part=0;draw()};
$("play").onclick=()=>{if(!play&&n===E.length-1&&part){n=part=0}play=!play;at=0;draw()};$("speed").onclick=()=>{speed={1:3,3:10,10:1}[speed];$("speed").textContent=`Speed ${speed}×`};
const[a0,b0]=location.hash.slice(1).split("/");go(DAYS[a0]?a0:"backwards",b0==="write"?"write":"watch");
let last=performance.now();requestAnimationFrame(function tick(t){requestAnimationFrame(tick);const dt=Math.min(.1,(t-last)/1000);last=t;if(view!=="watch")return;if(play){at+=dt*speed;if(at>1.1){at=0;step(1)}}graph(dt*speed)});
