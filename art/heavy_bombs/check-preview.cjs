const {chromium}=require('C:/Users/3k9s/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const fs=require('fs'),path=require('path');
(async()=>{
 const browser=await chromium.launch({executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',headless:true});
 const page=await browser.newPage({viewport:{width:1600,height:1000}}),errors=[];
 page.on('pageerror',e=>errors.push(e.message));page.on('response',r=>{if(r.status()>=400)errors.push(r.status()+' '+r.url())});
 await page.goto('http://127.0.0.1:8790/preview/');await page.waitForFunction(()=>window.ready);
 const stats=await page.evaluate(()=>Object.entries({...models,...Object.fromEntries(Object.entries(racks).map(([k,v])=>[k+'_rack',v]))}).map(([id,m])=>{m.updateMatrixWorld(true);let bad=0,degenerate=0,uvBad=0,triangles=0;const min=[Infinity,Infinity,Infinity],max=[-Infinity,-Infinity,-Infinity];
  m.traverse(n=>{if(!n.isMesh)return;const p=n.geometry.attributes.position,u=n.geometry.attributes.uv;for(let i=0;i<p.count;i++){let v=new T.Vector3().fromBufferAttribute(p,i);for(let k=0;k<3;k++){const x=v.getComponent(k);if(!Number.isFinite(x))bad++;min[k]=Math.min(min[k],x);max[k]=Math.max(max[k],x)}if(u.getX(i)<0||u.getX(i)>1||u.getY(i)<0||u.getY(i)>1)uvBad++}for(let i=0;i<p.count;i+=3){const a=new T.Vector3().fromBufferAttribute(p,i),b=new T.Vector3().fromBufferAttribute(p,i+1),c=new T.Vector3().fromBufferAttribute(p,i+2);if(b.sub(a).cross(c.sub(a)).length()<1e-9)degenerate++;triangles++}});return{id,bad,degenerate,uvBad,triangles,length:max[0]-min[0]}}));
 for(const [id,v]of [['all','hero'],['all','side'],['fab3000','hero'],['fab3000','rear'],['fab9000','hero'],['fab9000','side'],['gbu57','hero'],['gbu57','detail'],['gbu57','rear']]){
  await page.evaluate(([id,v])=>{select(id);view(v)},[id,v]);await page.waitForTimeout(220);await page.screenshot({path:path.join(__dirname,'preview',id+'-'+v+'.png')});
 }
 const states=[];
 for(const id of ['fab3000','fab9000','gbu57'])for(const mode of ['projectile','empty','loaded']){
  await page.evaluate(([id,mode])=>{select(id);setMode(mode);view('side')},[id,mode]);
  const visible=await page.evaluate(id=>({bomb:models[id].visible,rack:racks[id].visible}),id);
  if(visible.bomb!==(mode!=='empty')||visible.rack!==(mode!=='projectile'))errors.push('Incorrect state '+id+'/'+mode);
  states.push({id,mode,...visible});await page.waitForTimeout(150);
  await page.screenshot({path:path.join(__dirname,'preview',id+'-'+mode+'-side.png')});
 }
 await page.getByLabel('灰模：检查轮廓').check();await page.evaluate(()=>{select('all');view('hero')});await page.waitForTimeout(180);await page.screenshot({path:path.join(__dirname,'preview/gray.png')});
 await page.goto('http://127.0.0.1:8790/preview/?rev=silhouette-rebuild-6&model=fab9000&mode=projectile&view=profile&clean=1&gray=1');await page.waitForFunction(()=>window.ready);await page.waitForTimeout(250);await page.screenshot({path:path.join(__dirname,'preview/fab9000-reference-profile.png')});
 const report={errors,stats,states,grayControl:await page.getByLabel('灰模：检查轮廓').isChecked()};fs.writeFileSync(path.join(__dirname,'preview/validation.json'),JSON.stringify(report,null,2));console.log(JSON.stringify(report));await browser.close();
 if(errors.length||stats.some(s=>s.bad||s.degenerate||s.uvBad))process.exit(1);
})();
