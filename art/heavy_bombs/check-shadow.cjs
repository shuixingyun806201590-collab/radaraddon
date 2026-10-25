const {chromium}=require('C:/Users/3k9s/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
const path=require('path');
(async()=>{
 const browser=await chromium.launch({executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',headless:true});
 const page=await browser.newPage({viewport:{width:1600,height:1000}}),errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 await page.goto('http://127.0.0.1:8790/preview/?model=fab9000&mode=projectile&clean=1&gray=1');await page.waitForFunction(()=>window.ready);
 for(const [name,pos]of [['back',[6,3,-6]],['front',[-6,3,6]],['top',[0,8,-4]],['grazing',[-5,3,-6]]]){
  await page.evaluate(pos=>{camera.fov=35;camera.updateProjectionMatrix();camera.position.set(...pos);controls.target.set(0,1.35,0);controls.update()},pos);
  await page.waitForTimeout(200);await page.screenshot({path:path.join(__dirname,'preview','shadow-'+(process.argv[2]||'after')+'-'+name+'.png')});
 }
 console.log(JSON.stringify({errors}));await browser.close();if(errors.length)process.exitCode=1;
})();
