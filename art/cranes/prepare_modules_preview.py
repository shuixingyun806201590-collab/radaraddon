"""Build the individual-block viewer using the kit's Java-JSON renderer."""
from pathlib import Path
p=Path(__file__).resolve().parent
old=(p/'preview/index.html').read_text(encoding='utf8')
css=old.split('<style>',1)[1].split('</style>',1)[0]
start=old.split("import * as T",1)[1].split('let pieces=',1)[0]
start='import * as T'+start
start=start.replace("'./vendor/","'../../preview/vendor/")
start=start.replace(" for(const[ref,gs]of Object.entries(batches))", """
 for(const face of (spec.mesh_surfaces||[])){
   const pos=[],uv=[];for(const i of [0,1,2,0,2,3]){pos.push(...face.vertices[i].map(v=>v/16-.5));uv.push(face.uv[i][0]/16,1-face.uv[i][1]/16)}
   const g=new T.BufferGeometry();g.setAttribute('position',new T.Float32BufferAttribute(pos,3));g.setAttribute('uv',new T.Float32BufferAttribute(uv,2));g.computeVertexNormals();
   (batches[spec.textures[face.texture.slice(1)]]??=[]).push(g);
 }
 for(const[ref,gs]of Object.entries(batches))""")
start=start.replace('models.json?rev=1','models.json?rev=flat-slope-6')
start=start.replace("+'.png'","+'.png?rev=flat-slope-6'")
merge=old.split('function mergeParts()',1)[1].split('function select(',1)[0]
view=old.split('function view(name)',1)[1].split("document.querySelector('#select').onchange",1)[0]
html='''<!doctype html><html lang="zh-CN"><meta charset="utf-8"><title>起重模块 · 三个独立方块</title><style>'''+css+'''</style>
<aside><small>RADARADDON / MODULAR LIFT</small><h1>三个独立部件</h1><p>双钢轨 · 走行轮组 · 电机<br>16px 像素贴图 / 棕色外壳 · 灰色金属</p>
<label>查看单件</label><select id="select"><option value="crane_track_1">轨道 · 双工字钢＋木梁 · 1 格</option><option value="crane_bogie">走行轮组 · 配轨后总高 2 格</option><option value="crane_motor">电机 · 独立驱动</option></select>
<div class="row"><button data-view="hero">整体</button><button data-view="front">正面</button><button data-view="back">背面</button></div><div class="row"><button data-view="top">上方</button><button data-view="bottom">下方</button></div>
<label><input id="inverted" type="checkbox"> 翻转安装方向</label>
<label><input id="bounds" type="checkbox"> 显示中心块与碰撞范围</label><label><input id="fitrail" type="checkbox"> 查看轮组与轨道配合</label><label><input id="rotate" type="checkbox"> 缓慢旋转</label><p id="desc"></p><p id="count"></p><p>拖动旋转 · 滚轮缩放<br>细节为模型自身的钢梁、滚轮和接口。</p></aside>
<div id="tag">载入中</div><footer>美术模型与安装方向预览 · 尚未接入游戏放置与驱动逻辑</footer>
<script type="importmap">{"imports":{"three":"../../preview/vendor/three.module.js"}}</script><script type="module">'''+start+'''
let current,bounds,selected='crane_track_1',pieces=[];
function mergeParts()'''+merge+'''
const descriptions={crane_track_1:'两根薄型工字钢配木枕梁，占地一格，实物仅 6/16 格高；支持连续铺设和倒装。',crane_bogie:'六轮三轴走行架，梯形承载台与收坡底架。支柱位于车轮内侧，避开轮面；配轨后总尺寸宽 1 × 高 2 × 长 3。中心块位于上层中间；青色框为上层 1 × 3 × 1 碰撞范围，金色框为中心块。下层轮组仅作为外观。',crane_motor:'独立齿轮电机：散热筋、接线盒、风罩和前方输出轴。通过输出接口连接后续驱动系统。'};
function select(id){
 if(!data[id])id='crane_track_1';
 if(current){scene.remove(current);current.traverse(n=>n.geometry?.dispose())}
 selected=id;const part=new T.Group();part.add(block(id));
 if(id==='crane_bogie' && document.querySelector('#fitrail').checked){for(const z of [-1,0,1]){const rail=block('crane_track_1');rail.position.set(0,-1,z);part.add(rail)}}
 if(document.querySelector('#inverted').checked)part.rotation.x=Math.PI;
 pieces=[part];current=mergeParts();const bb=new T.Box3().setFromObject(current);current.position.y=-bb.min.y+.05;scene.add(current);
 bounds=new T.Box3().setFromObject(current);const c=bounds.getCenter(new T.Vector3()),s=bounds.getSize(new T.Vector3()),span=Math.max(s.x,s.y,s.z),extent=span*.8+1;
 sun.position.copy(c).add(new T.Vector3(1,1.8,-1).normalize().multiplyScalar(8));sun.target.position.copy(c);sun.target.updateMatrixWorld(true);
 Object.assign(sun.shadow.camera,{left:-extent,right:extent,top:extent,bottom:-extent,near:.1,far:30});sun.shadow.camera.updateProjectionMatrix();sun.shadow.normalBias=.006;
 document.querySelector('#select').value=id;document.querySelector('#tag').textContent=document.querySelector('#select').selectedOptions[0].textContent+(document.querySelector('#inverted').checked?' / 倒装':'');
 document.querySelector('#desc').textContent=descriptions[id];document.querySelector('#count').textContent=`${data[id].mesh_surfaces ? "六轮 · 连续平整斜面" : "原绘不透明贴图"} · 棕灰像素风格`;
 if(id==='crane_bogie' && document.querySelector('#bounds').checked){
   const overlay=new T.Group();
   for(const [sz,color]of [[[1,1,3],0x28cee3],[[1.015,1.015,1.015],0xffbf42]]){const edges=new T.EdgesGeometry(new T.BoxGeometry(...sz));const lines=new T.LineSegments(edges,new T.LineBasicMaterial({color,depthTest:false,transparent:true,opacity:.95}));lines.renderOrder=9;overlay.add(lines)}
   overlay.rotation.copy(part.rotation);current.add(overlay);
 }
 view('hero');Object.assign(window,{current,selected,ready:true});
}
function view(name)'''+view+'''
document.querySelector('#select').onchange=e=>select(e.target.value);document.querySelector('#inverted').onchange=()=>select(selected);document.querySelector('#bounds').onchange=()=>select(selected);document.querySelector('#fitrail').onchange=()=>select(selected);document.querySelectorAll('[data-view]').forEach(b=>b.onclick=()=>view(b.dataset.view));document.querySelector('#rotate').onchange=e=>controls.autoRotate=e.target.checked;
onresize=()=>{renderer.setSize(innerWidth,innerHeight);renderer.setViewport(310,0,innerWidth-310,innerHeight);camera.aspect=(innerWidth-310)/innerHeight;camera.updateProjectionMatrix()};
function draw(){requestAnimationFrame(draw);controls.update();renderer.render(scene,camera)}draw();Object.assign(window,{select,view,T,scene});const q=new URLSearchParams(location.search);document.querySelector('#inverted').checked=q.get('inverted')==='1';document.querySelector('#bounds').checked=q.get('bounds')==='1';document.querySelector('#fitrail').checked=q.get('fitrail')==='1';select(q.get('model')||'crane_track_1');if(q.has('view'))view(q.get('view'));
</script></html>'''
(p/'modules/preview/index.html').write_text(html,encoding='utf8')
