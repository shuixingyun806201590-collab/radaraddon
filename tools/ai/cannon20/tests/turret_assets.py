"""Check the complete held item against all four articulated parts in model pixels."""
from math import isclose

NAME = 'belly_turret_cannon_30mm'


def check(resources):
    r = resources
    skin = r.NS+'block/'+NAME
    # The supplied mounting plate spans Z 1.93 to 14.07 px, centred on Z 8.
    parts = {'': (-6.07, 6.07), '_yaw': (-13.46494, 8.69611),
             '_pitch': (-6.21, 6.61), '_barrel': (-33.8, -5.63)}
    folder = r.ASSETS/'models/block'
    total = 0
    for suffix, span in parts.items():
        key = NAME+suffix
        model = r.load(folder/(key+'.json'))
        r.require(model['automatic_culling'] is False, key+': moving faces require explicit winding')
        total += r.mesh(model,key,skin,span)
    held = r.load(r.ASSETS/f'models/item/{NAME}.json')
    r.require(total == r.mesh(held['base'],NAME+'_whole',skin,(-33.8, 8.69611)), 'partial turret in inventory')
    r.png(NAME)
    meta = r.load(r.ASSETS/f'textures/block/{NAME}.png.mcmeta')
    r.require(meta['texture']['blur'] is False,'turret filtering')

    def points(suffix):
        return [tuple(float(v)*16 for v in line.split()[1:4])
                for line in r.read(folder/(NAME+suffix+'.obj')).splitlines() if line.startswith('v ')]
    end = [(x,y) for x,y,z in points('_barrel') if abs(z+25.8)<.0001]
    r.require(len(end)==16, 'expected two open concentric muzzle rims')
    for i,c in enumerate((8,5.2)):
        r.require(isclose(sum(p[i] for p in end)/len(end), c, abs_tol=.0001), 'muzzle centre moved')
    r.require(isclose(max(y for x,y,z in points('')),16,abs_tol=.0001),'mount not flush with ceiling')
    # Cap centres and the small nose rim all occur on the +X side of the yoke.
    verts = {tuple(round(c*10000) for c in p) for p in points('_yaw')}
    def rim(x,y,z,rad):
        return any((x+round(rad*10000)+i, y, z) in verts for i in (-1,0,1))
    rounds = [(x,y,z) for x,y,z in verts if x>110000 and (x,y,z+46000) in verts
              and rim(x,y,z,.44083177*.055) and rim(x,y,z+46000,.44083177)]
    r.require(len(rounds)==11,'belt must contain eleven complete rounds pointing towards -Z')
    r.require(max(y for x,y,z in rounds)>121000 and min(y for x,y,z in rounds)<55000,
              'belt does not reach both the race and the trunnion')
    print(f'TURRET_ASSETS PASS four moving groups, {total} faces, {len(rounds)} rounds, muzzle (8,5.2,-25.8)')


if __name__=='__main__':
    import resources
    check(resources)
