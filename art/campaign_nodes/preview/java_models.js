import * as T from 'three';
import {mergeGeometries} from '../../fab_glide_kit/preview/vendor/BufferGeometryUtils.js';

// Read the actual declarative ModelPart definitions used by the game. No replacement weapon artwork.
const cache=new Map();
const number=s=>{if(!/^[+\-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+\-]?\d+)?[fFdD]?$/.test(s.trim()))throw Error('Nonliteral ModelPart value: '+s);return Number(s.trim().replace(/[fFdD]$/,''))};
const numbers=s=>s.split(',').map(number);
const corners=[[0,0,0],[1,0,0],[1,1,0],[0,1,0],[0,0,1],[1,0,1],[1,1,1],[0,1,1]];
const polygonIndices={down:[5,4,0,1],up:[2,3,7,6],west:[0,4,7,3],north:[1,0,3,2],east:[5,1,2,6],south:[4,5,6,7]};
function cubeGeometry(box,u,v,tw,th,mirror=false){
  const [x,y,z,dx,dy,dz,grow]=box;
  const lo=[x-grow,y-grow,z-grow],hi=[x+dx+grow,y+dy+grow,z+dz+grow];
  if(mirror)[lo[0],hi[0]]=[hi[0],lo[0]];
  const vertices=corners.map(c=>c.map((a,i)=>(a?hi[i]:lo[i])/16));
  const u0=u,u1=u+dz,u2=u+dz+dx,u3=u+dz+dx+dx,u4=u+dz+dx+dz,u5=u+dz+dx+dz+dx;
  const v0=v,v1=v+dz,v2=v+dz+dy;
  const rects={down:[u1,v0,u2,v1],up:[u2,v1,u3,v0],west:[u0,v1,u1,v2],north:[u1,v1,u2,v2],east:[u2,v1,u4,v2],south:[u4,v1,u5,v2]};
  const positions=[],uv=[];
  for(const[face,indices]of Object.entries(polygonIndices)){
    const[a,b,c,d]=rects[face],coords=[[c/tw,1-b/th],[a/tw,1-b/th],[a/tw,1-d/th],[c/tw,1-d/th]];
    const order=mirror?[3,2,1,3,1,0]:[0,1,2,0,2,3];
    for(const i of order){positions.push(...vertices[indices[i]]);uv.push(...coords[i])}
  }
  const geometry=new T.BufferGeometry();geometry.setAttribute('position',new T.Float32BufferAttribute(positions,3));geometry.setAttribute('uv',new T.Float32BufferAttribute(uv,2));geometry.computeVertexNormals();return geometry;
}
async function parseModel(sourcePath,texturePath,prepare){
  const response=await fetch('../../../'+sourcePath);if(!response.ok)throw Error('Model source unavailable: '+sourcePath);
  const text=await response.text(),start=text.indexOf('createBodyLayer()'),end=text.indexOf('return LayerDefinition.create',start),body=text.slice(start,end);
  const dimensions=/return LayerDefinition\.create\([^,]+,\s*(\d+),\s*(\d+)\)/.exec(text);if(!dimensions)throw Error('Model texture size unavailable: '+sourcePath);
  const tw=Number(dimensions[1]),th=Number(dimensions[2]);
  const texture=await new T.TextureLoader().loadAsync('../../../src/main/resources/assets/radaraddon/textures/'+texturePath+'.png');texture.magFilter=T.NearestFilter;texture.minFilter=T.NearestMipmapNearestFilter;texture.colorSpace=T.SRGBColorSpace;
  const material=new T.MeshStandardMaterial({map:texture,side:T.DoubleSide,alphaTest:.5,roughness:1});
  const root=new T.Group(),variables=new Map(),named=new Map();
  for(const m of body.matchAll(/PartDefinition\s+(\w+)\s*=\s*\w+\.getRoot\(\)\s*;/g))variables.set(m[1],root);
  let nodeCount=0,cubeCount=0;
  const nodes=/(?:(?:PartDefinition)\s+(\w+)\s*=\s*)?([\w.()]+)\.addOrReplaceChild\(\s*"([^"]+)"\s*,\s*(CubeListBuilder\.create\(\)[\s\S]*?)\s*,\s*PartPose\.(ZERO|offsetAndRotation|offset)(?:\(([^)]*)\))?\s*\);/g;
  for(const match of body.matchAll(nodes)){
    const[,variable,parentName,name,builder,poseType,poseArgs]=match;
    const parent=variables.get(parentName)||(parentName.endsWith('.getRoot()')?root:null);if(!parent)throw Error('Unknown model parent '+parentName+' in '+sourcePath);
    const part=new T.Group();part.name=name;parent.add(part);named.set(name,part);if(variable)variables.set(variable,part);nodeCount++;
    if(poseType!=='ZERO'){const values=numbers(poseArgs);part.position.set(...values.slice(0,3).map(v=>v/16));if(poseType==='offsetAndRotation')part.rotation.set(values[3],values[4],values[5],'ZYX')}
    const cubePattern=/\.texOffs\(\s*([^,]+),\s*([^)]*)\)\s*(\.mirror\([^)]*\))?\s*\.addBox\(([^)]+?),\s*new CubeDeformation\(([^)]*)\)\)/g;
    let local=0;
    for(const cube of builder.matchAll(cubePattern)){
      const values=numbers(cube[4]);if(values.length!==6)throw Error('Unsupported cube arity in '+sourcePath);
      const mesh=new T.Mesh(cubeGeometry([...values,number(cube[5])],number(cube[1]),number(cube[2]),tw,th,Boolean(cube[3]&&!cube[3].includes('false'))),material);part.add(mesh);local++;cubeCount++;
    }
    if(local!==(builder.match(/\.addBox\(/g)||[]).length)throw Error('Incomplete cube extraction: '+sourcePath+'/'+name);
  }
  if(nodeCount!==(body.match(/\.addOrReplaceChild\(/g)||[]).length)throw Error('Incomplete model hierarchy: '+sourcePath);
  if(!cubeCount)throw Error('Empty model: '+sourcePath);
  if(prepare)prepare(root,named);
  root.updateMatrixWorld(true);const geometries=[];root.traverse(n=>{if(n.isMesh)geometries.push(n.geometry.clone().applyMatrix4(n.matrixWorld))});
  const mesh=new T.Mesh(mergeGeometries(geometries),material);mesh.castShadow=true;mesh.receiveShadow=true;mesh.userData={source:sourcePath,parts:nodeCount,cubes:cubeCount};return mesh;
}
export async function ciwsModel(){
  const key='ciws';if(!cache.has(key))cache.set(key,parseModel('src/main/java/com/yourname/radaraddon/client/model/CiwsTurretModel.java','entities/jin_fang_pao_shi_ti_',root=>{root.position.set(0,1.501,0);root.scale.set(-1,-1,1)}));
  return(await cache.get(key)).clone();
}
export async function oniksModel(){
  const key='oniks';if(!cache.has(key))cache.set(key,parseModel('src/main/java/com/yourname/radaraddon/fleet/client/model/ModelP800TwinLauncher.java','fleet/oniks_twin',(root,named)=>{
    // FleetVisualFit + FleetHousingPose + authoredLauncher + model.renderToBuffer, at NORTH.
    const fx=3/2.62,fy=10/9.526,fz=3/1.55;
    for(const[name,part]of named)if(name!=='mount_base'&&part.parent?.name==='twin_launcher')part.scale.z=fx/fz;
    root.scale.set(fx*1.6,-fy*1.6,fz*1.6);root.position.set(.5*(1-fx)+.5*fx-.5,4.9*fy,-1+.4*fz+.5*fz-.5);
  }));return(await cache.get(key)).clone();
}
