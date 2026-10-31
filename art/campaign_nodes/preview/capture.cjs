const {chromium}=require('playwright');
const fs=require('fs'),path=require('path'),crypto=require('crypto');
const resourceDir=path.resolve(__dirname,'../../../src/main/resources/data/radaraddon/campaign_structures');
const resourceHashes=()=>Object.fromEntries(fs.readdirSync(resourceDir).filter(n=>n.startsWith('compound_')&&n.endsWith('.json')).sort().map(n=>[n,crypto.createHash('sha256').update(fs.readFileSync(path.join(resourceDir,n))).digest('hex')]));
const url=process.env.PREVIEW_URL||'http://localhost:8796/art/campaign_nodes/preview/';
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||'/usr/bin/chromium',headless:true,args:['--no-sandbox']});
  const page=await browser.newPage({viewport:{width:1600,height:1000},deviceScaleFactor:1});
  const errors=[],stats=[],sourceHashes=resourceHashes();
  page.on('pageerror',e=>errors.push(e.message));
  page.on('response',r=>{if(r.status()>=400)errors.push(r.status()+' '+r.url())});
  await page.goto(url);
  await page.waitForFunction(()=>window.ready,{},{timeout:120000});
  if(!(await page.evaluate(()=>window.stats().resource)).startsWith('compound_'))throw Error('Waiting for production compound resources/layout export.');
  const screenshot=async name=>{await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))));await page.screenshot({path:path.join(__dirname,name+'.png'),timeout:120000})};
  for(const type of ['PAC','DEPOT','STRIKE','RADAR','COASTAL']){
    const id=type+'_0';await page.evaluate(id=>select(id),id);await page.evaluate(()=>view('hero'));
    await screenshot(id.toLowerCase());stats.push(await page.evaluate(()=>window.stats()));
    if(type==='PAC'){await page.evaluate(()=>view('site'));await screenshot('pac_context');}
    if(type==='DEPOT'){await page.evaluate(()=>view('street'));await screenshot('depot_street');}
  }
  if(process.argv.includes('--all'))for(const type of ['PAC','DEPOT','STRIKE','RADAR','COASTAL'])for(const v of [1,2]){
    await page.evaluate(id=>select(id),type+'_'+v);
    await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))));
    stats.push(await page.evaluate(()=>window.stats()));
  }
  if(JSON.stringify(sourceHashes)!==JSON.stringify(resourceHashes()))errors.push('Resource files changed during capture; run capture again.');
  fs.writeFileSync(path.join(__dirname,'validation.json'),JSON.stringify({errors,stats,sourceHashes,scope:'Exact compound block JSON and production placement; vanilla assets extracted locally; terrain/roads are a scene, not Minecraft execution'},null,2));
  console.log(JSON.stringify({errors,stats}));await browser.close();
  if(errors.length||stats.some(s=>s.textureFallback||!s.resource.startsWith('compound_')))process.exit(1);
})().catch(e=>{console.error(e);process.exit(1)});
