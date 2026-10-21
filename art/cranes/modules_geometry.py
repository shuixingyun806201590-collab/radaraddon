"""Three independent modules. Executed after the existing cube/export helpers."""
e=[]
# One block, two parallel I beams joined by two timber sleepers.
for z in (1,11):
    C(e,(0,0,z),(16,2,z+4),'wood',name='timber_sleeper')
    for x in (.5,6,9,14.5):
        C(e,(x,2.02,z+.7),(x+.9,2.45,z+1.6),'dark',name='rail_clamp_bolt')
for x in (3,13):
    C(e,(x-1.75,2,0),(x+1.75,2.8,16),'steel',name='i_beam_lower_flange')
    C(e,(x-.45,2.8,0),(x+.45,5.2,16),'dark',name='i_beam_web')
    C(e,(x-1.75,5.2,0),(x+1.75,6,16),'steel',name='i_beam_running_head')
save('crane_track_1',e,body='crane_brown',contract={'dimensions_blocks_xyz':[1,1,1],
    'length_axis':'Z','mounting_face':'DOWN','travel_axis':'Z bidirectional',
    'rail_centers_x_px':[3,13],'running_surface_y_px':6,'visible_height_px':6,
    'size_note':'One block placement footprint; visible timber + rail height is only 6/16 block.',
    'rotations':{'floor':{'x':0,'y':[0,90,180,270]},'ceiling':{'x':180,'y':[0,90,180,270]}},
    'placement_note':'Single block dual I beams with timber sleepers; invert around block center.'})

e=[]
# Rail bogie: upper central block is the anchor. Wheel layer below it.
# Pixel-stepped trapezoidal deck, wide at wheel side and tapered towards its top.
for layer in range(4):
    inset=layer*.5
    for z in (-16,0,16):
        C(e,(inset,layer,max(z,-16+inset)),(16-inset,layer+1,min(z+16,32-inset)),'body',name='tapered_main_frame')
for z in (-16,0,16):
    for x in (.3,14):C(e,(x,-1.5,z),(x+1.7,0,z+16),'dark',name='underframe_side')
    C(e,(2,4,max(z,-14)),(14,5,min(z+16,30)),'steel',name='frame_top_plate')
for z in (-16,30):C(e,(0,0,z),(16,.8,z+2),'dark',name='end_crossmember')
# Taper the formerly rectangular upper mount as well, with a smaller cap.
for layer in range(9):
    inset=layer*.25
    C(e,(2+inset,5+layer,inset),(14-inset,6+layer,16-inset),'body',name='trapezoid_mount')
C(e,(4,14,2),(12,16,14),'steel',name='gantry_mount_plate')
for x in (4.6,10.5):
    for z in (2.7,12):C(e,(x,15.7,z),(x+.9,16,z+.9),'dark',name='mount_bolt')
def wheel(x0,x1,cy,cz,r,texture,name):
    # A stepped circular profile, built entirely from legal Java cubes.
    bands=[(-1,-.83,.5),(-.83,-.5,.83),(-.5,.5,1),(.5,.83,.83),(.83,1,.5)]
    for a,b,w in bands:C(e,(x0,cy+a*r,cz-w*r),(x1,cy+b*r,cz+w*r),texture,name=name)
for z in (-8,8,24):
    C(e,(2,-6.7,z-.7),(14,-5.3,z+.7),'steel',name='wheelset_axle')
    for x0,x1,face in ((.5,4.8,.25),(11.2,15.5,15.5)):
        wheel(x0,x1,-6,z,4,'steel','steel_rail_wheel')
        wheel(face,face+.25,-6,z,2.8,'dark','recessed_wheel_face')
        wheel(face-.1,face+.35,-6,z,1.25,'steel','wheel_hub')
    # Bearings and their pillars are on the inboard side of each wheel.
    # Keep a 0.3 px lateral gap to the tyre, rather than cutting across its face.
    for x in (5.1,9.3):
        C(e,(x,-6,z-1.5),(x+1.6,0,z+1.5),'body',name='axlebox_hanger')
        C(e,(x,-7.2,z-1.2),(x+1.6,-4.8,z+1.2),'dark',name='bearing_cap')
        for y in (-1.5,-.8,-.1):C(e,(x,y,z-4),(x+1.6,y+.4,z+4),'steel',name='leaf_spring')
# Continuous vertical UV across the tapered layers avoids a bright paint edge
# on every narrow strip; small geometric steps preserve the pixel-art silhouette.
for part in e:
    if part['name'] in ('tapered_main_frame','trapezoid_mount'):
        for face in ('north','south','east','west'):
            part['faces'][face]['uv'][1]=2+(14-part['to'][1])*.7
            part['faces'][face]['uv'][3]=2+(14-part['from'][1])*.7
        part['faces']['up']['uv']=[1,3,15,13]
save('crane_bogie',e,contract={'role':'gantry travelling rail bogie',
    'dimensions_blocks_xyz':[1,1.625,3],'dimensions_user_width_length_height':[1,3,1.625],
    'visual_envelope_px':[[0,-10,-16],[16,16,32]],
    'assembled_with_track_envelope_px':[[0,-16,-16],[16,16,32]],
    'assembled_dimensions_blocks_xyz':[1,2,3],
    'anchor_block_px':[[0,0,0],[16,16,16]],'anchor_description':'upper layer, middle block along length',
    'collision_box_px':[[0,0,-16],[16,16,32]],'collision_dimensions_blocks_xyz':[1,1,3],
    'collision_note':'Upper layer only; lower wheel layer is visual. Integration must implement this box.',
    'rail_anchor_offset_blocks':[0,-1,0],'rail_segment_z_offsets_blocks':[-1,0,1],
    'wheel_centers_px':[[x,-6,z] for z in (-8,8,24) for x in (3,13)],
    'axle_count':3,'wheel_count':6,'inboard_support_wheel_clearance_px':.3,
    'wheel_contact_y_px':-10,'gantry_attachment_px':[8,16,8],
    'travel_axis':'Z','rotations':{'x':[0,180],'y':[0,90,180,270]}})

