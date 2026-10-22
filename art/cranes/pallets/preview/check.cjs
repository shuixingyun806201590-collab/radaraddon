const fs=require('fs');const {chromium}=require('C:/Users/3k9s/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
(async()=>{const b=await chromium.launch({headless:true,executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',args:['--enable-webgl','--use-angle=swiftshader','--enable-unsafe-swiftshader']});try{
 const p=await b.newPage({viewport:{width:1550,height:1050}}),errors=[];p.on('pageerror',e=>errors.push(String(e)));p.on('response',r=>{if(r.status()>=400)errors.push(r.status()+' '+r.url())});
 await p.goto('http://127.0.0.1:8783/pallets/preview/');await p.waitForFunction(()=>window.ready);
 for(const style of ['pallet_wood','pallet_reinforced','pallet_grating']){
  await p.evaluate(style=>setStyle(style),style);
  for(const layout of ['single','platform','corner','ring']){await p.evaluate(l=>setLayout(l),layout);await p.screenshot({path:`D:/5-tor-reference/art/cranes/pallets/preview/${style}-${layout}.png`})}
 }
 await p.evaluate(()=>{setLayout('ring');toggleCell('0,0')});
 const filled=await p.evaluate(()=>({...window.masks}));
 if(filled['0,0']!==15||filled['0,-1']!==14||filled['-1,0']!==7)errors.push('Filled center neighbor masks incorrect');
 await p.getByRole('button',{name:'托板格 0,0',exact:true}).click();
 const opened=await p.evaluate(()=>({...window.masks}));
 if('0,0' in opened||opened['0,-1']!==10||opened['-1,0']!==5)errors.push('Removed center did not restore borders');
 await p.evaluate(()=>{setLayout('single');toggleCell('0,0')});
 if(await p.evaluate(()=>window.cells.length)!==0)errors.push('Empty layout failed');
 fs.writeFileSync('D:/5-tor-reference/art/cranes/pallets/preview/browser-check.json',JSON.stringify({errors,filled,opened,emptyLayout:true},null,2));console.log(JSON.stringify({errors}));if(errors.length)process.exitCode=1;
}finally{await b.close()}})().catch(e=>{console.error(e);process.exitCode=1});
