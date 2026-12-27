"use strict";
const $=id=>document.getElementById(id),B=document.body,el=(t,p={},...k)=>{const e=Object.assign(document.createElement(t),p);e.append(...k);return e};
const NAMES={"1-backwards":"Backwards queue","2-list":"Loop","3-queue":"Queue","4-one-lock":"Loop, 4 threads, 1 lock","5-per-stock":"Loop, 1 thread per stock","6-no-lock":"Queue, 4 threads, no lock"};
const f=n=>Math.round(n).toLocaleString("en-US"),N=80,SEC=4;
const dur=u=>u==null?"none":u<1?Math.round(u*1000)+" ns":u<1000?(u<10?u.toFixed(1):Math.round(u))+" µs":u<1e6?(u<1e4?(u/1e3).toFixed(1):Math.round(u/1e3))+" ms":(u/1e6).toFixed(1)+" s";
const AM="#ff9d1e",WH="#fff3df",CY="#6fd0e8",RD="#ff5340",OLD="#8f7650";
let id="2-list",vs="",view="watch",t=0,play=true,tab="Console",R;
const ed=CodeMirror($("editor"),{mode:"text/x-java",theme:"x",lineNumbers:true,readOnly:true});

// ---- LED wall: just the two numbers under the cursor
const wall=$("wall"),w2=wall.getContext("2d"),off=document.createElement("canvas").getContext("2d",{willReadFrequently:true}),memo={};let ledKey="";
function glyphs(s){if(memo[s])return memo[s];off.canvas.width=420;off.canvas.height=17;off.font='700 17px "Helvetica Neue",Arial,sans-serif';off.fillStyle="#fff";off.fillText(s,0,15);const w=Math.min(420,Math.ceil(off.measureText(s).width)+1),d=off.getImageData(0,0,w,17).data,p=[];for(let y=0;y<17;y++)for(let x=0;x<w;x++)if(d[(y*w+x)*4+3]>110)p.push([x,y]);return memo[s]={p,w}}
function led(a,b){const key=a+b;if(key===ledKey)return;ledKey=key;const P=8,W=Math.max(180,Math.round(wall.clientWidth/wall.clientHeight*19));wall.setAttribute("aria-label",a+", slowest 1% waited "+b);wall.width=W*P;wall.height=19*P;w2.fillStyle="#1d170d";for(let y=0;y<19;y++)for(let x=0;x<W;x++)w2.fillRect(x*P+2,y*P+2,3.5,3.5);
  [[a,AM,1],[b,CY,W-glyphs(b).w]].forEach(([s,c,x0])=>{const g=glyphs(s);w2.fillStyle=w2.shadowColor=c;w2.shadowBlur=6;w2.beginPath();for(const[x,y]of g.p)w2.rect((x+x0)*P+1,(y+1)*P+1,6,6);w2.fill();w2.shadowBlur=0})}

// ---- charts, all on one time axis
const X0=64,XW=836,X=b=>X0+b/(N-1)*XW,rate=v=>v*1000/50;
const path=(a,y)=>{let d="",pen=false;a.forEach((v,i)=>{if(v==null){pen=false;return}d+=(pen?"L":"M")+X(i).toFixed(1)+" "+y(v).toFixed(1);pen=true});return d};
const line=(a,y,c,w=2.5,dash="")=>`<path d="${path(a,y)}" fill="none" stroke="${c}" stroke-width="${w}" stroke-dasharray="${dash}" stroke-linejoin="round" vector-effect="non-scaling-stroke"/>`;
function chart(title,keys,h,body,cls=""){const s=el("div",{className:"ch "+cls});s.append(el("h2",{},title,...keys.map(([n,c,sq])=>{const e=el("span",{className:sq?"sq":""},n);e.style.setProperty("--c",c);if(sq)e.style.color="#d9bf92";return e})));s.insertAdjacentHTML("beforeend",`<svg viewBox="0 0 910 ${h}" preserveAspectRatio="none" aria-hidden="true">${body}<rect class="hide" y="-6" width="910" height="${h+12}" fill="#0b0a08"/><line class="cur" y1="0" y2="${h}" stroke="${WH}" stroke-width="1.5" vector-effect="non-scaling-stroke"/></svg>`);return s}
const grid=(h,ys)=>ys.map(([y,s])=>`<line x1="${X0}" x2="${X0+XW}" y1="${y}" y2="${y}" stroke="#2b2214" vector-effect="non-scaling-stroke"/><text x="${X0-8}" y="${y+4}" text-anchor="end">${s}</text>`).join("");
function charts(){const o=vs&&RUNS[vs],H=190,y1=v=>H-8-Math.min(415000,rate(v))/420000*(H-18),y2=v=>H-8-(Math.log10(Math.max(v,.05))+1.3)/7.9*(H-18),k=vs?[[NAMES[vs],OLD]]:[];
  const c=[chart("Orders per second",[["arriving",WH],["handled",AM],...k],H,grid(H,[0,100,200,300,400].map(v=>[y1(v*50),v?v+"k":"0"]))+(o?line(o.out,y1,OLD,2,"6 5"):"")+line(R.in,y1,WH,1.5)+line(R.out,y1,AM,3)),
  chart("How long orders waited",[["typical",AM],["slowest 1%",CY],...k],H,grid(H,[[1,"1 µs"],[100,"100 µs"],[1e4,"10 ms"],[1e6,"1 s"]].map(([v,s])=>[y2(v),s]))+(o?line(o.p99,y2,OLD,2,"6 5"):"")+line(R.p99,y2,CY,2)+line(R.p50,y2,AM,3))];
  const n=R.threads.length;if(n>1){const h=104,rh=h/n,w=XW/N;let s="";R.threads.forEach((bins,i)=>{s+=`<text x="${X0-8}" y="${i*rh+rh/2+4}" text-anchor="end">${i}</text>`;bins.forEach((b,j)=>{const T=b[0]+b[1]+b[2]||1;let y=i*rh+2,H2=rh-5;[AM,RD,"#2b2214"].forEach((c,q)=>{const z=b[q]/T*H2;if(z>.2)s+=`<rect x="${X0+j*w}" y="${y}" width="${w+.3}" height="${z}" fill="${c}"/>`;y+=z})})});
    c.push(chart("Threads",[["running your code",AM,1],["waiting for a lock",RD,1],["idle","#5a4a2c",1]],h,s,"th"))}
  $("charts").replaceChildren(...c)}
