"""Create (0.5.1) and Create Big Cannons (5.8) pieces for the city prototype: real block ids of the two mods this project
already builds against, laid out the way the mods assemble them (a cannon on its mount: breech, chambers, barrels in a line;
autocannon breech, recoil spring, barrels; shafts with cogwheels; belts; a boiler with steam engines; windmill sails)."""
import city_proto2 as v2
from city_proto2 import N, E, S, W

DIR = {N: (0, -1), E: (1, 0), S: (0, 1), W: (-1, 0)}
CB = 'createbigcannons:'
CR = 'create:'


def along(x, z, d, k):
    dx, dz = DIR[d]
    return x + dx * k, z + dz * k


def big_cannon(Wd, x, y, z, d, material='built_up_steel', chambers=2, barrels=6, breech='steel_screw_breech', mount=True):
    """A big cannon pointing d, assembled on a cannon mount at (x, y, z): the chamber stands on the mount, the breech behind,
    the barrels ahead (CBC builds the cannon from these blocks in one line along its axis)."""
    if mount: Wd.set(x, y, z, CB + 'cannon_mount')
    cy = y + 1 if mount else y
    bx, bz = along(x, z, d, -1)
    Wd.set(bx, cy, bz, CB + breech, 'chamberh', d)
    for k in range(chambers):
        cx, cz = along(x, z, d, k)
        Wd.set(cx, cy, cz, CB + '%s_cannon_chamber' % material, 'chamberh', d)
    for k in range(chambers, chambers + barrels):
        cx, cz = along(x, z, d, k)
        Wd.set(cx, cy, cz, CB + '%s_cannon_barrel' % material, 'barrelh', d)
    return along(x, z, d, chambers + barrels - 1)


def autocannon(Wd, x, y, z, d, material='steel', barrels=3, mount=True):
    """An autocannon on a mount: breech, recoil spring, barrels."""
    if mount: Wd.set(x, y, z, CB + 'cannon_mount')
    cy = y + 1 if mount else y
    Wd.set(x, cy, z, CB + '%s_autocannon_breech' % material, 'pipe', d)
    sx, sz = along(x, z, d, 1)
    Wd.set(sx, cy, sz, CB + '%s_autocannon_recoil_spring' % material, 'pipe', d)
    for k in range(2, 2 + barrels):
        bx, bz = along(x, z, d, k)
        Wd.set(bx, cy, bz, CB + '%s_autocannon_barrel' % material, 'shafth', d)


def field_gun(Wd, x, y, z, d, material='cast_iron', barrels=2):
    """A cannon on a wheeled carriage: the cannon end (cascabel) behind, a chamber over the carriage, barrels ahead."""
    Wd.set(x, y, z, CB + 'cannon_carriage', 'carriage', d)
    ex, ez = along(x, z, d, -1)
    Wd.set(ex, y + 1, ez, CB + '%s_cannon_end' % material, 'cend', d)
    Wd.set(x, y + 1, z, CB + '%s_cannon_chamber' % material, 'chamberh', d)
    for k in range(1, 1 + barrels):
        bx, bz = along(x, z, d, k)
        Wd.set(bx, y + 1, bz, CB + '%s_cannon_barrel' % material, 'barrelh', d)


def ammo_rack(Wd, x0, y, z0, n, d, rng):
    """Shells and propellant standing on end along a wall: HE / AP / shrapnel shells, big cartridges, powder charges."""
    for k in range(n):
        x, z = along(x0, z0, d, k)
        r = rng.random()
        if r < .45: Wd.set(x, y, z, CB + rng.choice(['he_shell', 'he_shell', 'ap_shell', 'shrapnel_shell']), 'shell')
        elif r < .8: Wd.set(x, y, z, CB + 'big_cartridge', 'shell')
        else: Wd.set(x, y, z, CB + 'powder_charge', 'shell')


def shaft_line(Wd, x0, y, z0, d, n, cog_at=(), large_at=()):
    """A horizontal line shaft along d with cogwheels at the given steps."""
    for k in range(n):
        x, z = along(x0, z0, d, k)
        if k in large_at: Wd.set(x, y, z, CR + 'large_cogwheel', 'lcog', d)
        elif k in cog_at: Wd.set(x, y, z, CR + 'cogwheel', 'cog', d)
        else: Wd.set(x, y, z, CR + 'shaft', 'shafth', d)


def belt(Wd, x0, y, z0, d, n, rng, items=('barrel', 'spruce_planks', None, None)):
    """A belt conveyor at bench height (the belt top is the block top) with goods riding on it."""
    for k in range(n):
        x, z = along(x0, z0, d, k)
        Wd.set(x, y, z, CR + 'belt', 'belt', d)
        it = rng.choice(items)
        if it and 0 < k < n - 1: Wd.set(x, y + 1, z, it, 'cake')


