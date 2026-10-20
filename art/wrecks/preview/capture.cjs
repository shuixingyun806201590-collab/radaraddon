const fs=require('fs');
const {chromium}=require('C:/Users/3k9s/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const root='D:/5-tor-reference/art/wrecks';
(async()=>{
const b=await chromium.launch({headless:true,executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',args:['--enable-webgl','--use-angle=swiftshader','--enable-unsafe-swiftshader']});
try{
 const p=await b.newPage({viewport:{width:1550,height:1000}}),errors=[];
 p.on('pageerror',e=>errors.push(String(e)));
 p.on('response',r=>{if(r.status()>=400)errors.push(r.status()+' '+r.url())});
 await p.goto('http://127.0.0.1:8781/preview/?autoplay=0');
 await p.waitForFunction(()=>window.ready);await p.evaluate(()=>stop());
 const results=[];
 for(const [v,m,t,view,name]of [
  ['t72','cookoff',2.2,'hero','t72-airborne'],
  ['t72','cookoff',6,'hero','t72-landed'],
  ['t72','wreck',0,'top','t72-open-ring'],
  ['tor','wreck',0,'hero','tor-wreck'],
  ['gepard','wreck',0,'hero','gepard-wreck'],
  ['t72','cookoff',22,'hero','t72-embers']
 ]){
  await p.evaluate(async({v,m,t,view})=>{await select(v,m);stop();setTime(t);setView(view)},{v,m,t,view});
  await p.waitForTimeout(250);
  results.push(await p.evaluate(()=>{let triangles=0,finite=true;model.traverse(n=>{if(n.isMesh){triangles+=(n.geometry.index?.count||n.geometry.attributes.position.count)/3;finite&&=Array.from(n.geometry.attributes.position.array).every(Number.isFinite)}});return{triangles,finite,sprites:sprites.filter(s=>s.visible).length}}));
  await p.screenshot({path:root+'/preview/'+name+'.png'});
 }
 await p.evaluate(()=>{stop();setTime(65)});
 const retained=await p.evaluate(()=>({visible:model.visible,sprites:sprites.filter(s=>s.visible).length}));
 await p.evaluate(()=>setTime(0));
 const reset=await p.evaluate(()=>({wreckVisible:model.visible,intactVisible:intactModel.visible,sprites:sprites.filter(s=>s.visible).length}));
 const audio=await p.evaluate(async()=>{const f=await(await fetch('../fx/manifest.json')).json();return Promise.all(Object.values(f.audio).map(async n=>{const a=new Audio('../fx/'+n);return new Promise(resolve=>{a.onloadedmetadata=()=>resolve({name:n,duration:a.duration});a.onerror=()=>resolve({name:n,error:true});a.load()})}))});
 const flight=await p.evaluate(()=>{
  const turret=model.getObjectByName('turret'),point=new T.Vector3();let minY=Infinity,finite=true;
  for(let i=49;i<=480;i++){
   setTime(i/60);turret.updateWorldMatrix(true,true);
   turret.traverse(n=>{if(!n.isMesh)return;const pos=n.geometry.attributes.position;for(let j=0;j<pos.count;j++){point.fromBufferAttribute(pos,j).applyMatrix4(n.matrixWorld);minY=Math.min(minY,point.y);finite&&=Number.isFinite(point.y)}});
  }
  setTime(8);const finalBox=new T.Box3();model.updateMatrixWorld(true);model.traverse(n=>{if(n.isMesh){const a=n.geometry.attributes.position;for(let j=0;j<a.count;j++)finalBox.expandByPoint(point.fromBufferAttribute(a,j).applyMatrix4(n.matrixWorld))}});setTime(0);
  return {minY,finite,finalBounds:[finalBox.min.toArray(),finalBox.max.toArray()]};
 });
 await p.evaluate(async()=>{await select('t72','wreck');stop()});
 const staticBounds=await p.evaluate(()=>{const b=new T.Box3().setFromObject(model);return[b.min.toArray(),b.max.toArray()]});
 const report={results,retained,reset,audio,flight,staticBounds,errors};fs.writeFileSync(root+'/preview/browser-check.json',JSON.stringify(report,null,2));console.log(JSON.stringify(report));
}finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
