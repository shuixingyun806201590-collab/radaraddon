// Procedural pixel textiles and hard-edged Minecraft meshes. No reference-image pixels are used.
// Run from the repository root with node tools/ai/soldier/wardrobe.cjs
'use strict'
const fs=require('fs'), zlib=require('zlib')
const root='src/main/resources/assets/radaraddon/'
const write=(path,obj)=>fs.writeFileSync(root+path,Buffer.isBuffer(obj)?obj:JSON.stringify(obj)+'\n')
const word=n=>{const b=Buffer.alloc(4);b.writeUInt32BE(n>>>0);return b}
function chunk(type,body){
  const data=Buffer.concat([Buffer.from(type),body])
  let crc=-1
  for(const x of data){crc^=x;for(let i=0;i<8;i++)crc=crc&1?(crc>>>1)^0xedb88320:crc>>>1}
  return Buffer.concat([word(body.length),data,word(~crc)])
}
function png(w,h,pixel){
  const bytes=Buffer.alloc(h*(3*w+1))
  for(let y=0;y<h;y++)for(let x=0;x<w;x++){
    const c=pixel(x,y)
    for(let k=0;k<3;k++)bytes[y*(3*w+1)+1+3*x+k]=Math.max(0,Math.min(255,Math.round(c[k])))
  }
  return Buffer.concat([Buffer.from('89504e470d0a1a0a','hex'),
    chunk('IHDR',Buffer.concat([word(w),word(h),Buffer.from([8,2,0,0,0])])),
    chunk('IDAT',zlib.deflateSync(bytes,{level:9})),chunk('IEND',Buffer.alloc(0))])
}
// MC material tiles. Each of the 32 design units is half a texture pixel.
// A sleeve has a 4x6 front, a chest has 8x12. Hardware uses deliberately flat swatches.
const designs=[
  ['grove','69734f 485438 303a29 989366 525d3f 8f8b63 444833'],
  ['march','757958 606948 454d37 94885e 5b5e42 988464 444a36'],
  ['frost','c6cdc6 9faeae 75878c e3e8e4 839494 c4cdc5 515f63'],
  ['ridge','716d4d 595738 3b4430 9e885c 52563c 847554 3a4532'],
  ['clay', 'b7a37a 988458 735f47 dac39a 8d7654 b49b6e 5a5144'],
  ['moss', '495744 344434 273426 747c53 414b32 7e8058 343b2e'],
  ['echo', '414949 303b3b 20282a 565f59 333b3c 6e766b 24292b'],
  ['dusk', '64674b 484e38 2f352b 938a60 6a5d44 99855f 3a4235'],
  ['cloud','808458 636d49 454d37 9b9c74 61633e d5d4b7 435239'],
  ['drift','887a5c 6b6447 4c503b bca36d 645d46 c6b895 414738']
]
const rgb=s=>[0,2,4].map(i=>parseInt(s.slice(i,i+2),16))
const shift=(c,d)=>c.map(x=>x+d)
const names=['field','trouser','sleeve','cover','vest','web','trim','strap',
  'pocket','flap','pad','sole','boot','glove','metal','bolt',
  'graphite','charcoal','patch','rubber','glass','shell','light','wool',
  'tag','clasp','knee','visor','band','comm','pale','tape',
  'stripe','dark','roll','mount','zip','slate','amber','shadow',
  'mesh','pack','lid','console','nylon','rim','border','marker']
