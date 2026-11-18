"""cam_jitter.py <cam-jitter.csv> [label]: CAM-1b - the residual shake of the third-person camera per phase.
Every signal minus its slow trend (quadratic Savitzky-Golay over 0.6 s, uneven frame times handled by local fits) = the
shake; reported: RMS, peak-to-peak, dominant frequency (resampled 20 Hz, FFT), correlation with the partial tick."""
import csv, sys, math
import numpy as np

PH = {11: "J1 stopped, still", 12: "J2 stopped, rocking", 13: "J3 3 m/s rocking", 14: "J4 10 m/s rocking", 15: "J5 10 m/s smooth",
      16: "J6 10 m/s rocking + yaw wobble", 17: "J7 3 m/s rocking, camera low over 1-high bumps",
      18: "J8 stopped, hull bounds change every 1.5 s", 19: "J9 0 -> 10 -> 0 m/s steps"}

def trend(t, y, half=0.3):
    out = np.empty_like(y)
    for i in range(len(t)):
        m = np.abs(t - t[i]) <= half
        tt, yy = t[m] - t[i], y[m]
        if len(tt) >= 4:
            c = np.polyfit(tt, yy, 2)
            out[i] = c[-1]
        else:
            out[i] = yy.mean()
    return out

def domfreq(t, r):
    if len(t) < 16: return float("nan")
    tu = np.arange(t[0], t[-1], 0.05)
    ru = np.interp(tu, t, r)
    ru = ru - ru.mean()
    sp = np.abs(np.fft.rfft(ru * np.hanning(len(ru))))
    f = np.fft.rfftfreq(len(ru), 0.05)
    sp[0] = 0
    return f[int(np.argmax(sp))]

def main():
    rows = list(csv.DictReader(open(sys.argv[1])))
    label = sys.argv[2] if len(sys.argv) > 2 else ""
    print("CAM-1b jitter", label, "-", len(rows), "frames")
    for ph in sorted(set(int(r["phase"]) for r in rows)):
        R = [r for r in rows if int(r["phase"]) == ph]
        R = R[int(len(R) * 0.15):]                         # skip the phase change
        g = lambda k: np.array([float(r[k]) for r in R])
        t = (g("nanos") - g("nanos")[0]) / 1e9
        cam = np.stack([g("camx"), g("camy"), g("camz")], 1)
        hull = np.stack([g("hullx"), g("hully"), g("hullz")], 1)
        piv = np.stack([g("pivx"), g("pivy"), g("pivz")], 1)
        pt = g("pt")
        sig = {
            "cam x (world)": cam[:, 0], "cam y (world)": cam[:, 1], "cam z (world)": cam[:, 2],
            "cam-hull x": cam[:, 0] - hull[:, 0], "cam-hull y": cam[:, 1] - hull[:, 1], "cam-hull z": cam[:, 2] - hull[:, 2],
            "distance": np.linalg.norm(cam - piv, axis=1), "yaw": g("camyaw"), "pitch": g("campitch"), "hull yaw": g("hullyaw"),
        }
        fps = len(t) / (t[-1] - t[0]) if t[-1] > t[0] else 0
        speed = np.linalg.norm(np.diff(hull[:, [0, 2]], axis=0), axis=1).sum() / max(t[-1] - t[0], 1e-9)
        calls = g("calls")
        fy, ly = g("finalyaw"), g("camyaw")
        print(f"\n{PH.get(ph, ph)}: {len(t)} frames {fps:.1f} fps, hull ground speed {speed:.1f} m/s, ComputeCameraAngles calls/frame "
              f"{calls.min():.0f}..{calls.max():.0f}, final yaw - camera yaw max {np.abs(fy - ly).max():.4f} deg, final roll max {np.abs(g('finalroll')).max():.4f}")
        for k, y in sig.items():
            r = y - trend(t, y)
            rms, p2p = math.sqrt(np.mean(r ** 2)), r.max() - r.min()
            c = np.corrcoef(r, pt)[0, 1] if r.std() > 1e-9 else 0
            unit = "deg" if k in ("yaw", "pitch", "hull yaw") else "m"
            print(f"  {k:15s} shake RMS {rms:8.4f} {unit}  p-p {p2p:7.4f}  main {domfreq(t, r):4.1f} Hz  corr(pt) {c:+.2f}")

if "--accept" not in sys.argv:
    main()


