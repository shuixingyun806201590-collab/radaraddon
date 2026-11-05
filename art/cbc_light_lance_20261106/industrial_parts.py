"""Rectilinear early-industrial cannon silhouette; all new weapon parts are cuboids."""
import build_laser as prior
import modular_parts
s=prior.s;p=prior.parts

def square_tube(m,name,r,z0,z1,parent,style):
    return m.box(name,(-r,2.5-r,z0),(r,2.5+r,z1),parent,style)

def square_frame(m,name,r,inner,z0,z1,parent,style):
    # Four cuboids, with a shared front texture instead of individual bright outlines.
    rects=[(-r,2.5+inner,r,2.5+r),(-r,2.5-r,r,2.5-inner),
           (-r,2.5-inner,-inner,2.5+inner),(inner,2.5-inner,r,2.5+inner)]
    u,v,U,V=m.atlas.tile('frame',round(r*32),round(r*32))
    for i,(x0,y0,x1,y1) in enumerate(rects):
        e=m.box(name+'_'+str(i),(x0,y0,z0),(x1,y1,z1),parent,style)
        e['faces']['north']['uv']=[u+(r-x1)/(2*r)*(U-u),v+(2.5+r-y1)/(2*r)*(V-v),u+(r-x0)/(2*r)*(U-u),v+(2.5+r-y0)/(2*r)*(V-v)]

def build(m,g,radiator_count=1,guide_count=1):
    assert isinstance(radiator_count,int) and radiator_count>=1
    assert isinstance(guide_count,int) and guide_count>=0
    # Machined trunnion housing encloses the original CBC axle; no new base.
    m.box('receiver_spine',(-.42,2.10,-.65),(.42,2.92,.68),g,'cast')
    m.box('rear_machine_case',(-.42,2.04,.48),(.42,3.04,1.60),g,'cast')
    m.box('rear_lid',(-.44,3.01,.48),(.44,3.13,1.62),g,'armor')
    m.box('receiver_bottom_shoe',(-.30,1.98,-.5),(.30,2.20,1.56),g,'iron')
    # Modular cooling and guide blocks. Only the muzzle translates with added blocks.
    for i in range(radiator_count):modular_parts.radiator(m,g,i)
    for i in range(guide_count):modular_parts.guide(m,g,i,radiator_count)
    dz=-(radiator_count+guide_count-2)
    muzzle=m.group('muzzle_module',g,origin=(0,2.5,-3.0+dz))
    square_frame(m,'tube_front',.41,.34,-3.50+dz,-2.50+dz,muzzle,'tube')
    m.box('muzzle_keel',(-.28,2.00,-3.18+dz),(.28,2.18,-2.5+dz),muzzle,'iron')
    focus=m.group('focus',muzzle,origin=(0,2.5,-3.05+dz))
    square_frame(m,'muzzle_plate',.45,.34,-3.54+dz,-3.40+dz,muzzle,'steel')
    square_frame(m,'lens_inner_seat',.34,.31,-3.31+dz,-3.13+dz,focus,'dark')
    square_tube(m,'pixel_focus_lens',.309,-3.16+dz,-3.15+dz,focus,'glass')
    m.box('front_sight_base',(-.075,2.90,-3.25+dz),(.075,3.01,-3.08+dz),muzzle,'iron')
    m.box('rear_sight_block',(-.09,2.91,-.45),(.09,3.06,-.27),g,'iron')
    # Rear external radiators with visible fins and joined upper/lower manifolds.
    for sign in [-1,1]:
        x0,x1=sorted([sign*.39,sign*.82])
        m.box(f'radiator_upper_{sign}',(x0,2.81,.69),(x1,2.97,1.45),g,'cast')
        m.box(f'radiator_lower_{sign}',(x0,2.12,.69),(x1,2.28,1.45),g,'cast')
        for i in range(7):
            z=.73+i*.105
            m.box(f'radiator_fin_{sign}_{i}',(x0,2.24,z),(x1,2.85,z+.045),g,'fin')
        # Vertical inlet/outlet and visible right-angle unions complete each pipe run.
        x=sign*.34
        m.box(f'coolant_front_vertical_{sign}',(x-.055,2.88,-.50),(x+.055,3.10,-.40),g,'pipe')
        m.box(f'coolant_longitudinal_{sign}',(x-.05,3.05,-.45),(x+.05,3.15,1.08),g,'pipe')
        m.box(f'coolant_rear_vertical_{sign}',(x-.05,2.95,1.03),(x+.05,3.13,1.13),g,'pipe')
        for j,z in enumerate([-.42,1.08]):
            m.box(f'pipe_union_{sign}_{j}',(x-.08,3.05,z-.08),(x+.08,3.21,z+.08),g,'steel')
        # Short fixed saddles secure the pipes to the rear lid.
        m.box(f'pipe_saddle_{sign}',(x-.08,3.00,.82),(x+.08,3.12,.94),g,'iron')
    # One analog gauge on the upper rear, with a recessed mechanical fan below it.
    m.box('gauge_case',(-.32,2.71,1.59),(-.06,2.97,1.66),g,'steel')
    m.box('gauge_face',(-.295,2.735,1.658),(-.085,2.945,1.669),g,'dial')
    m.box('fan_recess',(-.245,2.155,1.60),(.245,2.645,1.63),g,'dark')
    for i,(x0,y0,x1,y1) in enumerate([(-.25,2.61,.25,2.65),(-.25,2.15,.25,2.19),(-.25,2.19,-.21,2.61),(.21,2.19,.25,2.61)]):
        m.box('fan_rim_'+str(i),(x0,y0,1.60),(x1,y1,1.71),g,'steel')
    fan=m.group('cooling_fan',g,origin=(0,2.40,1.655))
    m.box('fan_hub',(-.055,2.345,1.63),(.055,2.455,1.68),fan,'steel')
    for i in range(4):
        m.box(f'fan_blade_{i}',(-.04,2.42,1.64),(.04,2.59,1.67),fan,'iron',rotation=(0,0,i*90),origin=(0,2.40,1.655))
    m.box('lever_shaft',(.39,2.48,.35),(.73,2.60,.47),g,'steel')
    lever=m.group('focus_lever',g,origin=(.72,2.54,.41))
    m.box('lever_hub',(.68,2.48,.35),(.76,2.60,.47),lever,'steel')
    m.box('lever_arm',(.695,2.54,.385),(.745,2.76,.435),lever,'iron')
    m.box('lever_grip',(.68,2.73,.32),(.76,2.80,.50),lever,'dark')
    # No central jewel or round emitter: two rectangular edge strips only.
    charge=m.group('charge',focus,origin=(0,2.5,-3.17+dz))
    for side in [-1,1]:
        y=2.5+side*.275
        m.box('charge_edge_'+str(side),(-.20,y-.012,-3.172+dz),(.20,y+.012,-3.163+dz),charge,'energy')

