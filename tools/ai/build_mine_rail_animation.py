"""Modular Minecraft mine-rail art and editable deployment clips, not runtime physics."""
import copy,json,math,uuid,os
import numpy as np
from PIL import Image,ImageDraw
import build_aam_mine_models as art
import build_naval_mines as mines
core=art.core
OUT=art.OUT
b=art.b
UID=lambda name:str(uuid.uuid5(uuid.NAMESPACE_URL,'radaraddon:mine-rail-animation/'+name))

def module(kind):
    for z in [-.55,.55]:
        b('foot_'+str(z),[-.64,0,z-.07],[.64,.07,z+.07],'rail','feet')
        b('sleeper_'+str(z),[-.61,.07,z-.05],[.61,.14,z+.05],'edge','feet')
    for x in [-.47,.47]:
        b('rail_bottom_'+str(x),[x-.075,.14,-.75],[x+.075,.18,.75],'rail','rail')
        b('rail_web_'+str(x),[x-.021,.18,-.75],[x+.021,.24,.75],'rail','rail')
        b('rail_top_'+str(x),[x-.057,.24,-.75],[x+.057,.28,.75],'metal','rail')
        for z in [-.66,.66]:
            b('joint_plate_'+str(x)+'_'+str(z),[x+.022,.18,z-.08],[x+.035,.24,z+.08],'edge','connectors')
    if kind=='rear':
        b('rear_stop',[-.58,.28,-.74],[.58,.41,-.66],'edge','rear_stop')
    if kind=='release':
        for x in [-.58,.58]:
            b('gate_post_'+str(x),[x-.035,.14,.55],[x+.035,.50,.64],'rail','gate_mount')
            b('hinge_'+str(x),[x-.05,.42,.575],[x+.05,.48,.645],'metal','gate_mount')
        b('stop_gate',[-.58,.42,.575],[.58,.49,.645],'yellow','stop_gate')
        b('side_box',[-.76,.14,.09],[-.58,.42,.47],'rail','control_box')
        b('box_lid',[-.77,.42,.08],[-.57,.45,.48],'edge','control_box')

def assembled(n):
    for i in range(n):
        start=len(core.BOXES);module('rear' if i==0 else 'release' if i==n-1 else 'extension')
        art.translate(start,(0,0,i*1.5))
        for part in core.BOXES[start:]:
            part['name']=f'module_{i}_'+part['name'];part['group']=f'module_{i}_'+part['group']
    for i in range(n):
        start=len(core.BOXES);art.cart(True);art.translate(start,(0,0,i*1.5))
        for part in core.BOXES[start:]:
            part['name']=f'cart_{i}_'+part['name'];part['group']=f'cart_{i}_'+part['group']

def smooth(v):
    v=max(0,min(1,v));return v*v*(3-2*v)

def poses(t,n):
    # Art timings and trajectories, not real release/mechanical parameters.
    gate=90*smooth(t/.65) if t<2.95 else 90*(1-smooth((t-2.95)/.65))
    travel=smooth((t-.7)/2.0)
    moving={}
    for i in range(n):
        dz=(2.45 if i==n-1 else 1.5)*travel
        fall=max(0,dz-1.11) if i==n-1 else 0
        moving[i]=dict(position=[0,-1.2*fall*fall,dz],rotation=[min(65,fall*48),0,0])
    return gate,moving