// Browsers stretch SVG text with the chart, so undo that after layout.
function unstretch(){document.querySelectorAll(".ch svg").forEach(s=>{const v=s.viewBox.baseVal,kx=v.width/s.clientWidth,ky=v.height/s.clientHeight;s.querySelectorAll("text").forEach(e=>{const x=+e.getAttribute("x"),y=+e.getAttribute("y");e.setAttribute("transform",`translate(${x} ${y}) scale(${kx} ${ky}) translate(${-x} ${-y})`)})})}
addEventListener("resize",()=>{ledKey="";unstretch()});

// ---- right side
const ms=s=>(s/1000).toFixed(2)+" s";
let log=[];
function prepare(){log=[...R.console.map(c=>({...c})),...R.samples.map(([b,i,s,got,want])=>({t:b*50,kind:"check",text:`order ${f(i)}, ${s}: you traded at ${got<0?"nothing":(got/100).toFixed(2)}, reference traded at ${(want/100).toFixed(2)}`}))].sort((a,b)=>a.t-b.t);
  const e=Object.values(R.errors).reduce((a,b)=>a+b,0),facts=[["arrived",f(R.total)],["handled",f(R.handled),R.handled<R.total*.99],["trades unlike the reference",f(R.bad),R.bad>0],["exceptions",f(e),e>0]];
  $("facts").replaceChildren(...facts.flatMap(([n,v,bad])=>[el("dd",{className:bad?"no":""},v),el("dt",{},n)]));
  $("last").replaceChildren(...facts.map(([n,v,bad])=>el("li",{},n,el("span",{className:bad?"no":""},v))));
  $("tabs").replaceChildren(...["Console","My prints","Fields","Time by line"].map(n=>el("button",{role:"tab",onclick:()=>{tab=n;seen="";panel()}},n)))}
