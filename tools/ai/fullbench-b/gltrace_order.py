#!/usr/bin/env python3
"""Bench B: GL order of one frame from an apitrace dump.

usage: apitrace dump --color=never X.trace | gltrace_order.py [--frame N|-1] [--out timeline.txt] [--programs programs.txt]

Reads the whole dump once (program/shader/FBO bookkeeping needs the history), keeps the events of the chosen frame
(frames end at *SwapBuffers; -1 = the last complete frame that has stagemark markers) and writes:
  - a timeline: stagemark markers (SM>STAGE/first|last), frame buffer binds, clears, blits, state changes, and runs of
    draws grouped by (program, draw FBO, depth test, depth mask, depth func, blend, colour mask);
  - a program table: for every program used in the frame, its shaders' first lines and the uniform names the app asked
    for (to tell vanilla / DH / far_mesh / Iris programs apart by hand).
"""
import re, sys, argparse, collections

ap = argparse.ArgumentParser()
ap.add_argument('--frame', type=int, default=-1, help='-1 last marked frame, -2 the one before, or an absolute frame number')
ap.add_argument('--out', default='-')
ap.add_argument('--programs', default=None)
a = ap.parse_args()

call_re = re.compile(r'^(\d+) (\w+)\((.*)\)(?: = (.*))?$')
arg = lambda s, k: (re.search(r'\b' + k + r' = ([^,)]+)', s) or [None, None])[1]

shader_src = {}            # shader -> source text
prog_shaders = collections.defaultdict(list)
prog_uniforms = collections.defaultdict(list)
fbo_att = collections.defaultdict(dict)   # fbo -> {attachment: (kind, name)}
tex_fmt = {}

frames = []                # (frame number, events) of the last KEEP marked frames
nframes = 0
KEEP = 6
cur = []
state = dict(prog=0, draw=0, read=0, dt=False, dm=True, df='GL_LESS', bl=False, cm='1111', vp='')
has_marker = False
frame_has_marker = []

def ev(no, kind, text):
    cur.append((no, kind, text, dict(state)))

for line in sys.stdin:
    line = line.rstrip('\n')
    m = call_re.match(line)
    if not m:
        continue
    no, fn, args, ret = int(m.group(1)), m.group(2), m.group(3), m.group(4)
    if fn == 'glShaderSource':
        sh = arg(args, 'shader')
        s = re.search(r'string = \{(.*)\}, length', args)
        shader_src[sh] = (s.group(1) if s else args)[:6000]
    elif fn in ('glCreateProgram', 'glCreateProgramObjectARB'):
        prog_shaders[ret] = []
        prog_uniforms[ret] = []
    elif fn in ('glAttachShader', 'glAttachObjectARB'):
        prog_shaders[arg(args, 'program') or arg(args, 'containerObj')].append(arg(args, 'shader') or arg(args, 'obj'))
    elif fn in ('glGetUniformLocation', 'glGetUniformLocationARB', 'glGetUniformBlockIndex'):
        p = arg(args, 'program') or arg(args, 'programObj')
        n = re.search(r'name = "([^"]*)"', args)
        if n and n.group(1) not in prog_uniforms[p]:
            prog_uniforms[p].append(n.group(1))
    elif fn in ('glUseProgram', 'glUseProgramObjectARB'):
        state['prog'] = arg(args, 'program') or arg(args, 'programObj')
    elif fn in ('glBindFramebuffer', 'glBindFramebufferEXT'):
        t, f = arg(args, 'target'), arg(args, 'framebuffer')
        if t in ('GL_FRAMEBUFFER', 'GL_DRAW_FRAMEBUFFER'):
            state['draw'] = f
        if t in ('GL_FRAMEBUFFER', 'GL_READ_FRAMEBUFFER'):
            state['read'] = f
        ev(no, 'bind', f'{t}={f}')
    elif fn.startswith('glFramebufferTexture') or fn.startswith('glFramebufferRenderbuffer') or fn.startswith('glNamedFramebufferTexture'):
        t = arg(args, 'target')
        fb = arg(args, 'framebuffer') or (state['draw'] if t in ('GL_FRAMEBUFFER', 'GL_DRAW_FRAMEBUFFER') else state['read'])
        att = arg(args, 'attachment')
        name = arg(args, 'texture') or arg(args, 'renderbuffer')
        fbo_att[fb][att] = name
        ev(no, 'attach', f'fbo {fb} {att} <- {name}')
    elif fn in ('glTexImage2D',):
        tex_fmt[('bound', arg(args, 'target'))] = arg(args, 'internalformat')
    elif fn in ('glEnable', 'glDisable'):
        cap = arg(args, 'cap')
        on = fn == 'glEnable'
        if cap == 'GL_DEPTH_TEST': state['dt'] = on
        elif cap == 'GL_BLEND': state['bl'] = on
    elif fn == 'glDepthMask':
        state['dm'] = arg(args, 'flag') in ('GL_TRUE', 'true', '1')
    elif fn == 'glDepthFunc':
        state['df'] = arg(args, 'func')
    elif fn == 'glColorMask':
        vals = re.findall(r'= (\w+)', args)
        state['cm'] = ''.join('1' if v in ('GL_TRUE', 'true', '1') else '0' for v in vals)
    elif fn == 'glViewport':
        state['vp'] = ','.join(re.findall(r'= (\d+)', args))
    elif fn == 'glClear':
        ev(no, 'clear', arg(args, 'mask') or args)
    elif fn.startswith('glClearBuffer') or fn.startswith('glClearTex'):
        ev(no, 'clear', fn + ' ' + args[:80])
    elif fn in ('glBlitFramebuffer', 'glBlitNamedFramebuffer'):
        ev(no, 'blit', args[:200])
    elif fn in ('glCopyTexSubImage2D', 'glCopyTexImage2D'):
        ev(no, 'copy', fn + ' ' + args[:120])
    elif fn.startswith('glDraw') or fn.startswith('glMultiDraw'):
        ev(no, 'draw', fn)
    elif fn in ('glDebugMessageInsert', 'glDebugMessageInsertKHR', 'glInsertEventMarkerEXT', 'glStringMarkerGREMEDY',
                'glPushDebugGroup', 'glPushDebugGroupKHR', 'glPopDebugGroup', 'glPopDebugGroupKHR'):
        s = re.search(r'"([^"]*)"', args)
        txt = s.group(1) if s else fn
        if txt.startswith('SM>'):
            has_marker = True
        ev(no, 'marker', txt)
    elif 'SwapBuffers' in fn:
        nframes += 1
        if has_marker:   # keep only frames with stagemark markers (the world's), the last KEEP of them
            frames.append((nframes - 1, cur))
            frames[:] = frames[-KEEP:]
        cur = []
        has_marker = False