def motion(d):
    def add(name,length,streams,loop='hold'):
        a=s.rig.clip(d,name,length,streams);a['loop']=loop;return a
    dark={'charge':{'scale':[(0,[.001]*3)]}}
    add('aim',6,{'yaw':{'rotation':[(0,[0,-25,0]),(3,[0,25,0]),(6,[0,-25,0])]},'pitch':{'rotation':[(0,[0,0,0]),(3,[20,0,0]),(6,[0,0,0])]},**dark},'loop')
    add('charge',1.8,{'focus':{'position':[(0,[0,0,0]),(1.8,[0,0,-.08])]},'focus_lever':{'rotation':[(0,[0,0,0]),(1.8,[35,0,0])]},'charge':{'scale':[(0,[.001]*3),(1.8,[1]*3)]}})
    add('fire',.6,{'focus':{'position':[(0,[0,0,-.08])]},'charge':{'scale':[(0,[1]*3),(.15,[1.2]*3),(.45,[1]*3),(.6,[.001]*3)]}})
    add('cool',2.6,{'cooling_fan':{'rotation':[(0,[0,0,0]),(2.6,[0,0,1080])]},'focus':{'position':[(0,[0,0,-.08]),(2.6,[0,0,0])]},'focus_lever':{'rotation':[(0,[35,0,0]),(2.6,[0,0,0])]},**dark})
    return add('demonstration',8,{
        'yaw':{'rotation':[(0,[0,-15,0]),(1.5,[0,8,0]),(5.8,[0,8,0]),(8,[0,-15,0])]},
        'pitch':{'rotation':[(0,[0,0,0]),(1.5,[12,0,0]),(5.8,[12,0,0]),(8,[0,0,0])]},
        'focus':{'position':[(0,[0,0,0]),(1.5,[0,0,0]),(3.2,[0,0,-.08]),(5,[0,0,-.08]),(6,[0,0,0]),(8,[0,0,0])]},
        'focus_lever':{'rotation':[(0,[0,0,0]),(1.5,[0,0,0]),(3.2,[35,0,0]),(5,[35,0,0]),(6,[0,0,0]),(8,[0,0,0])]},
        'cooling_fan':{'rotation':[(0,[0,0,0]),(4.4,[0,0,0]),(6.8,[0,0,1080]),(8,[0,0,1080])]},
        'charge':{'scale':[(0,[.001]*3),(1.6,[.001]*3),(3.2,[1]*3),(3.3,[1.2]*3),(4.3,[1]*3),(4.5,[.001]*3),(8,[.001]*3)]}},'loop')
