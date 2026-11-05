"""Export art-only modular parts and actual-mesh comparison/animation previews."""
import copy,json
import numpy as np
from PIL import Image
import build_lance as b

OUT=b.OUT

def descendants(group):
    return {n for g in b.s.rig.groups([group]) for n in g['children'] if isinstance(n,str)}

def translated(d,delta):
    d=copy.deepcopy(d);delta=np.array(delta)*16
    for g in b.s.rig.groups(d['outliner']):g['origin']=(np.array(g['origin'])+delta).tolist()
    for e in d['elements']:
        assert e['type']=='cube'
        for key in ['from','to','origin']:e[key]=(np.array(e[key])+delta).tolist()
    return d

def component(d,name,delta):
    groups={g['name']:g for g in b.s.rig.groups(d['outliner'])}
    root=copy.deepcopy(groups['pitch' if name=='receiver_module' else name])
    if name=='receiver_module':
        root['name']=name
        root['children']=[c for c in root['children'] if (isinstance(c,str) and not next(e for e in d['elements'] if e['uuid']==c)['name'].startswith('cbc_')) or
                          (isinstance(c,dict) and not c['name'].startswith(('radiator_module_','guide_module_','muzzle_module')))]
    ids=descendants(root);out=b.subset(d,lambda e:e['uuid'] in ids);out['outliner']=[root]
    keep={g['uuid'] for g in b.s.rig.groups([root])}
    # These files describe module-local movement, not a second turret controller.
    if name=='receiver_module':keep.discard(root['uuid'])
    for a in out['animations']:a['animators']={k:v for k,v in a['animators'].items() if k in keep}
    out['animations']=[a for a in out['animations'] if a['animators']]
    return translated(out,delta)