def acceptance(path):
    """CAM-1b card 4: the numbers the acceptance needs, one line each."""
    rows = list(csv.DictReader(open(path)))
    P = lambda ph: [r for r in rows if int(r["phase"]) == ph]
    def arr(R, k): return np.array([float(r[k]) for r in R])
    def hshake(ph):
        R = P(ph); R = R[int(len(R) * 0.15):]
        t = (arr(R, "nanos") - arr(R, "nanos")[0]) / 1e9
        rx = arr(R, "camx") - trend(t, arr(R, "camx")); rz = arr(R, "camz") - trend(t, arr(R, "camz"))
        return math.sqrt(np.mean(rx ** 2) + np.mean(rz ** 2))
    def rel(ph, skip=0.3):
        R = P(ph); R = R[int(len(R) * skip):]
        return np.stack([arr(R, "camx") - arr(R, "hullx"), arr(R, "camz") - arr(R, "hullz")], 1)
    out = []
    for ph, lim in ((13, 0.012), (14, 0.035), (15, 0.030), (16, 0.035)):
        v = hshake(ph); out.append(f"A1 J{ph - 10} horizontal shake RMS {v:.4f} m (limit {lim}) {'PASS' if v <= lim else 'FAIL'}")
    R = P(17); R = R[int(len(R) * 0.15):]
    t = (arr(R, "nanos") - arr(R, "nanos")[0]) / 1e9
    d = np.linalg.norm(np.stack([arr(R, "camx") - arr(R, "pivx"), arr(R, "camy") - arr(R, "pivy"), arr(R, "camz") - arr(R, "pivz")], 1), axis=1)
    v = np.std(d - trend(t, d)); out.append(f"A2 J7 distance shake RMS {v:.4f} m (limit 0.12) {'PASS' if v <= 0.12 else 'FAIL'}")
    R = P(18); cam = np.stack([arr(R, "camx"), arr(R, "camy"), arr(R, "camz")], 1)
    j = np.linalg.norm(np.diff(cam, axis=0), axis=1).max(); out.append(f"A3 J8 largest frame-to-frame camera jump {j:.3f} m (limit 0.35) {'PASS' if j <= 0.35 else 'FAIL'}")
    base = rel(11).mean(axis=0)
    for ph in (14, 15):
        dv = np.linalg.norm(rel(ph).mean(axis=0) - base); out.append(f"A4 J{ph - 10} mean camera-hull offset vs stopped {dv:.3f} m (limit 0.15) {'PASS' if dv <= 0.15 else 'FAIL'}")
    R = P(19); r9 = np.stack([arr(R, "camx") - arr(R, "hullx"), arr(R, "camz") - arr(R, "hullz")], 1)
    dev = np.linalg.norm(r9 - base, axis=1); gt = arr(R, "gametime"); g0 = gt[0]
    late = [dev[i] for i in range(len(R)) if ((gt[i] - g0) % 60) >= 20]          # 1 s after each 3 s step
    out.append(f"A4 J9 step, instantaneous (includes the hull's own drawing jitter): largest camera-hull deviation {dev.max():.3f} m, "
               f"1 s after each change {max(late):.3f} m")
    # trailing = the slow part of the camera-hull offset (the same 0.6 s local fit the shake is measured against)
    t9 = (arr(R, "nanos") - arr(R, "nanos")[0]) / 1e9
    slow = np.stack([trend(t9, r9[:, 0]) , trend(t9, r9[:, 1])], 1)
    dv = np.linalg.norm(slow - base, axis=1)
    lateS = [dv[i] for i in range(len(R)) if ((gt[i] - g0) % 60) >= 20]
    out.append(f"A4 J9 step, trailing (0.6 s trend of the offset): largest {dv.max():.3f} m (limit 1.0), 1 s after each change {max(lateS):.3f} m (limit 0.15) "
               f"{'PASS' if dv.max() <= 1.0 and max(lateS) <= 0.15 else 'FAIL'}")
    # the hull's own drawing jitter in J9 (what the camera no longer copies)
    hz = arr(R, "hullz"); out.append(f"   J9 hull drawing jitter (z, shake RMS) {np.std(hz - trend(t9, hz)):.3f} m")
    R = P(11); R = R[int(len(R) * 0.3):]; cam = np.stack([arr(R, "camx"), arr(R, "camy"), arr(R, "camz")], 1)
    out.append(f"A5 J1 stopped still camera movement {np.ptp(cam, axis=0).max():.4f} m (limit 0)")
    R = P(12); R = R[int(len(R) * 0.15):]; t = (arr(R, "nanos") - arr(R, "nanos")[0]) / 1e9; y = arr(R, "camy")
    v = np.std(y - trend(t, y)); out.append(f"A5 J2 vertical shake {v:.4f} m (limit 0.025) {'PASS' if v <= 0.025 else 'FAIL'}")
    yaw = max(np.ptp(arr(P(ph), "camyaw")) for ph in range(11, 20)); pit = max(np.ptp(arr(P(ph), "campitch")) for ph in range(11, 20))
    out.append(f"A5 yaw / pitch range over all phases {yaw:.4f} / {pit:.4f} deg (limit 0)")
    print("\n".join(out))


if "--accept" in sys.argv:
    acceptance(sys.argv[1])
