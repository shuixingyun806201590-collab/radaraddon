"""台架 C ③：地平线俯角（口径见 CRITERIA.md ③）。
用法：python horizon.py <图.png> [--pitch 15] [--fov 70] [--cols 320,640,960]
每列（5 列均值）线性 Y：地平线行 = 使 Y(上 3 行) − Y(下 3 行) 最大的行（亮天/霾在上、暗地/海在下的自上而下第一处达到全列最大步长一半的步，再取其后 6 行内的峰；最大步 <0.02 视为找不到）。
（CRITERIA.md 原写"自上而下首个突变"：天空本身的渐变会先触发，按本式实现，在结果里注明。）
俯角 = pitch + atan((row − (H−1)/2)/f)，f = (H/2)/tan(FOV/2)。另报该行上下 3 行的 sRGB，便于看霾带。
"""
import argparse, json, math
import numpy as np
from PIL import Image


def lum(a):
    a = a.astype(np.float64) / 255
    l = np.where(a <= 0.04045, a / 12.92, ((a + 0.055) / 1.055) ** 2.4)
    return 0.2126 * l[..., 0] + 0.7152 * l[..., 1] + 0.0722 * l[..., 2]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('img'); ap.add_argument('--pitch', type=float, default=15); ap.add_argument('--fov', type=float, default=70)
    ap.add_argument('--cols', default='320,640,960')
    a = ap.parse_args()
    im = np.asarray(Image.open(a.img).convert('RGB'))
    H = im.shape[0]
    f = (H / 2) / math.tan(math.radians(a.fov / 2))
    Y = lum(im)
    out = {}
    for x in [int(c) for c in a.cols.split(',')]:
        col = Y[:, max(0, x - 2):x + 3].mean(axis=1)
        step = np.full(H, -1.0)
        step[3:H - 3] = col[0:H - 6] - col[6:H]          # Y three rows above minus three rows below
        mx = float(step.max())
        row = None
        if mx >= 0.02:
            y0 = int(np.argmax(step >= 0.5 * mx))      # topmost strong step (islands/clouds below the horizon give later ones)
            row = y0 + int(np.argmax(step[y0:y0 + 7]))
        if row is None:
            out[x] = None
            continue
        ang = a.pitch + math.degrees(math.atan((row - (H - 1) / 2) / f))
        out[x] = {'row': row, 'depression_deg': round(ang, 3),
                  'srgb_above': im[max(0, row - 3), x].tolist(), 'srgb_below': im[min(H - 1, row + 3), x].tolist()}
    print(json.dumps({'img': a.img, 'pitch': a.pitch, 'fov': a.fov, 'cols': out}))


if __name__ == '__main__':
    main()
