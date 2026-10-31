const {chromium}=require('playwright');
const fs=require('fs'),path=require('path');
const {snapshot,unchanged,exportCurrent}=require('./source_hashes.cjs');
const url=process.env.PREVIEW_URL||'http://localhost:8796/art/campaign_nodes/preview/';
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||'/usr/bin/chromium',headless:true,args:['--no-sandbox']});
  const page=await browser.newPage({viewport:{width:1600,height:1000},deviceScaleFactor:1});
  const errors=[],stats=[],sourceHashes=snapshot();if(exportCurrent(sourceHashes).length)throw Error('Re-export layouts from current production inputs: '+exportCurrent(sourceHashes).join(', '));
  page.on('pageerror',e=>errors.push(e.message));
  page.on('response',r=>{if(r.status()>=400)errors.push(r.status()+' '+r.url())});
  await page.goto(url);await page.waitForFunction(()=>window.ready,{},{timeout:120000});
  if(!(await page.evaluate(()=>window.stats().resource)).startsWith('clusters/'))throw Error('Waiting for production cluster resources/layout export.');
  const shot=async(id,mode,name)=>{await page.evaluate(id=>select(id),id);await page.evaluate(mode=>view(mode),mode);await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))));await page.screenshot({path:path.join(__dirname,name+'.png'),timeout:120000});return await page.evaluate(()=>window.stats())};
  if(process.argv.includes('--first')){
    stats.push(await shot('DEPOT_0','hero','depot_0'));stats.push(await shot('DEPOT_1','hero','depot_1'));
    fs.writeFileSync('/tmp/campaign-r4-first-review.json',JSON.stringify({images:['art/campaign_nodes/preview/depot_0.png','art/campaign_nodes/preview/depot_1.png'],stats,errors,sourceHashes,sourceUnchanged:unchanged(sourceHashes)},null,2));
    console.log(JSON.stringify({stats,errors}));await browser.close();if(errors.length)process.exit(1);return;
  }
  for(const type of ['PAC','DEPOT','STRIKE','RADAR','COASTAL']){
    const id=type+'_0';stats.push(await shot(id,'hero',id.toLowerCase()));
    if(type==='PAC'){await shot(id,'site','pac_context');await shot(id,'fortification','fortification_close')}
    if(type==='DEPOT'){await shot(id,'street','depot_street');stats.push(await shot('DEPOT_1','hero','depot_1'));await shot('DEPOT_1','street','depot_variant_detail')}
  }
  if(process.argv.includes('--all'))for(const type of ['PAC','DEPOT','STRIKE','RADAR','COASTAL'])for(const v of [1,2]){
    if(type==='DEPOT'&&v===1)continue;
    await page.evaluate(id=>select(id),type+'_'+v);await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))));stats.push(await page.evaluate(()=>window.stats()));
  }
  const a=stats.find(s=>s.plan==='DEPOT_0'),b=stats.find(s=>s.plan==='DEPOT_1');
  if(a.buildingCount===b.buildingCount||a.groups===b.groups||JSON.stringify(a.buildingIds)===JSON.stringify(b.buildingIds))errors.push('Depot comparison must differ in building count, group count and actual module selection.');
  if(!unchanged(sourceHashes))errors.push('Production inputs changed during capture; run capture again after freeze.');
  fs.writeFileSync(path.join(__dirname,'validation.json'),JSON.stringify({errors,stats,sourceHashes,scope:'Actual cluster resources, CampaignVillages placement/path journals, unchanged R3 battery and RoadPlanner fixture; vanilla assets extracted locally; not Minecraft execution'},null,2));
  console.log(JSON.stringify({errors,stats}));await browser.close();
  if(errors.length||stats.some(s=>s.textureFallback||s.nonFiniteTransforms!==0||s.terrainProtectionMismatches!==0||s.roadPlannerVersion!==7||!s.resource.startsWith('clusters/')||!s.branchBlocks))process.exit(1);
})().catch(e=>{console.error(e);process.exit(1)});