sel = frames[a.frame] if a.frame < 0 else [f for f in frames if f[0] == a.frame][0]
idx, F = sel
out = sys.stdout if a.out == '-' else open(a.out, 'w')
print(f'# frame {idx} of {nframes} frames (marked kept: {[f[0] for f in frames]}); calls {F[0][0] if F else "?"}..{F[-1][0] if F else "?"}', file=out)
used = collections.OrderedDict()
run = None

def flush():
    global run
    if run:
        no0, no1, n, st = run
        print(f'  {no0:>10}-{no1:<10} DRAW x{n:<5} prog={st["prog"]:<5} fbo={st["draw"]:<4} dt={int(st["dt"])} dm={int(st["dm"])} df={st["df"]} blend={int(st["bl"])} cmask={st["cm"]} vp={st["vp"]}', file=out)
    run = None

for no, kind, text, st in F:
    if kind == 'draw':
        used[st['prog']] = used.get(st['prog'], 0) + 1
        key = (st['prog'], st['draw'], st['dt'], st['dm'], st['df'], st['bl'], st['cm'], st['vp'])
        if run and run[3] is not None and (run[3]['prog'], run[3]['draw'], run[3]['dt'], run[3]['dm'], run[3]['df'], run[3]['bl'], run[3]['cm'], run[3]['vp']) == key:
            run = (run[0], no, run[2] + 1, run[3])
        else:
            flush()
            run = (no, no, 1, st)
        continue
    flush()
    if kind == 'marker':
        print(f'{no:>10} ==== {text}', file=out)
    elif kind == 'clear':
        print(f'  {no:>10} CLEAR {text} fbo={st["draw"]} dm={int(st["dm"])} cmask={st["cm"]}', file=out)
    elif kind == 'bind':
        print(f'  {no:>10} bind {text}', file=out)
    else:
        print(f'  {no:>10} {kind.upper()} {text}', file=out)
flush()
print('\n# FBO attachments seen (whole trace, last value)', file=out)
for fb, d in fbo_att.items():
    print(f'  fbo {fb}: ' + ', '.join(f'{k}={v}' for k, v in d.items()), file=out)
if a.programs:
    with open(a.programs, 'w') as po:
        for p, n in used.items():
            print(f'## program {p}: {n} draws in frame; uniforms: {" ".join(prog_uniforms.get(p, [])[:60])}', file=po)
            for sh in prog_shaders.get(p, []):
                src = shader_src.get(sh, '?').replace('\\n', '\n')
                lines = [l for l in src.split('\n') if l.strip()][:14]
                print(f'   shader {sh}:', file=po)
                for l in lines:
                    print('      ' + l[:160], file=po)