def animation(stem,n,boxes,im):
    folder=OUT/stem;p=folder/(stem+'.bbmodel');data=json.loads(p.read_text())
    data['meta']['model_format']='free';root=data['outliner'][0];groups=root['children']
    gate_name=f'module_{n-1}_stop_gate';gate=next(g for g in groups if g['name']==gate_name)
    gate_origin=np.array([-.58,.455,1.5*(n-1)+.61])*16;gate['origin']=gate_origin.tolist()
    cart_groups={}
    for i in range(n):
        children=[g for g in groups if g['name'].startswith(f'cart_{i}_')]
        root['children']=[g for g in root['children'] if g not in children]
        parent=dict(name=f'carriage_{i}',uuid=UID(stem+f'/cart/{i}'),origin=[0,.28*16,i*1.5*16],
                    rotation=[0,0,0],export=True,visibility=True,children=children)
        root['children'].append(parent);cart_groups[i]=parent
    key_number=0
    def key(channel,t,vec):
        nonlocal key_number
        key_number+=1
        return dict(uuid=UID(stem+'/key/'+str(key_number)),channel=channel,time=t,interpolation='linear',
                    data_points=[dict(zip(('x','y','z'),vec))])
    clip=dict(uuid=UID(stem+'/deploy'),name='deploy_one_and_advance_queue',loop='hold',override=False,
              length=4.0,snapping=30,animators={})
    times=[j/30 for j in range(121)]
    clip['animators'][gate['uuid']]=dict(name=gate_name,type='bone',keyframes=[
        key('rotation',t,[0,0,poses(t,n)[0]]) for t in times])
    for i,parent in cart_groups.items():
        keys=[]
        for t in times:
            pose=poses(t,n)[1][i]
            keys+=[key('position',t,[v*16 for v in pose['position']]),key('rotation',t,pose['rotation'])]
        clip['animators'][parent['uuid']]=dict(name=parent['name'],type='bone',keyframes=keys)
    data['animations']=[clip]
    (folder/(stem+'_animated.bbmodel')).write_text(json.dumps(data,indent=2)+'\n')
    (folder/'deployment.animation.json').write_text(json.dumps(clip,indent=2)+'\n')
    # Validate bone UUIDs, complete 30 Hz channels, final queue spacing and hinged pivot.
    bone_ids={gate['uuid'],*(g['uuid'] for g in cart_groups.values())}
    assert set(clip['animators'])==bone_ids
    key_ids=[k['uuid'] for v in clip['animators'].values() for k in v['keyframes']]
    assert len(key_ids)==len(set(key_ids))
    assert abs(poses(4,n)[0])<1e-9
    for i in range(n-1):assert abs(poses(4,n)[1][i]['position'][2]-1.5)<1e-9
    assert poses(.65,n)[0]==90 and poses(.65,n)[1][n-1]['position']==[0,0,0]
    gate_corners=np.array([[-.58,.42,.575],[-.58,.49,.645]])*16+[0,0,1.5*(n-1)*16]
    # Left gate edge remains within hinge width throughout rotation, avoiding a floating hatch.
    for angle in [0,30,60,90]:
        rotated=(gate_corners-gate_origin)@mines.matrix([0,0,angle]).T+gate_origin
        assert np.max(np.linalg.norm((rotated-gate_origin)[:,:2],axis=1))<1
    if os.environ.get('MINE_ANIMATION_METADATA_ONLY')=='1':
        assert (folder/'deployment.gif').exists()
        return
    base_world=mines.world_points
    current=[0.0]
    def world(part):
        pts=base_world(part);g,m=poses(current[0],n)
        if part['group']==gate_name:return (pts-gate_origin)@mines.matrix([0,0,g]).T+gate_origin
        for i in range(n):
            if part['group'].startswith(f'cart_{i}_'):
                pivot=np.array([0,.28,i*1.5])*16;pose=m[i]
                return (pts-pivot)@mines.matrix(pose['rotation']).T+pivot+np.array(pose['position'])*16
        return pts
    core.BOXES[:]=boxes;core.world_points=world
    # Fixed camera bounds include the outgoing cart, so the preview cannot jump with motion.
    current[0]=0;start=np.concatenate([world(part) for part in boxes])
    current[0]=4;end=np.concatenate([world(part) for part in boxes]);frame=np.concatenate([start,end])
    frames=[]
    for j in range(101):
        current[0]=j/25
        pic=core.render(im,[1,.65,1.15],900,560,horizontal=False,framing_points=frame)
        draw=ImageDraw.Draw(pic)
        draw.text((22,12),f'MODULAR MINE RAIL / {n} SECTIONS / {j/25:.2f}s',font=core.font(21),fill='#e4edef')
        draw.text((22,530),'ART ANIMATION: OPEN > ROLL OUT > FALL > ADVANCE > CLOSE',font=core.font(16),fill='#abc8d2')
        frames.append(pic)
    core.world_points=base_world
    frames[0].save(folder/'deployment.gif',save_all=True,append_images=frames[1:],duration=40,loop=0,optimize=False)
    frames[40].save(folder/'deployment_frame.png')
    (folder/'animation_validation.json').write_text(json.dumps(dict(bone_links='PASS',sampling_hz=30,
        hinge_pivot='PASS',queue_spacing='PASS',preview_fps=25,duration_seconds=4,game_physics='NOT_IMPLEMENTED',
        blockbench_gui='NOT_RUN'),indent=2)+'\n')

def main():
    core.world_points=mines.world_points
    modules={
        'mine_rail_rear':('MINE RAIL / REAR MODULE','ModelMineRailRear',lambda:module('rear')),
        'mine_rail_extension':('MINE RAIL / 1.5 BLOCK EXTENSION','ModelMineRailExtension',lambda:module('extension')),
        'mine_rail_release':('MINE RAIL / RELEASE MODULE','ModelMineRailRelease',lambda:module('release')),
        'mine_rail_short':('MINE RAIL / TWO MODULES','ModelMineRailShort',lambda:assembled(2)),
        'mine_rail_extended':('MINE RAIL / FOUR MODULES','ModelMineRailExtended',lambda:assembled(4)),
    }
    reports={}
    for stem,(title,clazz,fn) in modules.items():
        art.EXTRA[stem]=(title,clazz);setattr(art,stem,fn)
        boxes,im,result=art.build(stem);reports[stem]=result
        if stem in ('mine_rail_short','mine_rail_extended'):animation(stem,2 if stem.endswith('short') else 4,boxes,im)
    # Structural join checks: all module rail endpoints meet on the same X/Y section.
    for kind in ('rear','extension','release'):
        core.BOXES.clear();module(kind)
        rail=[p for p in core.BOXES if p['group']=='rail']
        assert len(rail)==6
        for p in rail:assert p['lo'][2]==-12 and p['hi'][2]==12
    (OUT/'modular_rail.json').write_text(json.dumps(dict(module_length_blocks=1.5,
        assembly='rear + zero or more extension + release; module centres 1.5 blocks apart along +Z',
        connections='rail endpoints at local Z +/-12 model units; same X/Y profile',
        origin='deck contact Y=0',state='MODEL_AND_ANIMATION_ONLY; no runtime assembly controller',
        seam_check='PASS',assets=reports),indent=2)+'\n')

if __name__=='__main__':main()
