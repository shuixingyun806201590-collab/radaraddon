"""SFX-HIT-1: builds the impact / ricochet / penetration / flyby sounds from the Squad 44 v2.2 audio archive.

Usage: python3 -I art/hit_audio/build_hit_audio.py <Squad44_v2.2.zip> [repo root]
Reads only the archive entries named in RECIPES (python zipfile, nothing in the archive is executed),
mixes / filters / trims / loudness-matches them with ffmpeg, writes mono 44.1 kHz Vorbis to
src/main/resources/assets/radaraddon/sounds/hit/ and records every output in art/hit_audio/manifest.json.
Card: docs/ai/tasks/2026-11-17-sfx-hit1-impact-audio.md section 3.3.
"""
import hashlib, json, os, re, subprocess, sys, tempfile, zipfile

ARCHIVE_SHA256 = '0422f52f8e4c55df2eafd8a7c19ee98ec8d5cdfe591c188573383f92b4f1f280'
PREFIX = 'Squad 44 (v2.2) Sound, VO and Music/'
A = 'Game/Audio/Impacts/'
P = 'Game/PostScriptum/Audio/'
TARGET_LUFS = {'near': -20.0, 'mid': -22.0, 'far': -24.0}
PEAK_DBFS = -3.0
LIMIT_DBFS = -4.0   # limiter ceiling before Vorbis (encoding overshoots ~1 dB)
PEAK_CHECK = -2.6   # decoded peak accepted (card 4.3: <= -2.5 dBFS)
LUFS_TOL = 1.0     # build tolerance (card 4.3 checks +-1.5)
LIMIT_STEPS = [-4.0, -5.0, -6.0]   # never limit harder than this: keeps the transient
# transient-heavy groups (supersonic cracks, small / medium surface hits, small non-pen) have a ~20 dB crest factor:
# their loudness target is 3 dB lower than the layer target, the client compensates with event volume (card 3.3 r4)
TRANSIENT_PREFIXES = ('flyby_small_super', 'flyby_medium_super', 'hit_surface_small_', 'hit_surface_medium_', 'hit_nonpen_small_')
TRANSIENT_OFFSET = -3.0


def target_for(event, layer):
    return TARGET_LUFS[layer] + (TRANSIENT_OFFSET if event.startswith(TRANSIENT_PREFIXES) else 0.0)
VORBIS_Q = '5'


def ids(fmt, nums):
    return [fmt.format(n) for n in nums]


