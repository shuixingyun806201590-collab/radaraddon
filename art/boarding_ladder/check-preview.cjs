const {chromium}=require('C:/Users/3k9s/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
(async()=>{
 const browser=await chromium.launch({headless:true,executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe'});
 const page=await browser.newPage({viewport:{width:1440,height:1000}}),errors=[];
 page.on('pageerror',e=>errors.push(e.message));await page.goto('http://127.0.0.1:8791/preview/');await page.waitForFunction(()=>window.ready);
 const checks=await page.evaluate(()=>{
  let poses=0,tris=0,bad=0;
  model.traverse(n=>{if(n.isMesh){const p=n.geometry.attributes.position,norm=n.geometry.attributes.normal;tris+=p.count/3;for(let i=0;i<p.count;i+=3){const a=new T.Vector3().fromBufferAttribute(p,i),b=new T.Vector3().fromBufferAttribute(p,i+1),c=new T.Vector3().fromBufferAttribute(p,i+2);const cross=b.sub(a).cross(c.sub(a));if(!Number.isFinite(cross.length())||cross.length()<1e-9||cross.dot(new T.Vector3().fromBufferAttribute(norm,i))<=0)bad++}}});
  for(let h=1;h<3.001;h+=.1){setHeight(h);model.updateMatrixWorld(true);const top=model.getObjectByName('stage_10');if(Math.abs(top.position.y+1-h)>.003)throw Error('Landing height');
   let previous=.52;for(let i=1;i<=10;i++){let y=.52+i*.048+model.getObjectByName('stage_'+i).position.y;if(y-previous>.29||y-previous<.045)throw Error('Sleeve overlap');previous=y;}
   for(const s of [-1,1]){const end=model.getObjectByName('stay_inner_'+s).localToWorld(new T.Vector3(0,.94,0));const expect=new T.Vector3(-.78+.48*.46+.35+(h-1)*.46,h-.09,s*.37);if(end.distanceTo(expect)>.004)throw Error('Rear stay connection');}poses++;
  }
  if(bad)throw Error('Invalid geometry '+bad);return {poses,triangles:tris,invalidTriangles:bad,clips:gltf.animations.map(c=>c.name)};
 });
 for(const h of [1,2,3]){await page.evaluate(h=>setHeight(h),h);await page.waitForTimeout(100);await page.screenshot({path:`art/boarding_ladder/preview/height-${h}.png`});}
 await page.evaluate(()=>view('side'));await page.waitForTimeout(100);await page.screenshot({path:'art/boarding_ladder/preview/side.png'});
 await page.click('#roll');await page.waitForTimeout(700);await page.screenshot({path:'art/boarding_ladder/preview/rolling.png'});
 await page.evaluate(()=>{model.updateMatrixWorld(true);if(model.getObjectByName('foot_0').position.y<.15)throw Error('Feet not raised');setHeight(2);if(Math.abs(model.getObjectByName('cart').position.x)>.001||Math.abs(model.getObjectByName('foot_0').position.y)>.001)throw Error('Animation state not reset')});
 if(errors.length)throw Error(errors.join('\n'));console.log(JSON.stringify({errors,...checks,movingAndReset:true}));await browser.close();
})().catch(e=>{console.error(e);process.exit(1)});
