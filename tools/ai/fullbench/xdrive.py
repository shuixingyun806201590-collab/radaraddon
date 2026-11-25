"""Drive the full-bench Minecraft client on its Xvfb display through XTEST.
Usage (DISPLAY must point to the bench display, launch.sh uses :77):
  xdrive.py key <keysym> [...]        press+release keys, e.g. key Escape / key Return / key t
  xdrive.py type <text>               type text (ASCII)
  xdrive.py cmd <command>             open chat with 't', type '/command', Enter
  xdrive.py click <x> <y> [button]    move + click (1 = left)
  xdrive.py move <x> <y>
  xdrive.py hold <keysym> <seconds>   hold a key down
  xdrive.py sweep <px_per_s> <seconds> steady relative mouse motion (yaw sweep; 0.15 deg/px at default sensitivity)
  xdrive.py shot <file.png>           screenshot of the whole display (ImageMagick import)
"""
import sys, time, subprocess
from Xlib import X, XK, display
from Xlib.ext import xtest

d = display.Display()

SHIFTED = {'~': '`', '!': '1', '@': '2', '#': '3', '$': '4', '%': '5', '^': '6', '&': '7', '*': '8', '(': '9', ')': '0',
           '_': '-', '+': '=', '{': '[', '}': ']', '|': '\\', ':': ';', '"': "'", '<': ',', '>': '.', '?': '/'}
NAMES = {' ': 'space', '-': 'minus', '=': 'equal', '[': 'bracketleft', ']': 'bracketright', '\\': 'backslash', ';': 'semicolon',
         "'": 'apostrophe', ',': 'comma', '.': 'period', '/': 'slash', '`': 'grave'}


def code(name):
    ks = XK.string_to_keysym(name)
    if ks == 0 and len(name) == 1:
        ks = ord(name)
    return d.keysym_to_keycode(ks)


def tap(kc, shift=False, hold=0.06):
    sh = code('Shift_L')
    if shift: xtest.fake_input(d, X.KeyPress, sh)
    xtest.fake_input(d, X.KeyPress, kc); d.sync(); time.sleep(hold)
    xtest.fake_input(d, X.KeyRelease, kc)
    if shift: xtest.fake_input(d, X.KeyRelease, sh)
    d.sync(); time.sleep(float(__import__("os").environ.get("KEY_GAP", "0.08")))


def type_text(s):
    for ch in s:
        shift = ch.isupper() or ch in SHIFTED
        base = SHIFTED.get(ch, ch.lower())
        tap(code(NAMES.get(base, base)), shift)


def main(a):
    op = a[0]
    if op == 'key':
        for k in a[1:]: tap(code(k))
    elif op == 'type':
        type_text(' '.join(a[1:]))
    elif op == 'cmd':
        # '/' opens chat with the slash already typed; the full pack renders slowly, so wait before typing (CHAT_WAIT s)
        import os
        tap(code('slash')); time.sleep(float(os.environ.get('CHAT_WAIT', '2')))
        type_text(' '.join(a[1:]).lstrip('/')); time.sleep(0.3); tap(code('Return'))
    elif op in ('click', 'move'):
        x, y = int(a[1]), int(a[2])
        xtest.fake_input(d, X.MotionNotify, x=x, y=y); d.sync(); time.sleep(0.1)
        if op == 'click':
            b = int(a[3]) if len(a) > 3 else 1
            xtest.fake_input(d, X.ButtonPress, b); d.sync(); time.sleep(0.05)
            xtest.fake_input(d, X.ButtonRelease, b); d.sync()
    elif op == 'sweep':
        # sweep <px_per_s> <seconds>: steady relative mouse motion to the right (yaw), 10 steps a second
        pps, secs = float(a[1]), float(a[2]); step = pps / 10; acc = 0.0; t0 = time.time(); k = 0
        while time.time() - t0 < secs:
            acc += step; dx = int(acc); acc -= dx
            if dx: xtest.fake_input(d, X.MotionNotify, True, x=dx, y=0); d.sync()
            k += 1; time.sleep(max(0, t0 + k * 0.1 - time.time()))
    elif op == 'hold':
        kc = code(a[1]); xtest.fake_input(d, X.KeyPress, kc); d.sync(); time.sleep(float(a[2]))
        xtest.fake_input(d, X.KeyRelease, kc); d.sync()
    elif op == 'shot':
        subprocess.run(['import', '-window', 'root', a[1]], check=True)
    else:
        sys.exit(__doc__)


if __name__ == '__main__':
    if len(sys.argv) < 2: sys.exit(__doc__)
    main(sys.argv[1:])
