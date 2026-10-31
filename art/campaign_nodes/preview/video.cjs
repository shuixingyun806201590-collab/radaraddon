const {chromium}=require('playwright');
const fs=require('fs'),path=require('path');
const url=process.env.PREVIEW_URL||'http://localhost:8796/art/campaign_nodes/preview/';
(async()=>{
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH||'/usr/bin/chromium',headless:true,args:['--no-sandbox']});
  const page=await browser.newPage({viewport:{width:1280,height:800},deviceScaleFactor:1});
  const errors=[];page.on('pageerror',e=>errors.push(e.message));
  await page.goto(url);await page.waitForFunction(()=>window.ready,{},{timeout:120000});
  if(!(await page.evaluate(()=>window.stats().resource)).startsWith('compound_'))throw Error('Waiting for production compound resources/layout export.');
  const dir=path.join(__dirname,'frames');fs.mkdirSync(dir,{recursive:true});let frame=0;
  for(const[id,mode]of [['PAC_0','hero'],['DEPOT_0','hero'],['DEPOT_0','street'],['STRIKE_1','hero'],['RADAR_2','hero'],['PAC_0','site']]){
    await page.evaluate(id=>select(id),id);await page.evaluate(mode=>view(mode),mode);
    for(let i=0;i<24;i++){
      if(mode==='hero')await page.evaluate(a=>orbitOffset(a),-.1+i*.009);
      await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))));
      await page.screenshot({path:path.join(dir,String(frame++).padStart(4,'0')+'.png'),timeout:120000});
    }
    console.log(id,mode,frame);
  }
  await browser.close();if(errors.length)throw Error(errors.join('\n'));
})().catch(e=>{console.error(e);process.exit(1)});