def boiler(Wd, x0, y, z0, w, h, engine_side=S):
    """A Create steam boiler: a w x w fluid tank h high over blaze burners, steam engines on one face driving a shaft with a
    large cogwheel (and a valve and pipe into the tank)."""
    for x in range(x0, x0 + w):
        for z in range(z0, z0 + w):
            Wd.set(x, y, z, CR + 'blaze_burner', 'basin')
            for yy in range(y + 1, y + 1 + h):
                window = (yy - y) % 3 == 2 and (x in (x0, x0 + w - 1) or z in (z0, z0 + w - 1))
                Wd.set(x, yy, z, CR + ('fluid_tank_window' if window else 'fluid_tank'))
    dx, dz = DIR[engine_side]
    for k in range(w):
        if engine_side in (N, S):
            ex, ez = x0 + k, (z0 - 1 if engine_side == N else z0 + w)
        else:
            ex, ez = (x0 - 1 if engine_side == W else x0 + w), z0 + k
        Wd.set(ex, y + 2, ez, CR + 'steam_engine', 'pipe', engine_side)
        sx, sz = ex + dx, ez + dz
        Wd.set(sx, y + 2, sz, CR + ('large_cogwheel' if k == w // 2 else 'shaft'), 'lcog' if k == w // 2 else 'shafth', engine_side)
    px, pz = (x0 + w, z0 + w // 2) if engine_side in (N, S) else (x0 + w // 2, z0 + w)
    for yy in range(y + 1, y + h): Wd.set(px, yy, pz, CR + 'fluid_pipe', 'wallpost')
    Wd.set(px, y + h, pz, CR + 'fluid_valve', 'pipe', N)


def press_line(Wd, x0, y, z0, d, n, rng):
    """A press line: depots under mechanical presses on a casing frame, a shaft over the presses."""
    for k in range(n):
        x, z = along(x0, z0, d, k)
        Wd.set(x, y, z, CR + 'depot', 'basin')
        if k % 2 == 0:
            Wd.set(x, y + 2, z, CR + 'mechanical_press')
            Wd.set(x, y + 1, z, 'iron_block', 'chain')
        else:
            Wd.set(x, y + 2, z, CR + 'andesite_casing')
        Wd.set(x, y + 3, z, CR + 'shaft', 'shafth', d)


def mixer_station(Wd, x, y, z):
    Wd.set(x, y, z, CR + 'basin', 'basin')
    Wd.set(x, y + 1, z, 'iron_block', 'chain')
    Wd.set(x, y + 2, z, CR + 'mechanical_mixer')
    Wd.set(x, y + 3, z, CR + 'cogwheel', 'cogv')


def windmill_sails(Wd, cx, cy, cz, d, r=6):
    """Windmill bearing facing d with four sail arms of white sails and frames, the way Create windmills are built."""
    Wd.set(cx, cy, cz, CR + 'windmill_bearing', 'chamberh', d)
    fx, fz = along(cx, cz, d, 1)
    ax = 'x' if d in (N, S) else 'z'
    Wd.set(fx, cy, fz, CR + 'sail_frame', 'pane', d)
    for k in range(1, r + 1):
        for (u, v) in ((k, 0), (-k, 0), (0, k), (0, -k)):
            for off in (-1, 0, 1):
                # each arm is three wide; the middle strip is frame, the sides canvas
                uu, vv = (u, v + off) if u else (u + off, v)
                if abs(uu) > r or abs(vv) > r: continue
                x, z = (fx + uu, fz) if ax == 'x' else (fx, fz + uu)
                blk = CR + ('sail_frame' if off == 0 or k == r else 'white_sail')
                Wd.set(x, cy + vv, z, blk, 'pane', d)


def gantry_crane(Wd, x0, x1, y, z, rng, hooks=2):
    """A travelling crane under a roof: a girder beam across with rope pulleys, ropes and magnets hanging down."""
    for x in range(x0, x1 + 1): Wd.set(x, y, z, CR + 'metal_girder', 'girderh', E)
    for k in range(hooks):
        hx = x0 + (x1 - x0) * (k + 1) // (hooks + 1)
        Wd.set(hx, y - 1, z, CR + 'rope_pulley')
        drop = rng.randint(2, 4)
        for yy in range(y - 1 - drop, y - 1): Wd.set(hx, yy, z, CR + 'rope', 'chain')
        Wd.set(hx, y - 2 - drop, z, CR + 'pulley_magnet', 'slabtop')


def traffic_cones(Wd, pts, y_of):
    for (x, z) in pts: Wd.set(x, y_of(x, z), z, CB + 'traffic_cone', 'cross')
