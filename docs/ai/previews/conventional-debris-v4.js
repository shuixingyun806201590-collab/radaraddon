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
 let seed=19783;const random=()=>{seed=(Math.imul(seed,1664525)+1013904223)>>>0;return seed/4294967296};
 view.random=random;view.particles=[];view.tick=0;
 view.make=(p,v,size,life,n,secondary)=>({p,prev:p.slice(),v,size,end:life,age:0,n,secondary,impact:false,fadeTicks:10});
 if(view.water)return;
 const s=clamp((view.power-4)/32),power=view.power;
 for(let i=0;i<26+Math.floor(s*60);i++){
  let angle=random()*TAU,n=random(),n2=random();if(i%3===0)continue;
  let speed=(58+power*2)*(.65+n*.7);
  view.particles.push(view.make([0,.18,0],[Math.cos(angle)*speed,speed*(.035+n2*.45),Math.sin(angle)*speed],.018+n*.022,18+n*12,n,false));
 }
}
function advancePhysics(view,seconds){
 let target=Math.floor(seconds*20);if(view.tick>target||!view.particles)resetPhysics(view);
 const random=view.random,make=view.make;
 const retire=(p,t)=>{p.end=Math.min(p.end,p.age+t);p.fadeTicks=Math.min(p.fadeTicks,t)};
 while(view.tick<target){
  let children=[];
  for(let p of view.particles){
   p.prev=p.p.slice();p.age++;if(p.age>=p.end)continue;
   p.v=mul(add(p.v,[0,-22*.05,0]),.965);
   let next=add(p.p,mul(p.v,.05)),hit=contact(p.p,next,view.water);
   if(hit){
    p.p=add(hit.p,mul(hit.n,.015+p.size*.4));
    if(!p.impact&&!p.secondary){
     p.impact=true;if(hit.kind==='metal')for(let i=0;i<7;i++){
      let v=[random()-.5,random()-.3,random()-.5];if(dot(v,hit.n)<0)v=mul(v,-1);
      children.push(make(add(hit.p,mul(hit.n,.06)),mul(add(v,mul(hit.n,.7)),8),.015,12+random()*10,random(),true));
     }
    }
    let inward=dot(p.v,hit.n);if(inward<0)p.v=mul(add(p.v,mul(hit.n,-inward*1.28)),.58);
    retire(p,p.secondary?7:4);
   }else p.p=next;
  }
  view.particles=view.particles.filter(p=>p.age<p.end).concat(children);view.tick++;
 }
 return seconds*20-target;
}