# source pools
RICO_S = ids(A + 'Bullethits/Vehicle/RicoSmall/bhit_rico_armor_small_{:02d}.ogg', [1, 2, 5, 8])
RICO_M = ids(P + 'Impacts/Shell_Debris/Ricochet/EXT/Close/14mm/Impact/14mm_shell_ricochet_impact_close_{:02d}.ogg', range(1, 5))
RICO_M_W = ids(P + 'Impacts/Shell_Debris/Ricochet/EXT/Close/14mm/Whizz/14mm_shell_ricochet_whizz_close_{:02d}.ogg', range(1, 5))
RICO_L = ids(P + 'Impacts/Shell_Debris/Ricochet/EXT/Close/Tank_shell_ricochet_close_{:02d}.ogg', range(1, 5))
RICO_L_MID = ids(P + 'Impacts/Shell_Debris/Ricochet/EXT/Mid/Tank_shell_ricochet_mid_{:02d}.ogg', range(1, 5))
PEN_S = ids(A + 'Bullethits/Metal_target/bhit_metal_target_{:02d}.ogg', range(1, 5))
PEN_M = ids(A + 'Bullethits/30mm/AP/Metal/impact_30mm_AP_metal_{:02d}.ogg', range(1, 5))
PEN_M_DEB = ids('Game/Audio/Impacts/Vehicles/MetalDebris/ArmoredMedium/metal_debris_armored_medium_{:02d}.ogg', range(1, 5))
DIST_30 = ids(A + 'Bullethits/30mm/AP/Distant/impact_30mm_AP_dist_{:02d}.ogg', range(1, 12))
PEN_L = ids(P + 'Explosion/Shell_explosions/Large_AP/Hull/Close/Shell_impact_large_AP_hull_close_{:02d}.ogg', range(1, 5))
PEN_L_INT = ids(P + 'Impacts/Shell_Debris/Hull/INT/AP/AP_impact_hull_INT_{:02d}.ogg', range(1, 5))
HULL_DEB = ids(P + 'Impacts/Shell_Debris/Hull/3p/Debris/Tank_shell_impact_hull_debris_{:02d}.ogg', range(1, 5))
ECHO = ids(P + 'Echoes/Impacts/Shells/Tank_shell_impact_echo_close_stereo_{:02d}.ogg', range(1, 5))
NON_S = ids(A + 'Bullethits/Metal_Container/bhit_metal_container_{:02d}.ogg', range(1, 5))
NON_M = ids(A + 'Bullethits/30mm/AP/Generic/impact_30mm_AP_generic_{:02d}.ogg', range(1, 5))
NON_L = ids(P + 'Impacts/Shell_Debris/Hull/3p/Impact/Tank_shell_impact_hull_body_3p_{:02d}.ogg', range(1, 5))
SURF_S = {
    'wood': ids(A + 'Bullethits/Wood/50cal/bhit_50cal_wood_{:02d}.ogg', range(1, 4)),
    'earth': ids(A + 'Bullethits/Dirt_Gravel/Bhit_dirt_gravel_{:02d}.ogg', range(1, 4)),
    'concrete': ids(A + 'Bullethits/Concrete_50cal/bhit_50cal_concrete_{:02d}.ogg', range(1, 4)),
    'water': ids(A + 'Bullethits/Water/New/bhit_water_new_{:02d}.ogg', range(1, 4)),
}
SURF_M = {m: ids(A + 'Bullethits/30mm/AP/%s/impact_30mm_AP_%s_{:02d}.ogg' % (d, d.lower()), range(1, 4))
          for m, d in (('wood', 'Wood'), ('earth', 'Dirt'), ('concrete', 'Concrete'), ('water', 'Water'))}
GROUND_L = {l: ids(P + 'Explosion/Shell_explosions/Large_AP/Ground/%s/Shell_impact_large_AP_ground_%s_{:02d}.ogg' % (l, l.lower()), range(1, 4))
            for l in ('Close', 'Mid', 'Far')}
BRICK = ids(P + 'Impacts/Shell_Debris/Brick_concrete/Debris/Tank_shell_impact_brick-concrete_debris_{:02d}.ogg', range(1, 4))
WOOD50_B = ids(A + 'Bullethits/Wood/50cal/bhit_50cal_wood_{:02d}.ogg', range(4, 7))
WATER_SHELL = ids(A + 'Explosions/Debris/Water/Shell/Large_explosion_water_splash_{:02d}.ogg', range(1, 4))
WATER_INIT = ids(A + 'Explosions/Debris/Water/Initial/exp_debris_water_intiial_{:02d}.ogg', range(1, 4))
CRACK_S = {'near': ids(A + 'Bulletpassbys/Cracks/50cal/crack_50cal_close_{:02d}.ogg', range(1, 5)),
           'mid': ids(A + 'Bulletpassbys/Cracks/50cal/medium/crack_50cal_mid_{:02d}.ogg', range(1, 5)),
           'far': ids(A + 'Bulletpassbys/Cracks/50cal/far/crack_50cal_far_{:02d}.ogg', range(1, 5))}
