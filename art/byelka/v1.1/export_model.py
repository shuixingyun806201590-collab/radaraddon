# Validate primitives: each independent part closed, outward; pairs intentionally join at mounts.
errors=[];triangles=0;bounds=np.array([p for m in meshes for p in m['v']])
for m in meshes:
 edges={};vol=0
 for f in m['f']:
  ix=f['v'];ps=np.array([m['v'][i] for i in ix]);uv=np.array(f['uv'])
  if not np.isfinite(ps).all() or not np.isfinite(uv).all():errors.append(m['n']+':nonfinite')
  if np.any(uv<0) or np.any(uv>AT):errors.append(m['n']+':uv bounds')
  for i,j in zip(ix,ix[1:]+ix[:1]):
   e=tuple(sorted([i,j]));edges[e]=edges.get(e,0)+1
  for i in range(1,len(ix)-1):
   a,b,c=ps[0],ps[i],ps[i+1];triangles+=1
   if np.linalg.norm(np.cross(b-a,c-a))<1e-7:errors.append(m['n']+':degenerate')
   vol+=np.dot(a,np.cross(b,c))/6
 if any(v!=2 for v in edges.values()):errors.append(m['n']+':open edges')
 if vol<=0:errors.append(m['n']+':inverted volume')
assert not errors,errors

encoded='data:image/png;base64,'+base64.b64encode((ROOT/'byelka-atlas.png').read_bytes()).decode()
groups=['frame','antenna','equipment','cables']
elements=[]
for m in meshes:
 elements.append({'name':m['n'],'uuid':uid(m['n']),'type':'mesh','origin':[0,0,0],'vertices':{str(i):p for i,p in enumerate(m['v'])},'faces':{str(i):{'vertices':[str(j) for j in f['v']],'uv':{str(j):uv for j,uv in zip(f['v'],f['uv'])},'texture':0} for i,f in enumerate(m['f'])},'visibility':True})
bb={'meta':{'format_version':'4.10','model_format':'free','box_uv':False},'name':'N036-Byelka / 有源相控阵雷达 · V1.1','resolution':{'width':AT,'height':AT},'elements':elements,'outliner':[{'name':g,'uuid':uid('group/'+g),'origin':[0,8,-4] if g=='antenna' else [0,0,0],'rotation':[0,0,0],'children':[uid(m['n']) for m in meshes if m['g']==g]} for g in groups],'textures':[{'name':'byelka-atlas.png','id':'0','uuid':uid('atlas'),'internal':True,'mode':'bitmap','width':AT,'height':AT,'source':encoded}]}
(ROOT/'N036-Byelka.bbmodel').write_text(json.dumps(bb,ensure_ascii=False,indent=2),encoding='utf-8')

# GLB with one node per editable semantic group, same vertices/UV and embedded PNG.
blob=bytearray();views=[];access=[]
def chunk(b,target=None):
 while len(blob)%4:blob.append(0)
 start=len(blob);blob.extend(b);v={'buffer':0,'byteOffset':start,'byteLength':len(b)}
 if target:v['target']=target
 views.append(v);return len(views)-1
def accessor(a,typ):
 a=np.array(a,dtype='<f4');view=chunk(a.tobytes(),34962);x={'bufferView':view,'componentType':5126,'count':len(a),'type':typ}
 if typ=='VEC3':x.update(min=a.min(axis=0).tolist(),max=a.max(axis=0).tolist())
 access.append(x);return len(access)-1
gm=[];nodes=[]
for g in groups:
 pos=[];norm=[];uv=[]
 for m in meshes:
  if m['g']!=g:continue
  for f in m['f']:
   ps=np.array([m['v'][i] for i in f['v']]);n=np.cross(ps[1]-ps[0],ps[2]-ps[0]);n/=np.linalg.norm(n)
   for j in range(1,len(ps)-1):
    for k in [0,j,j+1]:pos.append(ps[k]/16);norm.append(n);uv.append(np.array(f['uv'][k])/AT)
 gm.append({'name':g,'primitives':[{'attributes':{'POSITION':accessor(pos,'VEC3'),'NORMAL':accessor(norm,'VEC3'),'TEXCOORD_0':accessor(uv,'VEC2')},'material':0}]});nodes.append({'name':g,'mesh':len(gm)-1})
iv=chunk((ROOT/'byelka-atlas.png').read_bytes())
gltf={'asset':{'version':'2.0','generator':'N036-Byelka original prop generator'},'scene':0,'scenes':[{'nodes':list(range(len(groups)))}],'nodes':nodes,'meshes':gm,'buffers':[{'byteLength':len(blob)}],'bufferViews':views,'accessors':access,'images':[{'bufferView':iv,'mimeType':'image/png'}],'samplers':[{'magFilter':9728,'minFilter':9728,'wrapS':33071,'wrapT':33071}],'textures':[{'sampler':0,'source':0}],'materials':[{'name':'Original pixel paint','pbrMetallicRoughness':{'baseColorTexture':{'index':0},'metallicFactor':0,'roughnessFactor':1},'doubleSided':False}]}
jb=json.dumps(gltf,separators=(',',':')).encode();jb+=b' '*((-len(jb))%4);blob+=b'\0'*((-len(blob))%4)
(ROOT/'N036-Byelka.glb').write_bytes(struct.pack('<III',0x46546c67,2,12+8+len(jb)+8+len(blob))+struct.pack('<II',len(jb),0x4e4f534a)+jb+struct.pack('<II',len(blob),0x004e4942)+blob)
data={'meshes':meshes,'atlas':encoded,'groups':groups}
(ROOT/'model-data.json').write_text(json.dumps(data,separators=(',',':')),encoding='utf-8')
template=(ROOT/'viewer-template.html').read_text(encoding='utf-8')
(ROOT/'N036-Byelka模型预览.html').write_text(template.replace('__MODEL_DATA__',json.dumps(data,separators=(',',':'))),encoding='utf-8')
report={'parts':len(meshes),'triangles':triangles,'atlas':[AT,AT],'bounds_model_units':[bounds.min(axis=0).tolist(),bounds.max(axis=0).tolist()],'block_dimensions':((bounds.max(axis=0)-bounds.min(axis=0))/16).round(3).tolist(),'offline_checks':{'finite_coordinates':True,'nondegenerate_triangles':True,'closed_individual_meshes':True,'positive_signed_volumes':True,'uv_in_bounds':True},'pending':['Blockbench roundtrip','in-game rendering','user visual approval'],'note':'Intentional mechanical joins exist; geometric checks do not prove absence of all intersections. Display stand and radar internals are not replicated.'}
(ROOT/'validation.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8')

print(json.dumps(report,ensure_ascii=False))
