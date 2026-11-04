"""Original pixel painting: structural shading, not a copied reference texture.

Coordinates are texture-space: v grows down. No blur, random noise or baked sun.
The small fixed clusters describe local material variation, not weather simulation.
"""
from PIL import Image, ImageDraw

RAMPS = {
    'paint': ['#3e5055','#617579','#7f9192','#96a5a3','#b4bfb7','#d0d5c7'],
    'white': ['#929f9d','#b5bfba','#d1d7ce','#e1e5d9','#ececdf','#f5f2df'],
    'steel': ['#172831','#293c45','#41565e','#607780','#879b9c','#b0bbb3'],
}

def paint(style,w,h,palette):
    style,_,variant=style.partition(':');variant=int(variant or 0)
    base='white' if style.startswith(('white','radome')) else ('steel' if style.startswith(('steel','barrel')) or style=='feed' else 'paint')
    r=RAMPS[base];im=Image.new('RGBA',(w,h),palette.get(style,r[3]));d=ImageDraw.Draw(im)
    def rect(box,color):
        x,y,X,Y=box
        if x<=X and y<=Y:d.rectangle(box,fill=color)
    def raised(x,y,X,Y):
        # Raised lip: light outer upper edge, dark lower return.
        d.line((x,y,X,y),fill=r[4]);d.line((x,y,x,Y),fill=r[3])
        d.line((x,Y,X,Y),fill=r[0]);d.line((X,y+1,X,Y-1),fill=r[1])
    def recessed(x,y,X,Y):
        # Inner opening: dark under the upper lip, light lower receiving edge.
        d.line((x,y,X,y),fill=r[0]);d.line((x,y,x,Y),fill=r[1])
        if Y-y>3:d.line((x+1,y+1,X-1,y+1),fill=r[1])
        d.line((x,Y,X,Y),fill=r[4]);d.line((X,y+1,X,Y-1),fill=r[3])

    if style in ('black','amber','red'):return im
    if style=='cartridge':
        d.rectangle((0,0,w-1,h-1),fill='#a48a50')
        d.line((0,0,w-1,0),fill='#c6aa65');d.line((0,h-1,w-1,h-1),fill='#6e5d38')
        return im
    if style in ('radome_shell','radome_roof','radome_cap','white','white_light','white_dark','radome_band'):
        # The dome is one continuous shell: do NOT outline each octagonal facet.
        fill=r[3] if style!='white_dark' else r[2];d.rectangle((0,0,w-1,h-1),fill=fill)
        if style=='radome_shell' and h>=12:
            # Low contrast surface tone, and a local contact band at the base.
            rect((0,h-2,w-1,h-2),r[2]);rect((0,h-1,w-1,h-1),r[1])
            if variant in (1,4,7):rect((1,h-3,max(1,w//3),h-3),r[2])
            if variant in (2,5):
                rect((max(0,w//3),3+variant,max(0,w//3+2),3+variant),r[4])
                rect((max(0,w//3),4+variant,max(0,w//3+1),4+variant),r[4])
        elif style=='radome_roof':
            # Roof/chamfer stays clean, with broad quiet patches rather than a seam.
            if variant==2 and w>6 and h>3:rect((w//3,1,2*w//3,1),r[4])
        elif style=='radome_band':
            rect((0,0,w-1,0),r[4]);rect((0,h-1,w-1,h-1),r[0])
            if h>2:rect((0,h-2,w-1,h-2),r[1])
            for x in range(2,w-1,7):
                d.point((x,h//2),fill=r[0]);d.point((x,max(0,h//2-1)),fill=r[4])
        elif style not in ('white_dark','radome_cap') and w>=4 and h>=4:
            d.line((0,0,w-1,0),fill=r[4]);d.line((0,h-1,w-1,h-1),fill=r[1])
        return im

    if style=='lens_face':
        d.rectangle((0,0,w-1,h-1),fill=RAMPS['steel'][0]);r=RAMPS['steel']
        if w>3 and h>3:
            rect((1,1,w-2,h-2),'#315761');recessed(0,0,w-1,h-1)
            rect((2,2,w-3,max(2,h//2-1)),'#507a80');d.point((2,2),fill='#a8c3ba')
        return im
    if style=='warning':
        if w>2 and h>2:
            rect((1,1,w-2,h-2),'#c6a35b');d.line((1,h-1,w-2,h-1),fill=r[0])
            if w>4:d.line((3,1,3,h-2),fill=RAMPS['steel'][0])
        return im
    if style=='feed':
        d.rectangle((0,0,w-1,h-1),fill=RAMPS['steel'][0]);r=RAMPS['steel']
        for y in range(0,h,3):
            d.line((0,y,w-1,y),fill=r[3]);d.line((0,y+1,w-1,y+1),fill=r[1])
        return im
    if base=='steel':
        # At 2 px thickness, spend the two pixels on a readable dark/light pair.
        d.rectangle((0,0,w-1,h-1),fill=r[1] if style=='steel_dark' else r[2])
        if w>=h:
            d.line((0,0,w-1,0),fill=r[3]);d.line((0,h-1,w-1,h-1),fill=r[0])
            if h>=4:d.line((1,1,w-2,1),fill=r[4])
        else:
            d.line((0,0,0,h-1),fill=r[3]);d.line((w-1,0,w-1,h-1),fill=r[0])
        if style=='barrel_vents' and w>4:
            for x in range(2,w-1,4):d.point((x,h//2),fill=r[0])
        return im

    if style in ('panel','access','rear_panel','vents'):
        d.rectangle((0,0,w-1,h-1),fill=r[2])
        if w>=4 and h>=4:raised(0,0,w-1,h-1)
        # Short rails get a bevel; only actual broad panels get recessed fields.
        if w>=10 and h>=10:
            rect((2,2,w-3,h-3),r[3]);recessed(2,2,w-3,h-3)
            # Purposeful connected patches, leaving most of the paint quiet.
            rect((4,h-6,min(w-5,7),h-5),r[2])
            rect((max(4,w-8),5,w-5,5),r[4])
            if style in ('access','rear_panel'):
                d.line((w-5,h//2,w-4,h//2),fill=r[0])
                d.line((w-5,h//2+1,w-4,h//2+1),fill=r[4])
            for x,y in [(1,2),(w-2,h-3)]:
                d.point((x,y),fill=r[0]);d.point((x,y-1),fill=r[4])
        elif min(w,h)<=3:
            d.line((0,0,w-1,0),fill=r[4]);d.line((0,h-1,w-1,h-1),fill=r[1])
        if style in ('vents','rear_panel') and w>=8 and h>=10:
            for y in range(4,h-4,4):
                d.line((3,y,w-4,y),fill=r[0]);d.line((3,y+1,w-4,y+1),fill=r[1])
                d.line((3,y+2,w-4,y+2),fill=r[4])
        return im

    # General paint remains quiet; avoid outlining the intersecting cuboids that
    # form an octagon, which would expose construction seams as false panel gaps.
    if w>=8 and h>=8:
        rect((w//3,h-3,2*w//3,h-2),r[2]);rect((w//3+1,2,2*w//3,2),r[4])
    return im