WIZZ_S = ids(A + 'Bulletpassbys/Cracks/Rifle_762/Medium/wizz_rifle_762_medium_{:02d}.ogg', range(1, 5))
CRACK_M = ids(A + 'Bulletpassbys/Cracks/30mm/Close/projectile_30mm_AP_passby_close_{:02d}.ogg', range(1, 5))
CRACK_M_FAR = ids(A + 'Bulletpassbys/Cracks/30mm/Far/projectile_30mm_AP_passby_far_{:02d}.ogg', range(1, 5))
WIZZ_M = ids(A + 'Bulletpassbys/Wizzes/40mm/Medium/40mm_flyby_medium_{:02d}.ogg', range(1, 5))
SHELL_FLY = ids(P + 'Impacts/FlyBy/Shell/Flyby/Shell_flyby_{:02d}.ogg', range(1, 5))
HISS = ids(A + 'Bulletpassbys/Cracks/Crack_Hiss/passby_crack_hiss_{:02d}.ogg', range(1, 5))
HISS_FAR = ids(A + 'Bulletpassbys/Cracks/Crack_Hiss/Far/passby_crack_hiss_far_{:02d}.ogg', range(5, 9))
ART_FLY = ids(P + 'Ambient/Artillery/artillery_flyby_{:02d}.ogg', range(1, 4))


def lp(f):
    return 'lowpass=f=%d' % f


DOWN1 = 'asetrate=44100*0.94387,aresample=44100'  # -1 semitone


def v(main, extra=(), post=''):
    """one variant: main source, optional extra layers (src, volume, delay_ms), post filter."""
    return {'main': main, 'extra': list(extra), 'post': post}


def same(pool, post=''):
    return [v(s, post=post) for s in pool]


def with_layer(pool, layer, vol, delay, post=''):
    return [v(s, [(layer[i % len(layer)], vol, delay)], post) for i, s in enumerate(pool)]


