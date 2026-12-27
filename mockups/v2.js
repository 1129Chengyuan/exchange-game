"use strict";
const $=id=>document.getElementById(id),B=document.body,el=(t,p={},...k)=>{const e=Object.assign(document.createElement(t),p);e.append(...k);return e};
const f=n=>n.toLocaleString("en-US"),usd=c=>(c/100).toFixed(2),calm=matchMedia("(prefers-reduced-motion: reduce)").matches;
const TOP=`import java.util.*;

public class Exchange {

`;
const JOBS={trade:{name:"A wrong trade",title:"Best price first",story:["Nils sold 60 shares at 25.10 while Mara was offering 25.40. He wants his $18 back.","Your queue hands out the wrong buyer. Fix it so the highest price comes out first."],
 tests:["buy adds an order","highest price comes out first","no trade when the price is too low"],fails:1,src:TOP+`    // The best buyer should come out first.
    private final PriorityQueue<Order> bids = new PriorityQueue<>(
            (a, b) -> Integer.compare(a.price(), b.price()));

    private final List<Trade> trades = new ArrayList<>();

    /** Sell to the best buyer, if they will pay enough. */
    public void sell(Order order) {
        Order best = bids.peek();
        System.out.println("best buyer: " + best);
        if (best == null || best.price() < order.price()) return;
        bids.poll();
        trades.add(new Trade(best, order));
    }

    /** A buyer joins the queue. */
    public void buy(Order order) {
        bids.offer(order);
    }
}
`},fast:{name:"Slow code",title:"Get it fast",story:["Every trade is correct now, but word got out. Thousands of buyers are waiting, and each sale takes longer than the last.","Reach 1,000,000 orders a second with 8,000 buyers waiting."],
 tests:["highest price comes out first","no trade when the price is too low","1,000,000 orders a second"],fails:2,src:TOP+`    private final List<Order> bids = new ArrayList<>();
    private final List<Trade> trades = new ArrayList<>();

    /** Sell to the best buyer, if they will pay enough. */
    public void sell(Order order) {
        Order best = null;
        for (Order bid : bids) {
            if (best == null || bid.price() > best.price()) {
                best = bid;
            }
        }
        if (best == null || best.price() < order.price()) return;
        bids.remove(best);
        trades.add(new Trade(best, order));
    }

    /** A buyer joins the queue. */
    public void buy(Order order) {
        bids.add(order);
    }
}
`}};
const FAST=JOBS.trade.src.replace("a.price(), b.price()","b.price(), a.price()").replace(/.*println.*\n/,"");
// Timed in Java 21 on this Mac: one buy and one sell, with this many buyers waiting.
const RUN=[{n:1000,list:403376,pq:24763188,upd:8,cmp:18},{n:2000,list:244537,pq:23457993,upd:8,cmp:20},{n:4000,list:138138,pq:23172909,upd:9,cmp:22},{n:8000,list:72380,pq:21966292,upd:9,cmp:24}];
const BUY=[["Theo",2530,50],["Ivo",2510,80],["June",2525,120],["Mara",2540,100],["Sol",2520,60],["Kit",2515,40]].map(([name,price,shares])=>({name,price,shares}));