const print=[
 '0011100000221001','3001100330011000','3300003300000113','0112000100111133',
 '0012211001100000','3000111000022001','3300000033022111','0033011033000011',
 '0011011100011100','1110022000110002','0020020003300002','0000330013300110',
 '2203300011100011','1110000012203000','0010011000003330','0030011100111100'
]
function atlas(id,friend,grenadier=false){
  const [base,dark,deep,pale,vest,trim,web]=designs[id][1].split(' ').map(rgb)
  const black=rgb('171c1e'),rubber=rgb('252b2c'),steel=rgb('737978'),nickel=rgb('acb3a9')
  const tape=friend?rgb('395486'):rgb('a64136'), visor=id===7?rgb('867c66'):rgb('6c7883')
  return png(128,128,(u,v)=>{
    const k=(u>>4)+(v>>4)*8,n=names[k],x=u&15,y=v&15
    if(k<4){
      const code=+print[(y+k*3+id)&15][(x+id*4+k*5)&15]
      if(id===1||id===6||id===8&&k===3)return shift(base,[0,-7,-12,6][code])
      return [base,dark,deep,pale][code]
    }
    if(n==='glass'||n==='visor'){
      const cut=x+Math.floor(y/2)
      return shift(visor,(cut===5||cut===6?53:cut===2?21:0)-y*7)
    }
    if(n==='patch')return y===1&&x===1?tape:y===0?steel:rubber
    if(n==='graphite'||n==='slate'||n==='dark'||n==='shell'){
      const flat=n==='graphite'?rgb('333c41'):n==='slate'?rgb('434c52'):n==='dark'?dark:base
      return shift(flat,[0,-6,-11,6][+print[(y+id)&15][(x+3)&15]])
    }
    if(n==='console')return y===0?steel:y===1&&x<2?rgb('75ae96'):black
    if(n==='comm')return y===0?steel:rubber
    if(n==='pack'||n==='vest'||n==='pocket'||n==='roll'||n==='knee'){
      const c=n==='knee'?web:n==='roll'?dark:vest
      return shift(c,(y===0?7:y===2&&n==='pocket'?-13:(y%4===3?-5:0))-(x===0?5:0))
    }
    return ({web,trim,strap:deep,flap:shift(vest,10),pad:dark,sole:black,boot:shift(web,-8),
     glove:rubber,metal:steel,bolt:nickel,graphite:rgb('343a3e'),charcoal:rgb('25282c'),rubber,
     shell:base,light:pale,wool:shift(vest,11),tag:nickel,clasp:steel,band:tape,pale:trim,
     tape:grenadier?rgb('ffca43'):tape,stripe:grenadier?rgb('ffca43'):trim,dark, mount:steel,
     zip:black,slate:rgb('454c50'),amber:rgb('c09959'),shadow:black,mesh:shift(dark,-8),
     lid:shift(vest,12),nylon:shift(web,10),rim:rubber,border:deep,marker:rgb('78bacc')})[n]||black
  })
}