def recipes():
    R = {}  # event -> {'layer':..., 'variants': [...]} or {'alias': other_event}

    def ev(name, layer, variants):
        R[name] = {'layer': layer, 'variants': variants}

    def alias(name, other):
        R[name] = {'alias': other}

    # ricochet
    ev('hit_ricochet_small_near', 'near', same(RICO_S))
    ev('hit_ricochet_small_mid', 'mid', same(RICO_S, lp(3500)))
    ev('hit_ricochet_small_far', 'far', same(RICO_S, lp(1500)))
    ev('hit_ricochet_medium_near', 'near', with_layer(RICO_M, RICO_M_W, 0.6, 40))
    ev('hit_ricochet_medium_mid', 'mid', with_layer(RICO_M, RICO_M_W, 0.6, 40, lp(3000)))
    ev('hit_ricochet_medium_far', 'far', with_layer(RICO_M, RICO_M_W, 0.6, 40, lp(1300)))
    ev('hit_ricochet_large_near', 'near', same(RICO_L))
    ev('hit_ricochet_large_mid', 'mid', same(RICO_L_MID))
    ev('hit_ricochet_large_far', 'far', same(RICO_L_MID, lp(1200) + ',' + DOWN1))
    # penetration
    ev('hit_penetrate_small_near', 'near', same(PEN_S))
    ev('hit_penetrate_small_mid', 'mid', same(PEN_S, lp(3500)))
    ev('hit_penetrate_small_far', 'far', same(PEN_S, lp(1500)))
    ev('hit_penetrate_medium_near', 'near', with_layer(PEN_M, PEN_M_DEB, 0.5, 60))
    ev('hit_penetrate_medium_mid', 'mid', with_layer(PEN_M, PEN_M_DEB, 0.5, 60, lp(3000)))
    ev('hit_penetrate_medium_far', 'far', same(DIST_30[0:4]))
    ev('hit_penetrate_large_near', 'near', with_layer(PEN_L, PEN_L_INT, 0.45, 30))
    ev('hit_penetrate_large_mid', 'mid', [v(s, [(HULL_DEB[i], 0.3, 0)], lp(2500)) for i, s in enumerate(PEN_L)])
    ev('hit_penetrate_large_far', 'far', [v(s, [(ECHO[i], 0.5, 0)], lp(900)) for i, s in enumerate(PEN_L)])
    # non-penetration
    ev('hit_nonpen_small_near', 'near', same(NON_S))
    ev('hit_nonpen_small_mid', 'mid', same(NON_S, lp(3000)))
    ev('hit_nonpen_small_far', 'far', same(NON_S, lp(1200)))
    ev('hit_nonpen_medium_near', 'near', same(NON_M, lp(5000)))
    ev('hit_nonpen_medium_mid', 'mid', same(NON_M, lp(3000)))
    ev('hit_nonpen_medium_far', 'far', same(DIST_30[4:8]))
    ev('hit_nonpen_large_near', 'near', same(NON_L, lp(3000)))
    ev('hit_nonpen_large_mid', 'mid', same(NON_L, lp(1500)))
    ev('hit_nonpen_large_far', 'far', [v(s, [(ECHO[i], 0.4, 0)], lp(700)) for i, s in enumerate(NON_L)])
    # surface (non-steel)
    for m, pool in SURF_S.items():
        ev('hit_surface_small_%s_near' % m, 'near', same(pool))
        ev('hit_surface_small_%s_mid' % m, 'mid', same(pool, lp(3000)))
        alias('hit_surface_small_%s_far' % m, 'hit_surface_small_%s_mid' % m)
    ev('hit_surface_medium_far_shared', 'far', same(DIST_30[8:11]))
    for m, pool in SURF_M.items():
        ev('hit_surface_medium_%s_near' % m, 'near', same(pool))
        ev('hit_surface_medium_%s_mid' % m, 'mid', same(pool, lp(3000)))
        alias('hit_surface_medium_%s_far' % m, 'hit_surface_medium_far_shared')
    ev('hit_surface_large_earth_near', 'near', same(GROUND_L['Close']))
    ev('hit_surface_large_earth_mid', 'mid', same(GROUND_L['Mid']))
    ev('hit_surface_large_earth_far', 'far', same(GROUND_L['Far']))
    ev('hit_surface_large_concrete_near', 'near', with_layer(GROUND_L['Close'], BRICK, 0.6, 0))
    ev('hit_surface_large_wood_near', 'near', with_layer(GROUND_L['Close'], WOOD50_B, 0.5, 0))
    for m in ('concrete', 'wood'):
        alias('hit_surface_large_%s_mid' % m, 'hit_surface_large_earth_mid')
        alias('hit_surface_large_%s_far' % m, 'hit_surface_large_earth_far')
    ev('hit_surface_large_water_near', 'near', same(WATER_SHELL, 'atrim=0:4.0,afade=t=out:st=3.2:d=0.8'))
    ev('hit_surface_large_water_mid', 'mid', same(WATER_INIT, 'atrim=0:3.5,afade=t=out:st=2.8:d=0.7,' + lp(2500)))
    ev('hit_surface_large_water_far', 'far', same(WATER_INIT, 'atrim=0:3.5,afade=t=out:st=2.8:d=0.7,' + lp(1000)))
    # flyby
    for l in ('near', 'mid', 'far'):
        ev('flyby_small_super_%s' % l, l, same(CRACK_S[l]))
    ev('flyby_small_sub_near', 'near', same(WIZZ_S))
    ev('flyby_small_sub_mid', 'mid', same(WIZZ_S, lp(3000)))
    ev('flyby_small_sub_far', 'far', same(WIZZ_S, lp(1500)))
    ev('flyby_medium_super_near', 'near', same(CRACK_M))
    ev('flyby_medium_super_mid', 'mid', same(CRACK_M, lp(3500)))
    ev('flyby_medium_super_far', 'far', same(CRACK_M_FAR))
    ev('flyby_medium_sub_near', 'near', same(WIZZ_M))
    ev('flyby_medium_sub_mid', 'mid', same(WIZZ_M, lp(3000)))
    ev('flyby_medium_sub_far', 'far', same(WIZZ_M, lp(1500)))
    ev('flyby_large_super_near', 'near', with_layer(SHELL_FLY, HISS, 0.7, 0))
    ev('flyby_large_super_mid', 'mid', with_layer(SHELL_FLY, HISS_FAR, 0.5, 0))
    ev('flyby_large_super_far', 'far', same(ART_FLY, lp(1500)))
    ev('flyby_large_sub_near', 'near', same(SHELL_FLY))
    ev('flyby_large_sub_mid', 'mid', same(SHELL_FLY, lp(3000)))
    ev('flyby_large_sub_far', 'far', same(ART_FLY))
    # budget (card 3.3: <= 240 outputs): 3 variants per event, 4 only for the near ricochet / penetration layers
    for name, rec in R.items():
        if 'variants' in rec and not (name.endswith('_near') and ('ricochet' in name or 'penetrate' in name)):
            rec['variants'] = rec['variants'][:3]
    return R


