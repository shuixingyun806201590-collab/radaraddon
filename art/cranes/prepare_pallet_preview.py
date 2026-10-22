"""Pallet assembly viewer, using the same Java block renderer as the crane art."""
from pathlib import Path
p=Path(__file__).resolve().parent
old=(p/'preview/index.html').read_text(encoding='utf8')
css=old.split('<style>',1)[1].split('</style>',1)[0]
start='import * as T'+old.split('import * as T',1)[1].split('let pieces=',1)[0]
start=start.replace("'./vendor/","'../../preview/vendor/").replace('models.json?rev=1','models.json?rev=pallet-tiles-1')
merge=old.split('function mergeParts()',1)[1].split('function select(',1)[0]
view=old.split('function view(name)',1)[1].split("document.querySelector('#select').onchange",1)[0]
html='''<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>一格一块 · 拼接托板</title><style>'''+css+'''
#paint{display:grid;grid-template-columns:repeat(5,1fr);gap:4px;margin:8px 0}#paint button{height:30px;padding:0;font-size:10px}#paint button.on{background:#826046;color:#fff;border-color:#64492f}aside{padding:20px}.row button{font-size:12px;padding:7px}h1{font-size:25px}</style>
<aside><small>RADARADDON / MODULAR PALLETS</small><h1>一格一块 · 拼接托板</h1><p>原木、金属包边与钢格栅<br>每块 1×1 格 · 薄型托板</p>
<label>托板样式</label><select id="style"><option value="pallet_wood">原木托板</option><option value="pallet_reinforced" selected>金属包边木托板</option><option value="pallet_grating">钢格栅托板</option></select>
<label>快速拼接</label><div class="row"><button data-layout="single">单块</button><button data-layout="strip">长条</button><button data-layout="platform">2×3</button></div><div class="row"><button data-layout="corner">L 形</button><button data-layout="tee">T 形</button><button data-layout="ring">回形</button></div>
<label>点击格子，添加或移除一块</label><div id="paint"></div>
<div class="row"><button data-view="hero">整体</button><button data-view="top">俯视</button><button data-view="bottom">底部</button></div>
<label><input id="rotate" type="checkbox"> 缓慢旋转</label><p id="desc"></p><p>相邻边自动接合，只在外沿保留收边。删掉一块后，缺口重新补上外沿。</p></aside>
<div id="tag">载入中</div><footer>美术拼接预览 · 游戏中的放置与邻接更新尚未接入</footer>
<script type="importmap">{"imports":{"three":"../../preview/vendor/three.module.js"}}</script><script type="module">'''+start+'''
let pieces=[],current,bounds;let cells=new Set();let chosen='pallet_reinforced';
const dirs=[[0,-1,1],[1,0,2],[0,1,4],[-1,0,8]];
const layouts={single:[[0,0]],strip:[[0,-1],[0,0],[0,1]],platform:[[0,-1],[1,-1],[0,0],[1,0],[0,1],[1,1]],corner:[[0,-1],[0,0],[0,1],[1,1]],tee:[[-1,-1],[0,-1],[1,-1],[0,0],[0,1]],ring:[[-1,-1],[0,-1],[1,-1],[-1,0],[1,0],[-1,1],[0,1],[1,1]]};
function mergeParts()'''+merge+'''
function rebuild(){
 if(current){scene.remove(current);current.traverse(n=>n.geometry?.dispose())}
 pieces=[];const masks={};for(const key of cells){const [x,z]=key.split(',').map(Number);let mask=0;
   for(const[dx,dz,bit]of dirs)if(cells.has(`${x+dx},${z+dz}`))mask|=bit;
   masks[key]=mask;const part=block(chosen+'_'+String(mask).padStart(2,'0'));part.position.set(x,.53,z);pieces.push(part);
 }
 current=mergeParts();scene.add(current);bounds=cells.size?new T.Box3().setFromObject(current):new T.Box3(new T.Vector3(-.5,0,-.5),new T.Vector3(.5,.4,.5));
 const c=bounds.getCenter(new T.Vector3()),size=bounds.getSize(new T.Vector3()),span=Math.max(size.x,size.z,1),extent=span*.9+1;
 sun.position.copy(c).add(new T.Vector3(1,1.8,-1).normalize().multiplyScalar(10));sun.target.position.copy(c);sun.target.updateMatrixWorld(true);
 Object.assign(sun.shadow.camera,{left:-extent,right:extent,top:extent,bottom:-extent,near:.1,far:35});sun.shadow.camera.updateProjectionMatrix();sun.shadow.normalBias=.004;
 const label=document.querySelector('#style').selectedOptions[0].textContent;document.querySelector('#tag').textContent=label+' / '+cells.size+' 块';
 document.querySelector('#desc').textContent=cells.size?`${cells.size} 块托板 · 共用平整上表面 · 高 6/16 格`:'点击上方格子添加第一块托板。';
 document.querySelectorAll('#paint button').forEach(b=>{b.classList.toggle('on',cells.has(b.dataset.cell));b.textContent=cells.has(b.dataset.cell)?'■':'＋'});
 view('hero');Object.assign(window,{ready:true,current,masks,cells:[...cells],chosen});
}
function setLayout(name){cells=new Set((layouts[name]||layouts.platform).map(c=>c.join(',')));rebuild()}
function setStyle(style){chosen=style;document.querySelector('#style').value=style;rebuild()}
function toggleCell(key){cells.has(key)?cells.delete(key):cells.add(key);rebuild()}
function view(name)'''+view+'''
for(let z=-2;z<=2;z++)for(let x=-2;x<=2;x++){const b=document.createElement('button');b.dataset.cell=`${x},${z}`;b.setAttribute('aria-label',`托板格 ${x},${z}`);b.onclick=()=>toggleCell(b.dataset.cell);document.querySelector('#paint').append(b)}
document.querySelector('#style').onchange=e=>setStyle(e.target.value);document.querySelectorAll('[data-layout]').forEach(b=>b.onclick=()=>setLayout(b.dataset.layout));document.querySelectorAll('[data-view]').forEach(b=>b.onclick=()=>view(b.dataset.view));document.querySelector('#rotate').onchange=e=>controls.autoRotate=e.target.checked;
onresize=()=>{renderer.setSize(innerWidth,innerHeight);renderer.setViewport(310,0,innerWidth-310,innerHeight);camera.aspect=(innerWidth-310)/innerHeight;camera.updateProjectionMatrix()};
function draw(){requestAnimationFrame(draw);controls.update();renderer.render(scene,camera)}draw();Object.assign(window,{setLayout,setStyle,toggleCell,view});const q=new URLSearchParams(location.search);chosen=q.get('style')||chosen;document.querySelector('#style').value=chosen;setLayout(q.get('layout')||'platform');
</script></html>'''
(p/'pallets/preview/index.html').write_text(html,encoding='utf8')