let seen="";
// Java credits a loop's time to its closing brace. Move it to the loop's first line.
function byLoop(src){const out={};for(let[n,c]of Object.entries(R.lines)){n=+n;if(/^\s*}\s*$/.test(src[n-1])){let depth=1,k=n-1;while(k>0&&!(depth<=0&&/\b(for|while)\b/.test(src[k]))){k--;for(const ch of[...src[k]].reverse()){if(ch==="}")depth++;if(ch==="{")depth--}}if(k>0)n=k+1}out[n]=(out[n]||0)+c}return out}
function panel(){[...$("tabs").children].forEach(b=>b.setAttribute("aria-selected",b.textContent===tab));const p=$("panel"),now=t*1000;
  if(tab==="Time by line"){if(seen===id+tab)return;seen=id+tab;const src=R.source.split("\n"),all=Object.values(R.lines).reduce((a,b)=>a+b,0)||1,top=Object.entries(byLoop(src)).sort((a,b)=>b[1]-a[1]).slice(0,6);
    p.replaceChildren(el("p",{},"Every millisecond, the recorder notes which line of yours each busy thread is on."),...(all<30?[el("p",{},`Your code was barely ever caught running: only ${all} samples in 4 seconds.`)]:top.map(([n,c])=>{const r=el("div",{className:"ln"},el("span",{},n+"  "+src[n-1].trim().replace(/ \{$/,"")),el("b",{},c/all<.01?"under 1%":Math.round(c/all*100)+"%"));r.style.setProperty("--h",c/all);return r})));return}
  if(tab==="Fields"){const s=R.fields.filter(x=>x[0]*50<=now).at(-1)||R.fields[0],k=id+tab+s[0];if(seen===k)return;seen=k;const y=p.scrollTop;p.replaceChildren(...s[1].map(([n,v,first])=>{const d=el("div",{className:"fld"},el("b",{},n),el("span",{},v));if(first.length)d.append(el("table",{},...first.slice(0,n.includes("ACME")?6:2).map(o=>el("tr",{},...(Array.isArray(o)?[o[0],(o[1]/100).toFixed(2),o[2]+" shares"]:[o]).map(c=>el("td",{},c))))));return d}));p.scrollTop=y;return}
  const list=log.filter(l=>tab==="Console"||l.kind==="print"),n=list.filter(l=>l.t<=now).length,k=id+tab+n;if(seen===k)return;const same=seen.startsWith(id+tab);seen=k;
  if(!same||!p.querySelector("ol"))p.replaceChildren(list.length?el("ol",{},...list.map(l=>el("li",{className:l.kind,onclick:()=>{t=l.t/1000;play=false}},el("i",{},ms(l.t)),el("span",{},l.text,R.threads.length>1&&l.thread?el("small",{},"  "+l.thread):""))),...(tab==="Console"?Object.entries(R.errors).map(([e,c])=>el("li",{className:"error"},el("i",{},"total"),el("span",{},`${e}: ${f(c)} times`))):[])):el("p",{},"Nothing yet. Add System.out.println anywhere in your code."));
  const li=p.querySelectorAll("ol li");list.forEach((l,i)=>li[i].classList.toggle("later",l.t>now));if(li[n-1])p.scrollTop=Math.max(0,li[n-1].offsetTop-p.offsetTop-p.clientHeight*.6)}
$("panel").style.position="static";

function draw(){const b=Math.min(N-1,Math.floor(t/SEC*N));led(f(Math.round(rate(R.out[b])/1000)*1000)+"/S",dur(R.p99[b]).replace("µs","US").toUpperCase());document.querySelectorAll(".cur").forEach(l=>{l.setAttribute("x1",X(b));l.setAttribute("x2",X(b))});document.querySelectorAll(".hide").forEach(r=>r.setAttribute("x",X(b)+1));$("clock").textContent=t.toFixed(2)+" s";const c=$("charts");c.setAttribute("aria-valuemin",0);c.setAttribute("aria-valuemax",SEC);c.setAttribute("aria-valuenow",t.toFixed(2));panel()}
function go(i,v){id=i;view=v;R=RUNS[id];if(vs===id)vs="";B.dataset.view=v;B.dataset.look=v==="write"?"unit":"term";$("title").textContent=NAMES[id];ed.setValue(R.source);
  $("vs").replaceChildren(el("option",{value:""},"nothing"),...Object.keys(RUNS).filter(k=>k!==id).map(k=>el("option",{value:k,selected:k===vs},NAMES[k])));
  for(const x of $("runs").children)x.setAttribute("aria-pressed",x.dataset.k===id);for(const x of $("views").children)x.setAttribute("aria-pressed",x.dataset.k===view);history.replaceState(null,"","#"+id+"/"+view);prepare();
  if(v==="watch"){t=0;play=true;seen="";ledKey="";charts();unstretch();draw()}else setTimeout(()=>ed.refresh())}
const mk=(box,k,n,fn)=>{const b=el("button",{onclick:fn},n);b.dataset.k=k;$(box).append(b)};
for(const k in RUNS)mk("runs",k,NAMES[k],()=>go(k,view));mk("views","write","Code",()=>go(id,"write"));mk("views","watch","Run",()=>go(id,"watch"));
$("compile").onclick=()=>go(id,"watch");$("back").onclick=()=>go(id,"write");$("again").onclick=()=>{t=0;play=true};$("vs").onchange=e=>{vs=e.target.value;charts();unstretch();draw()};
const seek=e=>{const s=$("charts").querySelector("svg").getBoundingClientRect(),x=(e.clientX-s.left)/s.width*910;t=Math.max(0,Math.min(SEC-.01,(x-X0)/XW*SEC));play=false;draw()};
$("charts").onpointerdown=e=>{$("charts").setPointerCapture(e.pointerId);seek(e)};$("charts").onpointermove=e=>{if(e.buttons)seek(e)};
$("charts").onkeydown=e=>{const d={ArrowLeft:-.05,ArrowRight:.05}[e.key];if(d){e.preventDefault();play=false;t=Math.max(0,Math.min(SEC-.01,t+d));draw()}};
const[a0,b0]=location.hash.slice(1).split("/");go(RUNS[a0]?a0:"2-list",b0==="write"?"write":"watch");
let last=performance.now();requestAnimationFrame(function tick(n){requestAnimationFrame(tick);const d=Math.min(.1,(n-last)/1000);last=n;if(view!=="watch")return;if(play){t+=d;if(t>=SEC-.01){t=SEC-.01;play=false}}draw()});
