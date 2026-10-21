"""Three independent modules. Executed after the existing cube/export helpers."""
e=[]
# A 48 px long I rail. Split at block boundaries to preserve 16 px texel density.
for z in (-16,0,16):
    C(e,(0,13,z),(16,16,z+16),'body',name='mounting_flange')
    C(e,(7,4,z),(9,13,z+16),'dark',name='rail_web')
    C(e,(2,0,z),(14,4,z+16),'steel',name='running_flange')
    for x in (3,10.5):
        C(e,(x,4.02,z),(x+2.5,4.3,z+16),'steel',name='polished_running_surface')
    for x in (1,14):
        for zz in (z+2,z+12):
            C(e,(x,12.3,zz),(x+1,13,zz+1),'steel',name='mount_bolt')
for z in (-14,8,28):
    for x in (5.8,9):C(e,(x,4.4,z),(x+1.2,12.8,z+1),'body',name='web_stiffener')
save('crane_track_3',e,contract={'dimensions_blocks_xyz':[1,1,3],
    'length_axis':'Z','mounting_face':'UP','travel_axis':'Z bidirectional',
    'mounting_plane_px':16,'running_surface_y_px':4.3,
    'rotations':{'ceiling':{'x':0,'y':[0,90,180,270]},'floor':{'x':180,'y':[0,90,180,270]}},
    'placement_note':'Artwork only. Occupancy / collision across 3 blocks must be implemented by integration owner.'})

e=[]
# Separate rail trolley. Coupling anchor [8,16,8]. Rollers project above
# the anchor block into the track profile when assembled (see mount contract).
for x in (.1,14.3):
    C(e,(x,9,2),(x+1.6,23.2,14),'body',name='trolley_cheek')
    C(e,(x-.15,10,3),(x+1.75,12,13),'warning',name='safety_band')
for x in (3.2,10.8):
    for z in (4.2,11.8):
        # Step bevel wheel: rolling axis X. Positive, non-overlapping stepped profile.
        C(e,(x,20.4,z-1.8),(x+2,24,z+1.8),'steel',name='flanged_roller_core')
        C(e,(x,21,z-2.4),(x+2,23.4,z-1.8),'steel',name='roller_bevel')
        C(e,(x,21,z+1.8),(x+2,23.4,z+2.4),'steel',name='roller_bevel')
        C(e,(x-.5,21.6,z-.6),(x+2.5,22.8,z+.6),'dark',name='roller_axle')
C(e,(1.2,8,2),(14.8,10,14),'dark',name='load_bridge')
C(e,(3,5.5,3),(13,8,13),'body',name='suspension_bolster')
for x in (3.6,10.4):
    C(e,(x,1,6),(x+2,5.5,10),'steel',name='clevis_side')
C(e,(3.6,1,6),(12.4,2.5,10),'steel',name='clevis_bottom')
C(e,(2.6,2.2,7.4),(13.4,3.5,8.6),'dark',name='load_pin')
save('crane_slider',e,contract={'role':'rail travelling suspension trolley (user term: 滑索)',
    'travel_axis':'Z','rail_anchor_offset_blocks':[0,1,0],
    'load_attachment_px':[8,2.8,8],'roller_tread_y_px':20.4,
    'assembly_note':'Track anchor one block above slider anchor; roller bottom aligns to rail top at y=20.3 in slider coordinates. Rotate whole pair for floor mounting.',
    'rotations':{'x':[0,180],'y':[0,90,180,270]}})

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
print(json.dumps({'models':list(all_models),'errors':errors}))