def ff(args):
    r = subprocess.run(['ffmpeg', '-hide_banner', '-nostdin', '-y'] + args, capture_output=True, text=True)
    if r.returncode != 0:
        raise RuntimeError('ffmpeg failed: %s\n%s' % (' '.join(args), r.stderr[-2000:]))
    return r.stderr


def measure(path):
    """(integrated LUFS, true sample peak dBFS, duration s). The clip is measured with 2 s of silence appended:
    silent 400 ms blocks fall under the -70 LUFS absolute gate, so the padding does not change the result but lets
    clips shorter than one block be measured with the same metric."""
    err = ff(['-nostats', '-i', path, '-af', 'apad=pad_dur=2,ebur128=peak=sample', '-f', 'null', '-'])
    i = re.findall(r'I:\s+(-?[\d.]+|-inf) LUFS', err)
    pk = re.findall(r'Peak:\s+(-?[\d.]+|-inf) dBFS', err)
    dur = re.findall(r'Duration: (\d+):(\d+):([\d.]+)', err)
    d = float(dur[0][2]) + 60 * float(dur[0][1]) if dur else None
    lufs = float(i[-1]) if i and i[-1] != '-inf' else None
    if lufs is not None and lufs <= -69.9:
        lufs = None
    peak = float(pk[-1]) if pk and pk[-1] != '-inf' else None
    return lufs, peak, d


def sha(b):
    return hashlib.sha256(b).hexdigest()


