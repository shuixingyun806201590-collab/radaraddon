import * as THREE from 'three';
import {OrbitControls} from './viewer/OrbitControls.js';
import {GLTFLoader} from './viewer/GLTFLoader.js';

const $ = id => document.getElementById(id);
const scene = new THREE.Scene();
scene.background = new THREE.Color('#111b23');
const renderer = new THREE.WebGLRenderer({antialias:true, preserveDrawingBuffer:true});
renderer.setPixelRatio(Math.min(devicePixelRatio, 2));
renderer.toneMapping = THREE.ACESFilmicToneMapping;
renderer.toneMappingExposure = 1.05;
$('stage').append(renderer.domElement);
const camera = new THREE.PerspectiveCamera(32, 1, .01, 100);
const controls = new OrbitControls(camera, renderer.domElement);
controls.enableDamping = true;
controls.minDistance = 2;
controls.maxDistance = 28;
scene.add(new THREE.HemisphereLight(0xe5eef2, 0x40515b, 2.2));
for (const [position, color, intensity] of [[[-5,8,-5],0xfff3df,2.5],[[5,4,4],0x9ec7e2,1.6]]) {
  const light = new THREE.DirectionalLight(color, intensity);
  light.position.set(...position);
  scene.add(light);
}
const grid = new THREE.GridHelper(20, 40, 0x4d646c, 0x24343f);
grid.position.y = -.008;
scene.add(grid);
const models = {};
const config = {
  searam: {file:'searam.glb', label:'SeaRAM 海拉姆', badge:'海拉姆 · 4 / 3 / 4 发射阵列', description:'沿用面包近防炮的底座、支架与方形雷达，替换为 11 单元发射器。可独立检查水平转向和发射器俯仰。'},
  source: {file:'source_ciws.glb', label:'面包原近防炮', badge:'面包军火库 · 原近防炮对照', description:'当前模组中使用的原近防炮模型。保持原尺寸、骨骼和贴图，用于对比底座、雷达与整体比例。'}
};
let mode = 'searam', yawDegrees = 0, pitchDegrees = 0, view = 'hero';
let rig, referenceBounds;
const zeroYaw = new THREE.Quaternion(), zeroPitch = new THREE.Quaternion();
const worldUp = new THREE.Vector3(0,1,0), pitchAxis = new THREE.Vector3(1,0,0);

function resize() {
  const bounds = $('stage').getBoundingClientRect();
  renderer.setSize(bounds.width, bounds.height);
  camera.aspect = bounds.width / bounds.height;
  camera.updateProjectionMatrix();
  if (window.searamReady) focus(view);
}
addEventListener('resize', resize);
resize();

function render() {
  scene.updateMatrixWorld(true);
  renderer.render(scene, camera);
}

function focus(next = view) {
  if (!models[mode] || !rig) return;
  view = next;
  const bounds = referenceBounds || new THREE.Box3().setFromObject(models[mode]);
  const center = bounds.getCenter(new THREE.Vector3());
  const radius = bounds.getSize(new THREE.Vector3()).length() / 2;
  const fov = THREE.MathUtils.degToRad(camera.fov / 2);
  const effectiveFov = Math.atan(Math.tan(fov) * Math.min(1, camera.aspect));
  const distance = radius / Math.sin(effectiveFov) * 1.08;
  controls.maxDistance = Math.max(28, distance * 2);
  const direction = {
    front:new THREE.Vector3(0,.03,-1), side:new THREE.Vector3(1,.03,0),
    rear:new THREE.Vector3(0,.03,1), hero:new THREE.Vector3(1,.48,-1.35)
  }[view];
  camera.position.copy(center).add(direction.normalize().multiplyScalar(distance));
  controls.target.copy(center);
  controls.update();
  for (const name of ['front','side','rear','hero']) $(name).classList.toggle('active', name === view);
  render();
}

function setPose(yaw = yawDegrees, pitch = pitchDegrees) {
  yawDegrees = THREE.MathUtils.clamp(Number(yaw), -180, 180);
  pitchDegrees = THREE.MathUtils.clamp(Number(pitch), 0, 60);
  $('yaw').value = yawDegrees; $('pitch').value = pitchDegrees;
  $('yawValue').textContent = `${yawDegrees}°`; $('pitchValue').textContent = `${pitchDegrees}°`;
  if (rig) {
    // Convert world-up into the yaw parent's space, allowing a GLB exporter to retain its coordinate-conversion root.
    scene.updateMatrixWorld(true);
    const parentRotation = rig.yaw.parent.getWorldQuaternion(new THREE.Quaternion());
    const localUp = worldUp.clone().applyQuaternion(parentRotation.invert());
    rig.yaw.quaternion.copy(new THREE.Quaternion().setFromAxisAngle(localUp, THREE.MathUtils.degToRad(yawDegrees))).multiply(zeroYaw);
    // The articulated launcher rotates about its own hinge X, from the exact stored rest quaternion on every update.
    rig.pitch.quaternion.copy(zeroPitch).multiply(new THREE.Quaternion().setFromAxisAngle(pitchAxis, THREE.MathUtils.degToRad(pitchDegrees)));
  }
  render();
}

