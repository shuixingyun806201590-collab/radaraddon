// Standalone visual study: fixed-step cosmetic physics against explicit scene boxes.
// Minecraft uses the same lifecycles, but traces loaded voxel shapes and moving ships.
const boxes=[
 {min:[-11,0,-13],max:[-3,5,-12],kind:'stone',color:[.53,.54,.51,1]},
 {min:[4,0,-12],max:[12,5,-11],kind:'metal',color:[.38,.48,.53,1]},
 {min:[-14,0,-5],max:[-13,4,5],kind:'wood',color:[.55,.34,.18,1]},
 {min:[-500,-1,-500],max:[500,0,500],kind:'stone',color:[.4,.4,.3,1]}
];
function contact(a,b,water){
 let best=null;
 for(const box of (water?[]:boxes)){
  let lo=0,hi=1,normal=[0,1,0];
  for(let axis=0;axis<3;axis++){
   let d=b[axis]-a[axis];
   if(Math.abs(d)<1e-8){if(a[axis]<box.min[axis]||a[axis]>box.max[axis]){hi=-1;break}continue}
   let t0=(box.min[axis]-a[axis])/d,t1=(box.max[axis]-a[axis])/d,sign=-Math.sign(d);
   if(t0>t1)[t0,t1]=[t1,t0];
   if(t0>=lo){lo=t0;normal=[0,0,0];normal[axis]=sign}hi=Math.min(hi,t1);
  }
  if(lo<=hi&&lo>=0&&lo<=1&&(!best||lo<best.f))best={f:lo,p:add(a,mul(add(b,mul(a,-1)),lo)),n:normal,kind:box.kind};
 }
 return best;
}
function resetPhysics(view){
 let seed=19783;
 const random=()=>{seed=(Math.imul(seed,1664525)+1013904223)>>>0;return seed/4294967296};
 view.random=random;view.particles=[];view.tick=0;
 const s=clamp((view.power-4)/32),power=view.power;
 const spawn=(p,v,kind,size,life,n,color)=>({p,prev:p.slice(),v,kind,size,end:life,age:0,heatTicks:18+12*n,n,color,spin:0,oldSpin:0,hits:0,rest:0,impact:false,wet:false});
 view.make=spawn;
 for(let i=0;i<(view.water?50+Math.floor(s*85):26+Math.floor(s*60));i++){
  let angle=random()*TAU,n=random(),n2=random(),c=Math.cos(angle),z=Math.sin(angle),ember=i%3!==0;
  if(view.water){
   let spread=(2+power*.13)*Math.sqrt(n),speed=(5+power*.34)*(.45+n2);
   view.particles.push(spawn([c*spread,.1,z*spread],[c*speed,(11+power*.6)*(.5+n),z*speed],5,.04+n2*.11,160+n*40,n,[.66,.85,.94,1]));
  }else{
   let speed=ember?(58+power*2)*(.65+n*.7):(9+power*.42)*(.6+n),vy=speed*(ember?.035+n2*.45:.35+n2*.85);
   view.particles.push(spawn([0,.28,0],[c*speed,vy,z*speed],ember?1:0,ember?.018+n*.022:.08+n*.13,ember?200+n*80:240+n*100,n,[.36,.32,.25,1]));
  }
 }
}
function advancePhysics(view,seconds){
 let target=Math.floor(seconds*20);if(view.tick>target||!view.particles)resetPhysics(view);
 const random=view.random,make=view.make;
 while(view.tick<target){
  let children=[];
  for(let p of view.particles){
   p.prev=p.p.slice();p.oldSpin=p.spin;p.age++;
   if(p.age>=p.end||p.rest)continue;
   if(p.kind===6){p.v=mul(p.v,.92);p.p=add(p.p,mul(p.v,.05));continue}
   let gravity=p.kind===2?-1.5:p.kind===5?18:22,drag=p.kind===2?.91:p.wet?.72:p.kind===1||p.kind===4?.965:.985;
   p.v=mul(add(p.v,[0,-gravity*.05,0]),drag);
   let next=add(p.p,mul(p.v,.05)),hit=contact(p.p,next,view.water);
   if(hit){
    p.p=add(hit.p,mul(hit.n,.015+p.size*.4));p.hits++;
    if(!p.impact&&(p.kind===0||p.kind===1)){
     p.impact=true;let metal=hit.kind==='metal',wood=hit.kind==='wood';
     for(let i=0;i<(metal?7:5);i++){
      let v=[random()-.5,random()-.3,random()-.5];if(dot(v,hit.n)<0)v=mul(v,-1);v=mul(add(v,mul(hit.n,.7)),metal?8:wood?4:2);
      children.push(make(add(hit.p,mul(hit.n,.06)),v,metal?4:wood?3:2,metal?.015:wood?.045:.13,metal?12+random()*10:wood?160+random()*80:35+random()*25,random(),wood?[.59,.38,.18,1]:metal?[1,.68,.22,1]:[.55,.52,.46,1]));
     }
    }
    let inward=dot(p.v,hit.n);if(inward<0)p.v=mul(add(p.v,mul(hit.n,-inward*1.28)),.58);
    if(p.kind===1)p.heatTicks=Math.min(p.heatTicks,p.age+4);
    if(p.kind===4)p.end=Math.min(p.end,p.age+7);
    if(p.kind===2||p.kind===5)p.end=Math.min(p.end,p.age+12);
    if(hit.n[1]>.45&&(dot(p.v,p.v)<5||p.hits>=3)){p.rest=1;p.v=[0,0,0];if(p.kind===0||p.kind===3)p.end=Math.max(p.end,p.age+120+60*p.n)}
   }else p.p=next;
   p.spin+=(p.n-.5)*.8/Math.pow(2,p.hits);
   if(view.water&&p.p[1]<0&&!p.wet){
    p.wet=true;p.v=mul(p.v,.36);p.end=Math.min(p.end,p.age+10);
    for(let i=0;i<2;i++){let a=p.n*19+i*Math.PI;children.push(make([p.p[0],.03,p.p[2]],[Math.cos(a),0,Math.sin(a)],6,.16+p.size,42+p.n*35,p.n,[.8,.94,1,1]))}
   }
  }
  view.particles=view.particles.filter(p=>p.age<p.end).concat(children);view.tick++;
 }
 return seconds*20-target;
}