def main():
    zpath = sys.argv[1]
    root = os.path.abspath(sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(__file__), '..', '..'))
    with open(zpath, 'rb') as f:
        h = hashlib.sha256()
        for chunk in iter(lambda: f.read(1 << 20), b''):
            h.update(chunk)
    if h.hexdigest() != ARCHIVE_SHA256:
        sys.exit('archive sha256 mismatch: %s' % h.hexdigest())
    z = zipfile.ZipFile(zpath)
    out_dir = os.path.join(root, 'src/main/resources/assets/radaraddon/sounds/hit')
    os.makedirs(out_dir, exist_ok=True)
    R = recipes()
    manifest, sounds = [], {}
    with tempfile.TemporaryDirectory() as tmp:
        cache = {}

        def src(name):
            if name not in cache:
                data = z.read(PREFIX + name)
                p = os.path.join(tmp, 'src%04d.ogg' % len(cache))
                with open(p, 'wb') as f:
                    f.write(data)
                cache[name] = (p, sha(data))
            return cache[name]

        for event, rec in R.items():
            if 'alias' in rec:
                continue
            files = []
            for k, var in enumerate(rec['variants']):
                inputs = [(var['main'], 1.0, 0)] + var['extra']
                args, chains = [], []
                for j, (name, vol, delay) in enumerate(inputs):
                    args += ['-i', src(name)[0]]
                    c = '[%d:a]aresample=44100,aformat=sample_fmts=fltp:channel_layouts=mono' % j
                    if vol != 1.0:
                        c += ',volume=%.2f' % vol
                    if delay:
                        c += ',adelay=%d' % delay
                    chains.append(c + '[a%d]' % j)
                mix = ''.join('[a%d]' % j for j in range(len(inputs)))
                graph = ';'.join(chains) + ';' + (mix + 'amix=inputs=%d:normalize=0:duration=longest' % len(inputs) if len(inputs) > 1 else '[a0]anull')
                if var['post']:
                    graph += ',' + var['post']
                graph += ',silenceremove=start_periods=1:start_threshold=-55dB:stop_periods=-1:stop_threshold=-55dB:stop_duration=0.15'
                pre = os.path.join(tmp, 'pre.wav')
                ff(args + ['-filter_complex', graph + '[o]', '-map', '[o]', '-ar', '44100', '-ac', '1', pre])
                lufs, peak, dur = measure(pre)
                target = target_for(event, rec['layer'])
                gain = (target - lufs) if lufs is not None else 0.0
                fade_st = max(0.0, dur - 0.05)
                rel = 'src/main/resources/assets/radaraddon/sounds/hit/%s_%d.ogg' % (event, k + 1)
                out = os.path.join(root, rel)
                # render -> encode -> measure, adjusting gain until the decoded peak is <= PEAK_CHECK and loudness is near the target
                # deterministic search: for each limiter ceiling (gentle -> strong) steer the gain to the target loudness;
                # keep the first render whose decoded peak <= PEAK_CHECK and loudness within LUFS_TOL; else the closest one
                best = None
                for limit in LIMIT_STEPS:
                    g = gain
                    for it in range(6):
                        post = 'aresample=176400,volume=%.3fdB,alimiter=limit=%.4f:attack=5:release=50:asc=1:level=false,aresample=44100,afade=t=out:st=%.3f:d=0.05' % (
                            g, 10 ** (limit / 20), fade_st)
                        ff(['-i', pre, '-af', post, '-ar', '44100', '-ac', '1', '-c:a', 'libvorbis', '-q:a', VORBIS_Q, '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact', out])
                        fl, fp, fd = measure(out)
                        ok_peak = fp is not None and fp <= PEAK_CHECK
                        err_l = abs(fl - target) if fl is not None else 99.0
                        score = err_l + (0 if ok_peak else 50)
                        if best is None or score < best[0]:
                            best = (score, g, limit, post)
                        if ok_peak and err_l <= LUFS_TOL:
                            break
                        if fl is not None:
                            g += max(-6.0, min(6.0, target - fl))
                    if best[0] <= LUFS_TOL:
                        break
                _, gain, limit, post = best
                ff(['-i', pre, '-af', post, '-ar', '44100', '-ac', '1', '-c:a', 'libvorbis', '-q:a', VORBIS_Q, '-map_metadata', '-1', '-fflags', '+bitexact', '-flags:a', '+bitexact', out])
                fl, fp, fd = measure(out)
                with open(out, 'rb') as f:
                    osha = sha(f.read())
                manifest.append({
                    'output': rel, 'event': event, 'layer': rec['layer'], 'duration_s': round(fd, 3), 'sample_rate': 44100, 'channels': 1,
                    'decoded_peak_dbfs': fp, 'integrated_lufs': fl, 'target_lufs': target, 'limiter_dbfs': round(limit, 2), 'loudness_metric': 'integrated, 2 s silence appended',
                    'filter': graph + ' | ' + post, 'gain_db': round(gain, 3), 'vorbis_q': VORBIS_Q, 'sha256': osha,
                    'sources': [{'file': name, 'sha256': src(name)[1], 'volume': vol, 'delay_ms': delay} for name, vol, delay in inputs],
                })
                files.append('radaraddon:hit/%s_%d' % (event, k + 1))
                print(event, k + 1, 'LUFS', fl, 'peak', fp, 'dur', fd, 'gain', round(gain, 2))
            sounds[event] = files
        for event, rec in R.items():
            if 'alias' in rec:
                sounds[event] = sounds[rec['alias']]
    with open(os.path.join(root, 'art/hit_audio/manifest.json'), 'w', encoding='utf-8') as f:
        json.dump(manifest, f, indent=1, ensure_ascii=False)
    with open(os.path.join(root, 'art/hit_audio/sound_events.json'), 'w', encoding='utf-8') as f:
        json.dump(sounds, f, indent=1)
    print('outputs', len(manifest), 'events', len(sounds), 'sources', len({s['file'] for m in manifest for s in m['sources']}))


if __name__ == '__main__':
    main()
