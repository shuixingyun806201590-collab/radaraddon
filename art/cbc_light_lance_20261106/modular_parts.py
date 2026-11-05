"""One-block, repeatable radiator cassette in the existing CBC art frame.
Rear port z=-.5-i, front port z=-1.5-i. No runtime length cap is encoded.
"""
import build_laser as prior
s=prior.s

def radiator(m,parent,index):
    lo,hi=-1.5-index,-.5-index
    group=m.group('radiator_module_'+str(index),parent,origin=(0,2.5,(lo+hi)/2))
    prefix=f'cooler_{index}_'
    def box(name,a,b,style):return m.box(prefix+name,a,b,group,style)
    # The core, keel and manifolds end exactly at each port, allowing any repeat count.
    box('core',(-.30,2.20,lo),(.30,2.80,hi),'tube')
    box('keel',(-.28,2.00,lo),(.28,2.20,hi),'iron')
    for side in [-1,1]:
        x=side*.34
        box('manifold_'+str(side),(x-.055,2.88,lo),(x+.055,2.98,hi),'pipe')
    # Longitudinal fin channels make the middle read as an engineered radiator,
    # not an unsupported stack of full-square plates obscuring the barrel.
    for side in [-1,1]:
        for j in range(3):
            x=side*(.32+j*.065)
            box(f'side_fin_{side}_{j}',(x-.018,2.14,lo+.08),(x+.018,2.86,hi-.08),'fin')
        for j in range(2):
            y=2.5+side*(.34+j*.075)
            box(f'top_bottom_fin_{side}_{j}',(-.29,y-.018,lo+.08),(.29,y+.018,hi-.08),'fin')
    # A transverse spreader anchors every fin and joins both coolant manifolds.
    box('spreader',(-.47,2.06,lo+.45),(.47,2.98,lo+.53),'cast')
    # One socket flange per module avoids a doubled collar at every seam.
    for j,(x0,y0,x1,y1) in enumerate([(-.49,2.82,.49,2.99),(-.49,2.01,.49,2.18),(-.49,2.18,-.32,2.82),(.32,2.18,.49,2.82)]):
        box('rear_flange_'+str(j),(x0,y0,hi-.07),(x1,y1,hi),'steel')
    return group

def guide(m,parent,index,radiator_count):
    lo,hi=-1.5-radiator_count-index,-.5-radiator_count-index
    group=m.group('guide_module_'+str(index),parent,origin=(0,2.5,(lo+hi)/2))
    m.box(f'guide_{index}_core',(-.41,2.09,lo),(.41,2.91,hi),group,'tube')
    m.box(f'guide_{index}_keel',(-.28,2.00,lo),(.28,2.18,hi),group,'iron')
    # Closed collar is legitimate at the rear of this solid outer guide casing.
    m.box(f'guide_{index}_collar',(-.44,2.06,hi-.07),(.44,2.94,hi),group,'steel')
    return group
