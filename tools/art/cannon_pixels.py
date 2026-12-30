"""Cannon material islands, 16 texels per block. Coordinates match the shipped meshes."""
from math import atan2, dist, pi, sqrt
from PIL import Image, ImageDraw

# Recess, joint, enamel, lip, guide rod, polished edge, case rim, case, identification band.
PAINT = ("#30353B", "#4A5058", "#6B727B", "#848D98", "#A8B1BC", "#C5CDD6",
         "#8E6A2E", "#C89B4B", "#C94A38")
GUIDE_SEAM = "#7A828C"
BRASS_EDGE = "#DFB86E"


def steel(heavy, legacy):
    sheet = Image.new("RGB", (256,256), PAINT[0])
    sheet.paste(legacy, (0,0))
    draw = ImageDraw.Draw(sheet)
    # These face UVs start at different offsets. Keep each island flat, including its
    # gutter, so adjacent facets read as one panel under the game's directional light.
    for mat in range(6):
        y = 128 + mat*21
        draw.rectangle((0,y,125,y+20), PAINT[mat])
        y = 26 + mat*17
        draw.rectangle((132,y,151,y+14), PAINT[mat])

    # The barrel is unwrapped along U. Each seat gets a single cut and a matching lip.
    draw.rectangle((132,4,251,19), PAINT[2])
    for seat in ((0,16,43,65) if heavy else (0,16)):
        x = 132 + seat
        draw.line((x,4,x,19), PAINT[1])
        draw.line((x+1,4,x+1,19), PAINT[3])

    # Cartridge UVs share the first texel at U=165. Use one continuous turned edge,
    # without changing colour between the individual facets around the cartridge.
    for mat, y in ((6,34),(7,47)):
        draw.rectangle((164,y,187,y+9), PAINT[mat])
        draw.line((165,y,165,y+9), PAINT[7] if mat == 6 else BRASS_EDGE)
    draw.line((15,86,15,96), BRASS_EDGE)
    # Use the small panels sampled by the metric unwrap, one mark per texel.
    for name, pattern in PANELS.items():
        x,y = CENTRES[name]
        for j,row in enumerate(pattern):
            for i,c in enumerate(row):
                color = GUIDE_SEAM if c == "s" else PAINT[int(c)]
                draw.point((int(x-len(row)/2)+i, int(y-len(pattern)/2)+j), color)
    return sheet


CENTRES = {"slot":(28,69), "lid":(83,66), "belt":(15,112), "stamp":(63,102),
           "latch":(111,77), "collar":(13,40), "buffer":(15,50)}
PANELS = {
    "slot": ("2222222222222222","2132222222222132","2111111111111112",
             "3100000000000013","2233333333333222","2222222222222222"),
    "lid": ("2222222222222222","2111111111111112","2433333322133342",
            "2222222222132222","2111111111111112","2233333333333322"),
    "stamp": ("22123212321232123212", "24123212321232123242",
              "22123212321232123222","22123212321232123222",
              "22123212321232123222","24123212321232123242"),
    "belt": ("040804","070707","060606","070707"),
    "latch": ("1441","1331"), "collar": ("413213","413213"),
    "buffer": ("s5444444445s", "s5444444445s"),
}


def uv(points, mat, original, front):
    if isinstance(mat, tuple):
        return original  # Interpolated from a metric face before the feed aperture was cut.
    # The longest edge defines the U axis. Signed distances within this convex face
    # give V. Model coordinates already use sixteenths, so never round a face span.
    i = max(range(len(points)), key=lambda j: dist(points[j-1], points[j]))
    a,b = points[i-1], points[i]
    length = dist(a,b)
    axis = [(q-p)/length for p,q in zip(a,b)]
    projected = []
    for p in points:
        u = sum((x-y)*d for x,y,d in zip(p,a,axis))
        projected.append((u,sqrt(max(0,dist(p,a)**2-u*u))))
    left = min(u for u,v in projected)
    width = max(u for u,v in projected) - left
    height = max(v for u,v in projected)
    seed = round(sum(7*p[0]+31*p[1]+13*p[2] for p in points)*10)%11
    if mat == "tube":
        angle = atan2(points[0][1]+points[1][1]-16, points[0][0]+points[1][0]-16)
        x,y = 132, 4+round(angle*8/pi)%16
    elif mat in (6,7):
        x,y = 165,34+(mat-6)*13+seed%8
    elif mat in range(6):
        if max(p[2] for p in points) < front+5.3 and width < 12 and height < 12:
            x,y = 132+round(min(p[2] for p in points)-front), 26+17*mat+seed%3
        else:
            x = 2+(seed*19)%max(1,120-round(width))
            y = 130+mat*21+(seed*7)%max(1,16-round(height))
    else:
        centre = CENTRES.get("belt" if mat=="belt_window" else mat)
        if centre is None:
            centre = tuple((a+b)/2 for a,b in zip(original[0],original[2]))
        x,y = round(centre[0]-width/2), round(centre[1]-height/2)
    # Centre tiny facets on the chosen pixel, translating the entire island together.
    x += max(0,1-width)/2
    y += max(0,1-height)/2
    return tuple((x+u-left,y+v) for u,v in projected)
