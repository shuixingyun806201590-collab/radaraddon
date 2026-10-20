const fs=require('fs');const {chromium}=require('C:/Users/3k9s/.cache/codex-runtimes/codex-primary-runtime/dependencies/node/node_modules/playwright');
(async()=>{const b=await chromium.launch({headless:true,executablePath:'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',args:['--enable-webgl','--use-angle=swiftshader','--enable-unsafe-swiftshader']});try{
const p=await b.newPage(),errors=[],reports=[];p.on('pageerror',e=>errors.push(String(e)));
await p.goto('https://web.blockbench.net/',{waitUntil:'domcontentloaded',timeout:30000});
await p.waitForFunction(()=>typeof Codecs!=='undefined'&&Codecs.project,{timeout:30000});
for(const name of ['tor_wreck','gepard_wreck','t72_cookoff','t72_wreck']){
const data=JSON.parse(fs.readFileSync('D:/5-tor-reference/art/wrecks/models/'+name+'/model.bbmodel','utf8'));
reports.push(await p.evaluate(({data,name})=>{Codecs.project.load(data,{name:name+'.bbmodel',path:name+'.bbmodel'});return{name,format:Format.id,elements:Outliner.elements.length,groups:Group.all.length,animations:Animation.all.map(a=>a.name),textures:Texture.all.length}},{data,name}));
}
const result={reports,errors};fs.writeFileSync('D:/5-tor-reference/art/wrecks/preview/blockbench-check.json',JSON.stringify(result,null,2));console.log(JSON.stringify(result));
}finally{await b.close()}})().catch(e=>{console.error(e);process.exitCode=1});
