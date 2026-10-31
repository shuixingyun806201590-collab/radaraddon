const {chromium}=require('playwright');
const fs=require('fs'),path=require('path');
const {snapshot,unchanged,exportCurrent}=require('./source_hashes.cjs');
const url=process.env.PREVIEW_URL||'http://localhost:8796/art/campaign_nodes/preview/';
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||'/usr/bin/chromium',headless:true,args:['--no-sandbox']});
  const page=await browser.newPage({viewport:{width:1280,height:800},deviceScaleFactor:1});
  const sourceHashes=snapshot(),errors=[];if(exportCurrent(sourceHashes).length)throw Error('Re-export layouts from current production inputs: '+exportCurrent(sourceHashes).join(', '));page.on('pageerror',e=>errors.push(e.message));page.on('response',r=>{if(r.status()>=400)errors.push(r.status()+' '+r.url())});
  await page.goto(url);await page.waitForFunction(()=>window.ready,{},{timeout:120000});
  if(!(await page.evaluate(()=>window.stats().resource)).startsWith('clusters/'))throw Error('Waiting for production cluster resources/layout export.');
  const dir=path.join(__dirname,'frames');fs.mkdirSync(dir,{recursive:true});for(const name of fs.readdirSync(dir))if(/^\d{4}\.png$/.test(name))fs.unlinkSync(path.join(dir,name));let frame=0;
  for(const[id,mode]of [['DEPOT_0','hero'],['DEPOT_0','street'],['DEPOT_1','hero'],['DEPOT_1','street'],['PAC_0','site'],['STRIKE_0','hero']]){
    await page.evaluate(id=>select(id),id);await page.evaluate(mode=>view(mode),mode);if(await page.evaluate(()=>window.stats().nonFiniteTransforms))throw Error('Non-finite model transform in '+id);
    for(let i=0;i<24;i++){
      if(mode==='hero')await page.evaluate(a=>orbitOffset(a),-.1+i*.009);
      await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))));
      await page.screenshot({path:path.join(dir,String(frame++).padStart(4,'0')+'.png'),timeout:120000});
    }
    console.log(id,mode,frame);
  }
  await browser.close();
  if(!unchanged(sourceHashes))errors.push('Production inputs changed while recording video.');
  const reportPath=path.join(__dirname,'validation.json'),report=JSON.parse(fs.readFileSync(reportPath,'utf8'));
  if(!unchanged(report.sourceHashes,sourceHashes))errors.push('Video input hashes differ from final screenshots.');
  report.video={frames:frame,sourceHashes,errors};fs.writeFileSync(reportPath,JSON.stringify(report,null,2));
  if(errors.length)throw Error(errors.join('\n'));
})().catch(e=>{console.error(e);process.exit(1)});