function choose(next) {
  if (!models[next] || !rig) return;
  mode = next;
  for (const [name, model] of Object.entries(models)) model.visible = name === next;
  for (const button of document.querySelectorAll('[data-model]')) button.classList.toggle('active', button.dataset.model === next);
  $('description').textContent = config[next].description;
  $('modelName').textContent = config[next].label;
  $('slotCount').textContent = next === 'searam' ? `${rig.slots.length} 单元` : '原转管近防炮';
  $('modeBadge').textContent = config[next].badge;
  $('poseControls').disabled = next !== 'searam';
  $('poseHint').textContent = next === 'searam' ? '底座固定；上部水平转动。发射器独立俯仰，雷达保持直立。' : '原近防炮以初始姿态显示，切换海拉姆可检查独立俯仰。';
  focus();
}

function setWire(value) {
  $('wire').checked = Boolean(value);
  for (const model of Object.values(models)) model.traverse(node => {
    if (node.isMesh) for (const material of Array.isArray(node.material) ? node.material : [node.material]) material.wireframe = Boolean(value);
  });
  render();
}

for (const button of document.querySelectorAll('[data-model]')) button.onclick = () => choose(button.dataset.model);
for (const name of ['front','side','rear','hero']) $(name).onclick = () => focus(name);
$('yaw').oninput = () => setPose($('yaw').value, pitchDegrees);
$('pitch').oninput = () => setPose(yawDegrees, $('pitch').value);
$('reset').onclick = () => setPose(0,0);
$('wire').onchange = () => setWire($('wire').checked);
$('grid').onchange = () => { grid.visible = $('grid').checked; render(); };

const stateOf = node => ({
  name:node.name, parent:node.parent?.name,
  localPosition:node.position.toArray(), localQuaternion:node.quaternion.toArray(),
  position:node.getWorldPosition(new THREE.Vector3()).toArray(),
  quaternion:node.getWorldQuaternion(new THREE.Quaternion()).toArray()
});
window.reviewSnapshot = () => {
  scene.updateMatrixWorld(true);
  return {
    model:mode, yaw:yawDegrees, pitch:pitchDegrees,
    nodes:{base:stateOf(rig.base), yaw:stateOf(rig.yaw), radar:stateOf(rig.radar), pitch:stateOf(rig.pitch)},
    slots:rig.slots.map(stateOf), caps:rig.caps.map(stateOf),
    bounds:new THREE.Box3().setFromObject(models[mode]).getSize(new THREE.Vector3()).toArray(),
    wireframe:$('wire').checked, view
  };
};
window.reviewPose = (yaw, pitch) => { setPose(yaw,pitch); return window.reviewSnapshot(); };
window.reviewModel = name => { choose(name); return window.reviewSnapshot(); };
window.reviewView = name => { focus(name); return window.reviewSnapshot(); };
window.reviewMaterials = () => Object.fromEntries(Object.entries(models).map(([name, model]) => {
  const materials = new Map();
  model.traverse(node => {
    if (node.isMesh) for (const material of Array.isArray(node.material) ? node.material : [node.material]) {
      materials.set(material.uuid, {name:material.name, transparent:material.transparent, depthWrite:material.depthWrite, alphaTest:material.alphaTest});
    }
  });
  return [name, [...materials.values()]];
}));
window.reviewFraming = () => {
  const box = new THREE.Box3().setFromObject(models[mode]), corners = [];
  for (const x of [box.min.x,box.max.x]) for (const y of [box.min.y,box.max.y]) for (const z of [box.min.z,box.max.z]) {
    corners.push(new THREE.Vector3(x,y,z).project(camera).toArray());
  }
  return corners;
};

try {
  const loader = new GLTFLoader();
  await Promise.all(Object.entries(config).map(async ([key, item]) => {
    const gltf = await loader.loadAsync(item.file);
    models[key] = gltf.scene;
    gltf.scene.visible = false;
    scene.add(gltf.scene);
  }));
  const model = models.searam;
  rig = {base:model.getObjectByName('base'), yaw:model.getObjectByName('yaw'), radar:model.getObjectByName('radar'), pitch:model.getObjectByName('launcher_pitch'), slots:[], caps:[]};
  for (const key of ['base','yaw','radar','pitch']) if (!rig[key]) throw Error(`Missing articulated node: ${key}`);
  model.traverse(node => { if (/^slot_\d{2}$/.test(node.name)) rig.slots.push(node); if (/^cap_\d{2}$/.test(node.name)) rig.caps.push(node); });
  rig.slots.sort((a,b) => a.name.localeCompare(b.name)); rig.caps.sort((a,b) => a.name.localeCompare(b.name));
  if (rig.slots.length !== 11 || rig.caps.length !== 11) throw Error('Expected 11 independent slots and 11 caps');
  zeroYaw.copy(rig.yaw.quaternion); zeroPitch.copy(rig.pitch.quaternion);
  referenceBounds = new THREE.Box3().setFromObject(models.searam).union(new THREE.Box3().setFromObject(models.source));
  setPose(0,0); choose('searam');
  $('loading').remove();
  window.searamReady = true;
} catch (error) {
  $('loading').textContent = '模型未能载入';
  $('error').textContent = '请运行 python serve.py，通过本地网页打开预览。若仍失败，请检查两份 GLB 文件是否完整。';
  console.error(error);
}

function frame() { requestAnimationFrame(frame); controls.update(); renderer.render(scene,camera); }
requestAnimationFrame(frame);