for(const j of Object.values(JOBS))j.doc=CodeMirror.Doc(j.src,"text/x-java");
const ed=CodeMirror($("editor"),{theme:"x",lineNumbers:true,indentUnit:4,matchBrackets:true,autoCloseBrackets:true,extraKeys:{"Cmd-Enter":compile,"Ctrl-Enter":compile}});
let job="trade",view="write",step=0,at=0,ok=false;
// The mockup doesn't run Java. It only recognises these particular fixes.
const best=s=>/compare\(b\.price\(\),a\.price\(\)\)|b\.price\(\)-a\.price\(\)|comparingInt\(Order::price\)\.reversed|reverseOrder\(/.test(s);
const good=()=>{const s=ed.getValue().replace(/\s+/g,"");return best(s)&&(job==="trade"||/PriorityQueue</.test(s)&&/bids\.poll\(/.test(s)&&!/for\(Order/.test(s))};
const lineOf=re=>ed.getValue().split("\n").findIndex(l=>re.test(l))+1;

// ---- LED wall
const wall=$("wall"),w2=wall.getContext("2d"),off=document.createElement("canvas").getContext("2d",{willReadFrequently:true});
let shown=[];
function glyphs(s){off.canvas.width=420;off.canvas.height=17;off.font='700 17px "Helvetica Neue",Arial,sans-serif';off.fillStyle="#fff";off.fillText(s,0,15);const w=Math.min(420,Math.ceil(off.measureText(s).width)+1),d=off.getImageData(0,0,w,17).data,p=[];for(let y=0;y<17;y++)for(let x=0;x<w;x++)if(d[(y*w+x)*4+3]>110)p.push([x,y]);return{p,w}}
function led(parts){shown=parts;wall.setAttribute("aria-label",parts.map(p=>p[0]).join(" "));const P=12;wall.width=151*P;wall.height=19*P;w2.fillStyle="#1d170d";for(let y=0;y<19;y++)for(let x=0;x<151;x++)w2.fillRect(x*P+3,y*P+3,5,5);
  parts.forEach(([s,c,right])=>{const g=glyphs(s),x0=right?151-g.w:1;w2.fillStyle=w2.shadowColor=c;w2.shadowBlur=9;w2.beginPath();for(const[x,y]of g.p)if(x+x0<151)w2.rect((x+x0)*P+1.5,(y+1)*P+1.5,9,9);w2.fill();w2.shadowBlur=0})}
const AM="#ff9d1e",WH="#fff3df",GR="#54e0a0",RD="#ff5340";

// ---- your own print statements. Enough of println to show how it would feel.
const show=o=>o===null?"null":typeof o==="object"?`Order[name=${o.name}, price=${o.price}, shares=${o.shares}]`:String(o);
function prints(vars,from,to){return ed.getValue().split("\n").flatMap((l,i)=>{const m=l.match(/^\s*System\.out\.println\((.*)\);/);if(!m||i+1<=from||i+1>=to)return[];
  const parts=(m[1].match(/"[^"]*"|[^+"]+/g)||[]).map(p=>p.trim()).filter(Boolean),out=parts.map(p=>{if(p[0]==='"')return p.slice(1,-1);if(p in vars)return show(vars[p]);const q=p.match(/^(\w+)\.(name|price|shares)\(\)$/);if(q&&vars[q[1]])return String(vars[q[1]][q[2]]);if(p==="bids.size()")return String(vars.size);return null});
  return[{line:i+1,cls:"you",text:out.includes(null)?"(the mockup can't work out this print yet)":out.join("")}]})}
function log(items){$("log").replaceChildren(...items.map(i=>el("li",{className:i.cls||""},el("i",{},i.line?"line "+i.line:""),i.text)));$("log").scrollTop=1e6}

// ---- a wrong trade
const order=()=>[...BUY].sort((a,b)=>ok?b.price-a.price:a.price-b.price);
const NILS={name:"Nils",price:2510,shares:60};
function trade(){const q=order(),top=q[0],pk=lineOf(/bids\.peek/),po=lineOf(/bids\.poll/),ad=lineOf(/trades\.add/),se=lineOf(/void sell/),v={order:NILS,best:top,size:6};
  const wrong=!ok,items=[{line:se,text:"sell(Nils, 60 shares, at least 25.10)"}];
  if(step>0)items.push({line:pk,text:`best = ${top.name}, ${usd(top.price)}`},...prints(v,pk,po||999));
  if(step>1)items.push({line:po,text:`took ${top.name} off the queue, 5 left`},...prints({...v,size:5},po,ad||999));
  if(step>2)items.push({line:ad,text:`${top.name} buys 60 from Nils at ${usd(top.price)}`},wrong?{cls:"no",text:"Expected Mara at 25.40. Refund $18.00"}:{cls:"yes",text:"Best price. You earn $0.60"});
  log(items);
  led([[["NILS SELLS 60",AM]],[["NEXT "+usd(top.price),AM]],[["NEXT "+usd(top.price),AM]],[["SOLD "+usd(top.price),wrong?RD:GR],[wrong?"-18.00":"+0.60",wrong?RD:GR,1]]][step]);
  if(!$("rows").children.length)$("rows").append(el("div",{className:"slot"}),...BUY.map(b=>{const r=el("div",{className:"row"},el("span",{className:"n"}),el("b",{},usd(b.price)),el("span",{},b.name),el("span",{},b.shares+" shares"),el("em"));r.dataset.n=b.name;return r}));
  $("rows").firstChild.textContent=step<2?"Nils is waiting for a buyer":"";
  q.forEach((b,i)=>{const r=$("rows").querySelector(`[data-n=${b.name}]`),out=step>1,taken=i===0;r.style.top=(taken&&out?0:62+(out?i-1:i)*47)+"px";
    r.firstChild.textContent=taken&&out?"":String(out?i:i+1);r.className="row"+(taken?(step>2?(wrong?" bad":" good"):step>0?" next":""):"")+(b.name==="Mara"&&wrong&&step>2?" good":"");
    r.lastChild.textContent=taken?(step>2?(wrong?"sold to Nils: wrong buyer":"sold to Nils: best price"):step>1?"handed to Nils":step>0?"next out":""):b.name==="Mara"&&wrong&&step>2?"should have been first":""});
  $("says").textContent=["Nils wants to sell 60 shares for at least 25.10.",`Your method asks the queue who's next. It says ${top.name}, at ${usd(top.price)}.`,`poll() takes ${top.name} off the front, and everyone else moves up.`,ok?"The highest price came out first, so Nils is happy and you earn your fee.":"Your comparator puts the lowest price at the front, so Mara's 25.40 is at the very back."][step]}

// ---- slow code
let sweep=0;
function counts(r){return ok?[[/bids\.peek/,1],[/if \(best == null/,1],[/bids\.poll/,1,`, ${r.cmp} comparisons`],[/trades\.add/,1]]:[[/Order best = null/,1],[/for \(Order/,r.n],[/if \(best == null \|\| bid/,r.n],[/best = bid/,r.upd],[/if \(best == null \|\| best/,1],[/bids\.remove/,1,", but it searches the list too"],[/trades\.add/,1]]}
function fast(){const r=RUN[step],rate=ok?r.pq:r.list,goal=ok;const lines=ed.getValue().split("\n"),a=lines.findIndex(l=>/void sell/.test(l)),e=lines.findIndex((l,i)=>i>a&&/^ {4}}/.test(l)),c=counts(r);
  led([[rate>=1e6?Math.round(rate/1e6)+" MILLION":f(Math.round(rate/1000)*1000),step===3?(ok?GR:RD):AM],["/SEC",WH,1]]);
  $("linesHead").textContent=`How many times each line ran, to sell one order`;
  $("code").replaceChildren(...lines.slice(a,e+1).map((l,i)=>{const hit=c.find(([re])=>re.test(l)),n=hit?hit[1]:0,li=el("li",{className:n>99?"hot":""},el("span",{className:"n"},String(a+i+1)),el("span",{},l.slice(4)),el("b",{},n?f(n)+(n===1?" time":" times")+(hit[2]||""):""));if(n>99){li.style.setProperty("--h",.25+.75*n/8000);li.style.setProperty("--heat","#6b2015")}return li}));
  const us=x=>x>=1e6?(1e9/x).toFixed(0)+" ns":(1e6/x).toFixed(1)+" µs",items=[{text:"Timing buy() then sell(). Your prints are off while timing."}];
  RUN.slice(0,step+1).forEach((q,i)=>items.push({cls:i===step?"key":"",text:`${f(q.n).padStart(5)} buyers   ${us(ok?q.pq:q.list).padStart(7)} each   ${f(ok?q.pq:q.list).padStart(10)} a second`}));
  if(step===3)items.push(ok?{cls:"yes",text:"8 times the buyers, and about the same speed. That's O(log n)."}:{cls:"no",text:"8 times the buyers, about 6 times slower. The loop grows with n: O(n)."},ok?{cls:"yes",text:"Goal reached: 1,000,000 a second"}:{cls:"no",text:"Goal missed: 72,380 of 1,000,000 a second"});
  log(items);
  $("fieldHead").textContent=ok?`${f(r.n)} buyers waiting. Finding the best took ${r.cmp} comparisons`:`${f(r.n)} buyers waiting. Lit means your loop looked at them`;
  $("says").textContent=ok?["The best buyer is already at the front, so there's no search.","Twice the buyers, only 2 more comparisons.","Still only 22 comparisons.","With 8,000 waiting, poll() makes 24 comparisons to bring the next best buyer forward."][step]:["To find one buyer, your loop looks at all 1,000.","Twice the buyers, so twice the looking.","Doubled again. The same line is lit every time.",`Line ${lineOf(/for \(Order/)} is why it's slow: it looks at all 8,000 buyers to sell a single order.`][step];sweep=0}
const dots=$("dots"),dg=dots.getContext("2d");
function drawDots(){const d=Math.min(2,devicePixelRatio||1),W=dots.width=Math.max(1,dots.clientWidth*d|0),H=dots.height=Math.max(1,dots.clientHeight*d|0),n=RUN[step].n;
  let c=Math.max(1,Math.floor(Math.sqrt(W*H/8000)));while(Math.floor(W/c)*Math.floor(H/c)<8000&&c>1)c-=.25;const per=Math.floor(W/c),z=Math.max(1,c*.72),k=calm?1:Math.min(1,sweep/1.5),lit=Math.floor(n*k);
  const path=new Set();if(ok){let i=0,j=0;while(i<n){path.add(i);if(2*i+2<n)path.add(2*i+1),path.add(2*i+2);i=2*i+1+(j++*7%3&1)}}
  for(let i=0;i<n;i++){const on=ok?path.has(i)&&Math.log2(i+1)/13<=k:i<lit,head=!ok&&k<1&&i>=lit-per&&i<lit;dg.fillStyle=on?(ok?GR:head?"#fff3df":"#d9472f"):"#3b2e19";const q=ok&&on?c*1.15:z;dg.fillRect((i%per)*c-(q-z)/2,(i/per|0)*c-(q-z)/2,q,q)}}

// ---- moving around
const draw=()=>{job==="trade"?trade():fast();[...$("steps").children].forEach((b,i)=>b.setAttribute("aria-pressed",i===step))};
function go(j,v){job=j;view=v;B.dataset.job=j;B.dataset.view=v;B.dataset.look=v==="write"?"unit":"term";const J=JOBS[j];if(ed.getDoc()!==J.doc)ed.swapDoc(J.doc);
  $("title").textContent=J.title;$("story").replaceChildren(...J.story.map(s=>el("p",{},s)));tests(J.result);press();history.replaceState(null,"","#"+j+"/"+v);
  if(v==="watch"){ok=good();step=0;at=0;$("rows").replaceChildren();$("steps").replaceChildren(...(j==="trade"?["1","2","3","4"]:RUN.map(r=>f(r.n))).map((s,i)=>{const b=el("button",{onclick:()=>{step=i;at=-1e9;draw()}},s);b.setAttribute("aria-label",j==="trade"?"Step "+s:s+" buyers");return b}));draw()}else setTimeout(()=>ed.refresh())}
function press(){[...$("jobs").children].forEach(b=>b.setAttribute("aria-pressed",b.dataset.k===job));[...$("views").children].forEach(b=>b.setAttribute("aria-pressed",b.dataset.k===view))}
function tests(r){const J=JOBS[job];$("tests").replaceChildren(...J.tests.map((s,i)=>el("li",{className:r===undefined?"":r||i!==J.fails?"ok":"no"},el("i"),s)))}
function compile(){const b=$("compile");if(b.classList.contains("busy"))return;b.classList.add("busy");b.firstChild.textContent="Compiling";setTimeout(()=>{tests(JOBS[job].result=good());setTimeout(()=>{b.classList.remove("busy");b.firstChild.textContent="Compile";go(job,"watch")},700)},400)}
const mk=(box,k,n,fn)=>{const b=el("button",{onclick:fn},n);b.dataset.k=k;$(box).append(b)};
for(const k in JOBS)mk("jobs",k,JOBS[k].name,()=>go(k,view));
mk("views","fix","Fill in the fix",()=>{JOBS[job].doc.setValue(job==="trade"?JOBS.trade.src.replace("a.price(), b.price()","b.price(), a.price()"):FAST);go(job,view)});
mk("views","write","Write",()=>go(job,"write"));mk("views","watch","Watch",()=>go(job,"watch"));
$("compile").onclick=compile;$("again").onclick=()=>{step=0;at=0;draw()};$("back").onclick=()=>go(job,"write");
let last=performance.now();
requestAnimationFrame(function tick(now){requestAnimationFrame(tick);const dt=Math.min(.1,(now-last)/1000);last=now;if(view!=="watch")return;at+=dt;sweep+=dt;if(at>(job==="trade"?2.6:3)&&step<3){at=0;step++;draw()}if(job==="fast")drawDots()});
const[a0,b0]=location.hash.slice(1).split("/");go(JOBS[a0]?a0:"trade",b0==="watch"?"watch":"write");
