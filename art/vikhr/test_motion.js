import assert from 'node:assert/strict';
import {sampleShot,maskAt,duration,order} from './motion.js';
let samples=0;
for(const mode of ['single','salvo']){
 let previous=63;
 for(let frame=0;frame<=Math.round(duration[mode]*120);frame++){
  const t=frame/120,mask=maskAt(t,mode);assert.equal(mask|previous,previous,'spent cells cannot refill');previous=mask;
  for(let i=0;i<6;i++){
   const s=sampleShot(t,i,mode,[3,2]);samples++;
   assert.ok([...s.position,s.deploy,s.spin,s.opened].every(Number.isFinite));
   if(s.deploy>0)assert.ok(s.travel-1.30>1.5,'tail must clear tube before wing unfolding');
   if(s.travel>0)assert.equal(s.opened,1,'cover must open before movement');
   if(s.age<0){assert.equal(s.travel,0);assert.equal(s.deploy,0);assert.equal(s.opened,0)}
   if(mode==='single'&&i!==2)assert.equal(s.spent,false);
  }
 }
 assert.equal(maskAt(duration[mode],mode),mode==='single'?59:0);
 assert.equal(maskAt(0,mode),63,'explicit rewind restores loadout');
}
assert.equal(new Set(order).size,6);
const center=sampleShot(3,2),bent=sampleShot(3,2,'single',[3,2]);assert.ok(bent.position[1]>center.position[1]&&bent.position[2]>center.position[2]);
console.log(JSON.stringify({samples,checks:['finite transforms','monotonic magazine','single cell isolation','six unique shots','open before exit','unfold after clearance','rewind reset','direction demonstration'],result:'PASS'}));
