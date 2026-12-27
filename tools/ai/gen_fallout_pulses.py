"""Offline mono SFX bake. python gen_fallout_pulses.py [--check] (numpy, imageio-ffmpeg)."""
from pathlib import Path
import subprocess
import sys

from imageio_ffmpeg import get_ffmpeg_exe
import numpy as np

ROOT = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/radaraddon/sounds/fallout'
HZ = 48000
FF = [get_ffmpeg_exe(), '-v', 'error']
RAW = ['-f', 'f32le', '-ar', str(HZ), '-ac', '1']
# Unpitched pressure impulse through six slightly different speaker responses.
CLICKS = [(2720, 1.65, 23), (3170, 2.15, 22), (3720, 1.9, 21),
          (4240, 2.65, 26), (4810, 2.3, 24), (5500, 1.75, 20)]


def pulse(index, peak, decay, ms):
    rng = np.random.default_rng(7511 + index)
    n = HZ * ms // 1000
    t = np.arange(n) / HZ
    # A tiny cluster of arcs following the main discharge. The symmetric FIR
    # is evaluated directly, placing the impulse peak just 8 samples in.
    f = np.fft.rfftfreq(n * 2, 1 / HZ)
    band = np.clip(np.minimum((f - 1800) / 630, (6500 - f) / 630), 0, 1)
    response = band * (.33 + 1.45 * np.exp(-.5 * ((f - peak) / 440) ** 2))
    response += .08 * band * np.exp(-.5 * ((f - peak * 2) / 580) ** 2)
    exc = np.zeros(n * 2)
    exc[8] = 1
    exc[13:145] += .012 * rng.standard_normal(132)
    exc[26 + index * 3] += .081
    exc[52 + index] -= .044
    cone = np.fft.irfft(response * np.fft.rfft(exc))[:n]
    static = np.fft.irfft(band * np.fft.rfft(rng.standard_normal(2 * n)))[:n]
    signal = (cone + .007 * static) * np.exp(-1000 * t / decay)
    signal[:4] *= np.arange(4) / 4
    return .77 * signal / np.abs(signal).max()


def pressure():
    # A short, separate sub-bass impact. The existing explosion audio stays intact.
    rng = np.random.default_rng(187)
    n = int(1.85 * HZ)
    t = np.arange(n) / HZ
    f = np.fft.rfftfreq(n, 1 / HZ)
    def thump(center, width):
        spectrum = np.fft.rfft(rng.standard_normal(n))
        spectrum *= np.exp(-.5 * ((f - center) / width) ** 2) * np.minimum(f / 28, 1)
        y = np.fft.irfft(spectrum)
        return y / y.std()
    y = thump(63, 23) * np.exp(-3.6 * t) + .41 * thump(121, 54) * np.exp(-8 * t)
    y += .2 * thump(390, 210) * np.exp(-24 * t)
    y *= (1 - np.exp(-380 * t)) * np.minimum(1, (t[-1] - t) * 15)
    return .9 * np.tanh(1.62 * y / np.abs(y).max())


def write(name, samples):
    path = ROOT / (name + '.ogg')
    if '--check' not in sys.argv:
        subprocess.run(FF + RAW + ['-i', '-', '-c:a', 'libvorbis', '-q:a', '9', '-y', str(path)],
                       input=samples.astype('<f4').tobytes(), check=True)
    data = path.read_bytes()
    granule = int.from_bytes(data[data.rindex(b'OggS')+6:][:8], 'little')
    decoded = np.frombuffer(subprocess.check_output(FF + ['-i', str(path), *RAW, '-']), '<f4')
    assert granule == len(samples) and .48 < np.max(np.abs(decoded)) < 1
    return decoded


if __name__ == '__main__':
    for i, (peak, decay, ms) in enumerate(CLICKS, 1):
        y = write(f'geiger_click_{i}', pulse(i, peak, decay, ms))
        power = np.abs(np.fft.rfft(y, HZ)) ** 2
        attack = np.argmax(np.abs(y)) * 1000 / HZ
        ratio = power[1800:6501].sum() / power.sum()
        print(f'{i}  {ms} ms  onset-to-peak {attack:.3f} ms  {np.argmax(power)} Hz  band {ratio:.2%}  tau {decay} ms')
        assert 15 <= 1000 * len(y) / HZ <= 30 and attack < .2 and ratio > .91
        assert abs(np.argmax(power) - peak) < 550
    bass = write('pressure', pressure())
    bins = np.abs(np.fft.rfft(bass, HZ))
    print('Pressure peak', bins.argmax(), 'Hz')
    assert 28 <= bins.argmax() < 160