// Coordinates use 32 design units per block. All panels are authored in bind space.
const skeleton=JSON.parse(fs.readFileSync(root+'sam_models/soldier_rifle_rigs_hold.json')).nodes
function cut(id,lite=false){
  const mesh={}
  function tree(node){
    const tracks=()=>({p:[],r:[],s:[]})
    return mesh[node.name]={name:node.name,cell:0,p:node.p,r:[0,0,0],ready:tracks(),launch:tracks(),q:[],children:node.children.map(tree)}
  }
  const nodes=skeleton.map(tree)
  let bone
  const set=name=>{bone=mesh[name]}
  function face(mat,A,B,C,D){
    const i=names.indexOf(mat)
    if(i<0)throw Error(mat)
    const [a,b,c]=B.map((v,j)=>v-A[j]),[x,y,z]=D.map((v,j)=>v-A[j])
    const n=[b*z-c*y,c*x-a*z,a*y-b*x],len=Math.hypot(...n)
    if(len===0)throw Error('degenerate '+mat)
    const w=Math.max(1,Math.round(Math.hypot(a,b,c)/2)),h=Math.max(1,Math.round(Math.hypot(x,y,z)/2))
    if(w>16||h>16)throw Error('tile too small for '+mat)
    bone.q.push([A,B,C,D].flatMap((p,k)=>[
      ...p.map(x=>x/32),((i%8)*16+(k===0||k===3?.01:w-.01))/128,((i>>3)*16+(k<2?.01:h-.01))/128,
      ...n.map(x=>+(x/len).toFixed(5))]))
  }
  // Top-left to bottom-left, facing the viewer at negative Z. Optional near-only trim.
  function box(x,y,z,w,h,d,m,front=m,cap=m,sides=m){
    const a=x-w/2,b=a+w,l=z-d/2,r=l+d,t=y+h
    face(front,[a,t,l],[b,t,l],[b,y,l],[a,y,l])
    face(m,[b,t,r],[a,t,r],[a,y,r],[b,y,r])
    face(sides,[a,t,r],[a,t,l],[a,y,l],[a,y,r])
    face(sides,[b,t,l],[b,t,r],[b,y,r],[b,y,l])
    face(cap,[a,t,r],[b,t,r],[b,t,l],[a,t,l])
    face(m,[a,y,l],[b,y,l],[b,y,r],[a,y,r])
  }
  const detail=(...args)=>{if(!lite)box(...args)}
  function ribbon(x1,y1,x2,y2,z,width,m){
    const r=width/2
    face(m,[x1-r,y1,z],[x1+r,y1,z],[x2+r,y2,z],[x2-r,y2,z])
  }
  const air=id>=8, spec=id===6||id===7, assault=id===4||id===5, mountain=id===2||id===3
  const heavy=assault||spec, radio=id===6||id===9, hood=id===3||id===5
  // Keep the blocky four-pixel sleeves and boots. Details follow their own limb at the joint.
  for(const side of [-1,1]){
    const leg=side<0?'right':'left',x=4*side
    set(leg+'_leg')
    box(x,12,0,7.97,12,8,'trouser','field','dark')
    if(heavy||air) detail(x,15,0,8.17,2,8.22,'strap')
    if(side<0||!air)detail(side*8.9,17,0,2.2,5,6,'pocket','vest','trim','pocket')
    if(heavy&&side===1)detail(side*9.15,21,0,2.35,2,6.4,'flap')
    set(leg+'_shin')
    box(x,5,0,7.94,7.1,7.98,'trouser','sleeve','dark')
    box(x,0,-.42,7.98,6,8.9,'boot','web','pad')
    detail(x,-.025,-.6,7.94,1.8,9.4,'sole')
    if(id!==1&&id!==8)detail(x,8,-4.64,6.12,5,2,heavy?'rubber':'knee',heavy?'graphite':'knee','pad')
    set(leg+'_arm')
    box(12*side,36,0,8,12,8,'sleeve','field','cover','trouser')
    const plate=heavy||mountain
    if(plate)box(12.22*side,41,0,8.72,7.44,9.12,id===6?'graphite':'pad',assault?'vest':'sleeve',id===7?'trim':'cover',assault?'pad':'vest')
    box(12*side,38,0,8.22,2,8.2,'tape')
    if(!lite){
      const dx=plate?17.06:16.45
      if(heavy||air||id===0){
        box(side*dx,42,0,1.2,4.5,6.12,'strap','web','strap','patch')
        box(side*(dx+.6),43,0,.39,1.1,3.75,'stripe')
      }
      if(id===7||id===5)box(12*side,40.6,0,9.12,1.7,9.41,'strap')
    }
    set(leg+'_forearm')
    box(12*side,28,0,7.98,8,7.95,'sleeve','field','field','trouser')
    box(12*side,24,-.14,7.8,5,8.18,id===1?'web':'glove')
    detail(12*side,28,0,8.33,2,8.25,'strap')
    if(side===1&&spec)detail(side*16.63,28,0,1.56,4,4,'charcoal','rubber','metal','console')
    if(heavy) detail(side*12,33,4.5,6,4.75,2,'knee','pad','web')
  }
  set('body')
  box(0,24,0,15.98,24,8,'field','trouser','cover','sleeve')
  box(0,25.8,0,16.5,2.56,9.45,'strap','web','strap')
  box(0,28,0,16.35,17,10,'vest','pack','pad','web')
  const depth=[5,6,8,9,5,4,7,5,9,7][id]
  const packWidth=id===6?10:air?15:14
  // Distinct profile for a field roll, alpine pack, radio frame and airborne harness.
  box(0,29,5+depth/2,packWidth,air||mountain?19:16,depth,'pack','vest','lid',id===7?'field':'pocket')
  if(!lite){
    for(let n=-1;n<=1;n++){
      box(n*5,28,-6.45,4.55,7,3.25,'vest','pocket','web','strap')
      box(n*5,33,-7,4.78,2.4,3.27,'flap','lid','pad')
    }
    for(const side of [-1,1]){
      box(5.75*side,34,-5.89,2.68,13.3,2.5,air?'trim':'strap',air?'pale':'web','trim')
      box(5.75*side,41,-7.12,2.91,2.37,.85,'metal','clasp')
      box(5.75*side,45,.28,2.68,3.42,11.45,air?'pale':'strap','trim','web')
      box(side*7.35,25.08,2.62,3.87,5.24,4.25,'pocket','vest','flap')
      box((packWidth/2-2)*side,29.1,5.16+depth,1.91,15.6,1.6,air?'pale':'strap')
    }
    if(assault||spec) {
      // Belt loop under the prop. The vanilla item's anchor is fixed by the clip.
      box(9.42,28.6,-5.5,3.69,3.3,3.52,'strap')
      box(10.54,29.91,-6.68,2.36,1.73,2.25,'metal')
    }
    if(air){
      ribbon(-5.45,46.7,4.12,33.95,-7.73,2.66,'pale')
      ribbon(5.45,46.7,-4.12,33.95,-7.88,2.66,'pale')
      box(0,37.89,-8.21,4,3.91,1.34,'graphite','metal')
      box(0,25.45,-8.18,14,8.13,3.97,'web','pocket','trim')
      box(0,29,6+depth,7,11,2.46,'pack','web','trim')
      box(0,32,6.75+depth,14,2,1.75,'pale')
    }else{
      box(0,38.02,-6.05,7.2,3.85,1.03,'strap',heavy?'graphite':'web')
      box(0,38.82,-6.66,4.56,1.61,.49,'stripe')
      if(heavy)box(0,22.18,-5.65,10.4,6,2.65,'web','knee','strap')
      box(0,29.5,6+depth,id===6?6:10,7.25,2.65,'pocket','web','flap')
      box(0,35.15,6+depth,id===6?6.6:10.55,2,2.86,'lid')
    }
    if(mountain||id===1){
      box(0,43.65,9.36,19,5.68,6.2,'roll','field','field','wool')
      for(const side of [-1,1])box(5.9*side,43.41,9.36,2,6.05,6.57,'strap')
    }
    if(radio){
      // Asymmetric radio carrier, handset, broad fabric restraints.
      box(7.64,33.85,9.8,4.65,13,6.4,'charcoal','rubber','slate','console')
      box(7.6,36.69,13.39,4.31,6.6,1.22,'graphite','zip','metal')
      box(7.6,40.82,14.07,2.54,1.34,.47,'marker')
      box(7.6,37.57,14.07,2.54,1.34,.47,'metal')
      box(8.74,46.04,12.52,3.22,3.83,3.21,'slate')
      box(9.33,49.27,13.06,1.41,id===6?17:11,1.56,'rubber')
      box(9.33,id===6?63.28:57.31,13.07,1.56,1.52,1.71,'metal')
      box(-6.4,36,12.1,3.95,2.13,.9,'trim')
      box(0,39.02,5.97+depth,7,3.62,2.22,'strap')
      box(0,39.88,7.23+depth,4.2,1.78,.45,'tape')
      box(6.38,39.5,-7.11,3.85,6.45,3.56,'rubber','console','slate')
      box(6.39,45.46,-6.4,1.66,2.62,2.11,'graphite')
      box(-6.75,30.33,8.72,4,10,6.65,'web','pack','trim','vest')
    }
    if(id===7){
      box(0,41.39,9.64,17.9,4.85,6.32,'web','trim','dark','strap')
      for(const side of [-1,1])box(4.88*side,41.05,9.6,2.15,5.61,6.82,'strap')
      box(0,31.2,12.48,6,6,1.75,'web','trim','pad')
      box(0,33.39,13.41,4,1.6,.41,'trim')
      box(0,32.15,13.46,1.46,4.07,.5,'trim')
      box(-7.69,29.08,8.94,4.5,9.8,5.3,'field','web','dark')
      box(-7.73,36.22,9,4.88,2.1,5.57,'trim')
      box(6.54,30.08,9.72,3.92,9.15,4.9,'strap','vest','pad')
      box(6.54,34.78,9.76,4.16,2.1,5.13,'web')
      box(7.1,38.88,9.82,2.27,3.44,2.41,'slate')
      box(-7,34,-6.64,3,8,3,'graphite','pocket','trim')
    }
  }
  if(heavy||mountain||air)box(0,43.5,-.17,16.33,4.94,12.8,'wool',id===6?'graphite':id===2?'light':'wool','web')
  if(spec||hood)detail(0,45.88,-.13,17.7,3.05,14,'dark',id===6?'charcoal':'pad','strap')
  if(spec&&!lite){
    // Oversized hip utility pouch, top flap and clasp.
    const hand=id===6?1:-1
    box(8.95*hand,23.85,1.58,4.86,7.57,6.82,'pocket','web','lid','pack')
    box(9.03*hand,29.8,1.57,5.18,2.53,7.35,'lid')
    box(11.58*hand,27.31,1.57,.62,3.57,2.36,'rubber')
    box(11.94*hand,27.65,1.57,.4,1.33,2.17,'metal')
    box(0,23.8,-7.07,5.67,2.22,.78,'strap')
    box(0,24.36,-7.62,3.31,1.2,.73,'trim')
  }
  // Head and nose are intentionally empty. The renderer draws the original illager underneath the hat.
  set('hat')
  const helmet=id===6?'graphite':id===8||id===1?'shell':id===7?'dark':'cover'
  const goggle=[0,2,4,7,8].includes(id)
  box(0,60,0,18.64,8.42,18.8,helmet,helmet,helmet,helmet)
  box(0,68.28,.06,16.56,id===1?2.11:2.83,16.75,helmet,helmet,helmet)
  box(0,59.82,-8.63,18.84,2.2,4.81,helmet,helmet,helmet)
  if(id!==1)box(0,57.56,7.77,18.72,4.05,3.5,helmet,'strap','dark')
  if(goggle||spec||id===5){
    box(0,62,.12,19,2.31,19.25,'rubber')
    for(const side of [-1,1])detail(9.55*side,61.67,-2.7,1.11,3.32,3.4,'slate','rim','slate','metal')
  }
  if(goggle){
    const w=id===7?16.5:id===2?14.9:14
    box(0,60.9,-10.45,w+2,7,3,'rubber','rubber','slate')
    box(0,62.05,-12.1,w,4.7,.87,'slate',id===7?'visor':'glass','metal')
    if(id===4)detail(0,61,-12.16,1.82,5.9,.89,'rubber')
  }
  if(id===6){
    // Twin raised optics. The face stays unobstructed even from directly in front.
    box(0,61.39,-10.3,5.65,7.3,3.45,'rubber','graphite','slate')
    box(0,65.25,-12.16,10.93,2.35,2.91,'slate','graphite','metal')
    for(const side of [-1,1]){
      box(side*3.65,61.28,-13.4,5.2,8.67,4.48,'charcoal','graphite','rubber')
      box(side*3.65,65.53,-13.99,5.64,3.41,4.44,'rubber','charcoal','slate')
      detail(side*3.65,66.3,-16.34,3.12,1.96,.45,'slate','marker')
    }
    detail(0,67.58,8.08,10,2.72,5.45,'charcoal')
    detail(0,70.68,.08,5.93,1.88,6.37,'rubber')
    detail(0,71.01,-3.14,3.88,1.15,1.01,'marker')
  }
  if(id===7){
    for(const side of [-1,1]){
      detail(9.68*side,64.78,-1.99,1.86,2.43,11.78,'web','slate','trim')
      detail(9.61*side,65.05,1.88,2.87,2.14,2.17,'graphite')
    }
    detail(0,64.88,9.25,7,2.53,2,'strap')
  }
  if(id===5){
    box(0,62.1,-9.75,6,5.81,2.11,'strap','slate','graphite')
    detail(0,63.43,-11.08,3.47,3,1.15,'rubber')
  }
  if(hood&&!lite){
    for(let i=-3;i<=3;i++)box(i*2.67,59.34+(i*i%3),-10.02,2.52,3.6,2.73,i%2?'field':'web')
    for(const side of [-1,1])box(9.16*side,54.88,4.55,1.71,6.23,8.71,'sleeve')
  }
  if(id!==1)for(const side of [-1,1]){
    box(side*8.74,55.18,2.08,1.91,6.23,10.21,helmet,'web',helmet)
    detail(side*8.41,49.52,-3.92,1.13,10.63,2.22,'strap')
    if(spec||id===9||id===5){
      box(side*9.54,52.49,-.31,3.17,7.77,7.5,'rubber','charcoal','slate',id===7?'web':'graphite')
      detail(side*10.96,54.18,-.31,1.84,4.73,4.49,'graphite','slate','rubber',id===7?'trim':'slate')
      detail(side*10.23,58.59,.02,1.61,4.7,1.92,'graphite')
    }
  }
  if(spec||id===9){
    detail(-10.11,52.24,-6.43,1.19,1.55,10,'rubber')
    detail(-8.14,51.8,-11.1,5,1.54,1.32,'charcoal')
    detail(-5.59,51.28,-11.17,2.84,2.66,2.45,'graphite')
  }
  detail(0,62.28,9.73,8.24,3.08,1.39,'strap')
  detail(0,62.89,10.56,4.23,1.86,.67,'tape')
  return {nodes}
}
function emit(name,data){
  let count=0
  function walk(n){count+=n.q.length;n.children.forEach(walk)}
  data.nodes.forEach(walk)
  console.log(name,count+' quads')
  write('sam_models/dress_'+name+'.json',data)
}
for(let i=0;i<designs.length;i++){
  let name=designs[i][0]
  emit(name,cut(i))
  emit(name+"_lite",cut(i,true))
  for(const ally of [true,false])write('textures/sam/dress_'+name+(ally?'_blue':'_red')+'.png',atlas(i,ally))
}
emit('far',cut(0,true))