e=[]
# Independent geared electric drive, shaft on NORTH. No built-in trolley.
for x in (2,11):
    C(e,(x,0,3),(x+3,2,14),'dark',name='motor_foot')
    for z in (4,12):C(e,(x+.9,2.02,z),(x+2.1,2.6,z+1),'steel',name='foot_bolt')
C(e,(3,3,6),(13,11,13.5),'steel',name='motor_body')
C(e,(4,2,6),(12,3,13.5),'steel',name='lower_chamfer')
C(e,(4,11,6),(12,12,13.5),'steel',name='upper_chamfer')
for z in (6.5,8,9.5,11,12.5):
    C(e,(2.6,3.2,z),(3,10.8,z+.35),'dark',name='cooling_fin_left')
    C(e,(13,3.2,z),(13.4,10.8,z+.35),'dark',name='cooling_fin_right')
    C(e,(4.2,12,z),(11.8,12.4,z+.35),'dark',name='cooling_fin_top')
C(e,(3.5,3,13.6),(12.5,11,15),'dark',name='fan_guard')
for x in (4.3,6.3,8.3,10.3):C(e,(x,4,15.03),(x+.7,10,15.35),'steel',name='fan_guard_rib')
C(e,(4.5,12.4,8),(11.5,15,12),'body',name='terminal_box')
C(e,(5,15,8.5),(11,15.5,11.5),'dark',name='terminal_lid')
C(e,(2,2,2),(14,12,5.9),'body',name='gearbox')
C(e,(4,4,1),(12,10,2),'dark',name='output_bearing')
C(e,(6.2,5.2,0),(9.8,8.8,1),'steel',name='keyed_shaft')
C(e,(7.4,8.8,0),(8.6,9.4,.8),'dark',name='shaft_key')
for x in (3,12):
    for y in (3,10):C(e,(x,y,1.7),(x+1,y+1,2),'steel',name='gearbox_bolt')
C(e,(4,4.5,5.94),(12,5.8,6.08),'warning',name='gearbox_warning')
save('crane_motor',e,contract={'dimensions_blocks_xyz':[1,1,1],
    'shaft_direction':'NORTH (-Z)','shaft_center_px':[8,7,0],
    'mounting_face':'DOWN','rotations':{'x':[0,180],'y':[0,90,180,270]},
    'drive_note':'Visual shaft connector only; no mechanical gameplay assumed.'})

(R/'mount_contract.json').write_text(json.dumps(contracts,ensure_ascii=False,indent=2),encoding='utf8')
(R/'preview/models.json').write_text(json.dumps(all_models,ensure_ascii=False),encoding='utf8')
errors=[]
for name,m in all_models.items():
    for el in m['elements']:
        if not all(-16 <= a < b <= 32 for a,b in zip(el['from'],el['to'])):errors.append(name+': bounds/volume')
        if set(el['faces'])!=set(faces):errors.append(name+': faces')
        for f in el['faces'].values():
            if not all(0<=v<=16 for v in f['uv']):errors.append(name+': uv')
    for ref in m['textures'].values():
        im=Image.open(TEX/(ref.split('/')[-1]+'.png')).convert('RGBA')
        if im.size!=(16,16) or im.getextrema()[3]!=(255,255):errors.append(name+': texture')
(R/'validation.json').write_text(json.dumps({'models':{k:len(v['elements']) for k,v in all_models.items()},'errors':errors},indent=2),encoding='utf8')
assert not errors,errors
# Check the exported surfaces in the mounting pose used by the viewer.
hits=[]
for zoff in (-16,0,16):
    for rail in all_models['crane_track_1']['elements']:
        offset=[0,-16,zoff]
        lo=[rail['from'][i]+offset[i] for i in range(3)]
        hi=[rail['to'][i]+offset[i] for i in range(3)]
        for bogie in all_models['crane_bogie']['elements']:
            overlap=[min(hi[i],bogie['to'][i])-max(lo[i],bogie['from'][i]) for i in range(3)]
            if all(v>.01 for v in overlap):hits.append([rail['name'],bogie['name'],overlap])
(R/'preview/assembly-check.json').write_text(json.dumps({
    'rail_offsets_px':[[0,-16,-16],[0,-16,0],[0,-16,16]],
    'solid_intersections':hits,'anchor_block':'upper middle',
    'collision_box_px':contracts['crane_bogie']['native_orientation']['collision_box_px'],
    'inversion':'Apply same rigid transform to both parts; clearance is preserved.',
},indent=2),encoding='utf8')
assert not hits,hits
bogie=all_models['crane_bogie']['elements']
supports=[p for p in bogie if p['name'] in ('axlebox_hanger','bearing_cap','leaf_spring','underframe_side')]
wheels=[p for p in bogie if p['name'] in ('steel_rail_wheel','recessed_wheel_face','wheel_hub')]
support_hits=[]
for a in supports:
    for b in wheels:
        if all(min(a['to'][i],b['to'][i])-max(a['from'][i],b['from'][i])>.001 for i in range(3)):
            support_hits.append([a['name'],b['name']])
(R/'preview/wheel-clearance-check.json').write_text(json.dumps({
    'axles':3,'wheels':6,'support_wheel_intersections':support_hits,
    'design_lateral_gap_px':.3,'axle_hub_contact':'intentional mechanical connection',
},indent=2),encoding='utf8')
assert not support_hits,support_hits
print(json.dumps({'models':list(all_models),'errors':errors}))
