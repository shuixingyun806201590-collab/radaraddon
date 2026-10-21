const fs=require('fs');const {chromium}=require('C:/Users/3k9s/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
(async()=>{const b=await chromium.launch({headless:true,executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',args:['--enable-webgl','--use-angle=swiftshader','--enable-unsafe-swiftshader']});try{
const p=await b.newPage({viewport:{width:1550,height:1050}}),errors=[];p.on('pageerror',e=>errors.push(String(e)));
await p.goto('http://127.0.0.1:8783/modules/preview/?model=crane_bogie&bounds=1&fitrail=1&rev=six-wheel-trapezoid-5');await p.waitForFunction(()=>window.ready);
await p.screenshot({path:'D:/5-tor-reference/art/cranes/modules/preview/bogie-mount-bounds.png'});
await p.locator('#inverted').check();await p.screenshot({path:'D:/5-tor-reference/art/cranes/modules/preview/bogie-inverted-fit.png'});
await p.locator('#bounds').uncheck();await p.locator('#inverted').uncheck();await p.screenshot({path:'D:/5-tor-reference/art/cranes/modules/preview/bogie-on-track.png'});
fs.writeFileSync('D:/5-tor-reference/art/cranes/modules/preview/fit-browser-check.json',JSON.stringify({errors,selected:await p.evaluate(()=>window.selected)},null,2));console.log(JSON.stringify({errors}));
}finally{await b.close()}})().catch(e=>{console.error(e);process.exitCode=1});
