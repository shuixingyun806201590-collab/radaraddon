"""Cannon material islands, 16 texels per block. Coordinates match the shipped meshes."""
from math import atan2, dist, pi, sqrt
from PIL import Image, ImageDraw, ImageColor

# Recess, joint, enamel, lip, guide rod, polished edge, case rim, case, identification band.
PAINT = ("#181A1E", "#23272C", "#56606C", "#78818C", "#A3ACB8", "#C5CDD6",
         "#8E6A2E", "#C89B4B", "#C94A38")
GUIDE_SEAM = "#7A828C"
BRASS_EDGE = "#DFB86E"


# Each row spans a machining stroke. Offsets form stepped diagonal reflections.
GRAIN = (
    "4444222111333555", "3332221555544433", "2223333444555222", "1111333544422211",
    "2255544433331112", "4443332211155444", "3311122255544433", "1112225544433311",
)
SEAM = "#23272C"
SILVER = "#A3ACB8"
BARREL = ("#4A525C", "#505965", "#626C78", "#525C67", "#57616C", "#515A66", "#626C78", "#505965",
          "#4A525C", "#424952", "#3D434B", "#383F47", "#32373E", "#383F47", "#3D434B", "#424952")
HEAT = ("#26292E", "#2C2F38", "#353745", "#3A414D", "#434A56", "#4A525C")


def brushed(color, u, v):
    row = GRAIN[v % 8]
    level = int(row[(u + (v // 8)*5) % 16])
    gain = (0, .92, .96, 1, 1.04, 1.08)[level]
    return tuple(round(k*gain) for k in ImageColor.getrgb(color))


def steel(heavy, legacy):
    sheet = Image.new("RGB", (256,256), PAINT[0])
    sheet.paste(legacy, (0,0))
    draw = ImageDraw.Draw(sheet)
    for mat in range(6):
        # Broad faces use the longest edge as U. Keep grooves off small bevels.
        top = 128 + mat*21
        for v in range(21):
            for u in range(126):
                draw.point((u,top+v), brushed(PAINT[mat],u+mat*3,v))
        if mat == 2:
            for u in range(5,119,23):
                v = top + 4 + (u//23*5)%12
                draw.line((u,v,u+7,v), SEAM)
                draw.line((u+1,v+1,u+5,v+1), PAINT[3])
                for r in (u,u+7):
                    draw.point((r,v-1), SEAM)
        if mat == 3:
            for v in range(2,20,5):
                for u in range(v%4,120,17):
                    draw.line((u,top+v,u+5,top+v), SILVER)

        # Front device: carbon at the bore, heat tint further back, clean machined rim.
        for u in range(20):
            for v in range(15):
                shade = PAINT[mat]
                if mat == 2:
                    shade = HEAT[u] if u < len(HEAT) else PAINT[2]
                elif mat == 3:
                    shade = "#6F7782" if u < 3 else "#828B96"
                draw.point((132+u,26+17*mat+v), brushed(shade,u,v))

    # The first texel is at the rear of a barrel section, under the retaining ring.
    for v, shade in enumerate(BARREL):
        for u in range(120):
            draw.point((132+u,4+v), SEAM if u == 0 else brushed(shade,u,v))

    # Deep cuts and bright turned lips on the spring shroud and clamp bands.
    for u in range(30):
        draw.line((4+u,26,4+u,33), (SEAM,PAINT[3],PAINT[2])[u%3])
    for u in range(18):
        draw.line((4+u,36,4+u,43), (SEAM,PAINT[3],SILVER,PAINT[3])[u%4])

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
                if c == "2":
                    color = brushed(color, i, j)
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
    "latch": ("1441","1331"), "collar": ("134331","134331"),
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
        # Use the facet normal, also valid for offset bores and rotating clusters.
        dx, dy = (points[1][i]-points[0][i] for i in (0,1))
        row = round(atan2(-dx,dy)*8/pi)%16
        z = max(p[2] for p in points)
        return tuple((132+z-p[2], 4.5+row+v-height/2) for p,(_,v) in zip(points,projected))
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