def main():
    layouts={}
    for n,g in [(1,1),(4,1),(8,1),(2,0),(2,3)]:
        m=b.model(n,g);d=copy.deepcopy(m.data(f'coolers_{n}_guides_{g}'));b.motion(d)
        layouts[n,g]=(m,d)
        if (n,g)!=(1,1):b.save(m,d,f'assembly_{n}coolers_{g}guides')
    m,d=layouts[1,1]
    specs=[('receiver_module','receiver_module',[.5,-2,.5]),
           ('radiator_module','radiator_module_0',[.5,-2,1.5]),
           ('guide_module','guide_module_0',[.5,-2,2.5]),
           ('muzzle_module','muzzle_module',[.5,-2,3.5])]
    components={};records={}
    for filename,group,delta in specs:
        part=component(d,group,delta);components[filename]=part
        b.save(m,part,filename);b.obj(part,filename)
        pts=np.concatenate([e['_points'] for e in b.s.scene(part)])/16
        records[filename]={'source_group':group,'translation_blocks':delta,'bounds_blocks':[pts.min(0).tolist(),pts.max(0).tolist()],'parts':len(part['elements'])}
    # All rows have identical projection and envelope: length remains comparable.
    common=np.concatenate([e['_points'] for e in b.s.scene(layouts[8,1][1])])
    sheet=Image.new('RGB',(1600,1140))
    for i,n in enumerate([1,4,8]):
        lm,ld=layouts[n,1]
        row=b.s.render(ld,lm.atlas.image,[1,.24,-.16],(1600,300),bounds=common)
        row=b.prior.caption(row,f'{n} 节散热 + 1 节直管',f'同一显示比例 / 整体长度 {n+4.25:.2f} 格 / 每节散热长 1 格')
        sheet.paste(row,(0,i*380))
    sheet.save(OUT/'modular_comparison.png')
    # A single-module close-up plus two-module joint, rendered from the same geometry.
    single=components['radiator_module'];two=b.subset(layouts[4,1][1],lambda e:e['name'].startswith(('cooler_0_','cooler_1_')))
    image=Image.new('RGB',(1600,680))
    for i,(part,lm,title,subtitle) in enumerate([(single,m,'一格散热模块','内芯 / 下托梁 / 纵向散热槽 / 顶部双管路'),
        (two,layouts[4,1][0],'两节连续拼接','接口处只有一圈连接箍；内芯、托梁、管路连续')]):
        im=b.s.render(part,lm.atlas.image,[1,.65,-1.1],(800,600))
        image.paste(b.prior.caption(im,title,subtitle),(i*800,0))
    image.save(OUT/'radiator_detail.png')
    # Independent guide count: the cooler geometry is unchanged across these layouts.
    common=np.concatenate([e['_points'] for e in b.s.scene(layouts[2,3][1])])
    image=Image.new('RGB',(1600,760))
    for i,g in enumerate([0,3]):
        lm,ld=layouts[2,g]
        im=b.s.render(ld,lm.atlas.image,[1,.30,-.18],(1600,300),bounds=common)
        image.paste(b.prior.caption(im,f'2 节散热 + {g} 节直管','散热节数与前方直管长度可以独立组合 / 当前为美术装配示例'),(0,i*380))
    image.save(OUT/'guide_variants.png')
    (OUT/'modular_layout.json').write_text(json.dumps({
        'status':'ART_ONLY; placement, heat and CBC runtime assembly NOT_IMPLEMENTED',
        'axis':'forward -Z; mounted pitch pivot [0,2.5,0]',
        'parts':records,'radiator_module_pitch_blocks':1,'guide_module_pitch_blocks':1,
        'repeatable_module_local_ports':{'applies_to':['radiator_module','guide_module'],'rear_z':1,'front_z':0,'core_center_xy':[.5,.5]},
        'assembly_formula':{'radiator_i_z':[-1.5,-.5],'radiator_i_offset':[0,0,'-i'],
            'guide_j_z':[-1.5,-.5],'guide_j_offset':[0,0,'-(radiator_count+j)'],
            'muzzle_translation_z':'-(radiator_count+guide_count-2)'},
        'examples':[{'radiators':n,'guides':g,'length_blocks':n+g+3.25} for n,g in layouts],
        'limits':'1/4/8 are preview examples, not a gameplay maximum; builder takes positive radiator count and nonnegative guide count.',
        'runtime_cautions':['Core/receiver is larger than one voxel; geometry bounds are not collision boxes.',
            'All modules rotate rigidly with the same original CBC pitch pivot.',
            'Longer structures need runtime culling, collision and assembly logic; no heat values are inferred from appearance.']},ensure_ascii=False,indent=2),encoding='utf-8')
    # Long assembly retains the complete original sequence, with FX at the moved muzzle.
    lm,ld=layouts[4,1];preview,clip=b.with_demo(lm,ld);b.save(lm,preview,'assembly_4coolers_demo')
    camera=copy.deepcopy(preview)
    next(e for e in camera['elements'] if e['name']=='demo_beam')['from'][2]=-9.8*16
    bounds=np.concatenate([e['_points'] for t in np.linspace(0,8,33) for e in b.s.scene(camera,clip,t)])
    frames=[]
    for i in range(64):
        t=i/8;state='转向瞄准' if t<1.5 else '内镜调焦' if t<3.25 else '发射' if t<4.45 else '风扇散热 / 复位'
        im=b.render_fx(preview,lm.atlas.image,[1,.45,-.35],(1200,600),clip,t,bounds=bounds)
        frames.append(b.prior.caption(im,'4 节散热 · 加长装配动画',state+' / 部件统一绕 CBC 原炮轴运动'))
    frames[0].save(OUT/'modular_animation.gif',save_all=True,append_images=frames[1:],duration=125,loop=0,optimize=False)
    sheet=Image.new('RGB',(1440,544))
    for i,k in enumerate([0,22,27,33,43,60]):sheet.paste(frames[k].resize((480,272)),((i%3)*480,(i//3)*272))
    sheet.save(OUT/'modular_animation_contact_sheet.png')
    print('MODULAR_ASSETS',OUT)

if __name__=='__main__':main()