for(const ally of [true,false])write('textures/sam/dress_grove_'+(ally?'blue':'red')+'_mark.png',atlas(0,ally,true))

// Pixel charms carried by the two new unit types. All sides share the palette swatches.
function charm(id,colors){
  write('textures/item/'+id+'.png',png(16,16,(x,y)=>{
    const base=colors[Math.floor(x/4)]
    return base.map(v=>v+((x%4===0||y===0)?17:(x%4===3?-14:0)))
  }))
  const elements=[]
  function block(from,to,k){
    const faces={}
    for(const dir of ['north','south','east','west','up','down'])
      faces[dir]={uv:[k*4,0,4+k*4,16],texture:'#body'}
    elements.push({from,to,faces})
  }
  block([6,5,6],[10,11,10],0)
  block([5.7,6,5.7],[10.3,10,10.3],1)
  block([5.6,7.25,5.6],[10.4,8.75,10.4],2)
  block([6.6,11,6.6],[9.4,12,9.4],0)
  block([7.35,6.5,5.44],[8.65,9.5,5.68],3)
  block([6.5,7.5,5.35],[9.5,8.5,5.7],3)
  const body='radaraddon:item/'+id
  write('models/item/'+id+'.json',{textures:{body,particle:body},elements,display:{gui:{rotation:[25,215,0],scale:[1.65,1.65,1.65]}}})
}
charm('infantry_flash',[[37,53,70],[100,125,140],[61,112,147],[167,185,184]])
charm('mechanized_kit_prop',[[36,43,39],[81,93,50],[139,110,59],[40,47,41]])
