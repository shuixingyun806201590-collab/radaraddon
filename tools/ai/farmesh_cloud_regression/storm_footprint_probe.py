#!/usr/bin/env python3
"""Compare the production storm at (x,y,z) with the enlarged storm at (4x,y,4z).

Run tools/ai/test_regional_weather.py first for the production WeatherNoise upload.
Pass an original checkout with --baseline. With --candidate pointing to the same
original checkout, the regional, body and anvil dilation checks must fail.
"""
import argparse
import ctypes as C
import hashlib
import json
from pathlib import Path
import re

import numpy as np

from gl_harness import GL, read_shader


ROOT = Path(__file__).resolve().parents[3]
ASSETS = Path("src/main/resources/assets/radaraddon")
SHADERS = ASSETS / "shaders/cloud"
WIDTH = 192
SPACING = 128.0
EPSILON = 5.e-5
VISIBLE = .002  # Cloud density threshold in the production marcher.


def volume_texture(gl, data, size, internal_format, source_type):
    if data.size != size ** 3 * 4:
        raise ValueError(f"Expected a {size}³ RGBA volume, got {data.size} components")
    handle = C.c_uint()
    target = 0x806F  # GL_TEXTURE_3D
    gl.glGenTextures(1, C.byref(handle))
    gl.glBindTexture(target, handle.value)
    gl.glTexImage3D(target, 0, internal_format, size, size, size, 0,
                    0x1908, source_type, data.ctypes.data)
    for param in (0x2800, 0x2801):
        gl.glTexParameteri(target, param, 0x2601)  # LINEAR
    for param in (0x2802, 0x2803, 0x8072):
        gl.glTexParameteri(target, param, 0x2901)  # REPEAT
    return target, handle.value


def program(gl, root):
    folder = root / SHADERS
    volume = read_shader(folder / "volume.glsl")
    # Adapt only the caller to the production entry point of each revision.
    if re.search(r'\bvec4\s+weatherAt\s*\([^)]*\bout\b', volume):
        weather = "vec2 extras; vec4 w=weatherAt(p,extras); float v=extras.x;"
        density_args = "p,w,v"
    else:
        weather = "vec4 w=weatherAt(p); float v=w.w;"
        density_args = "p,w"
    fragment = "#version 330 core\nout vec4 result;\n" + read_shader(folder / "depth.glsl") + volume + f"""
uniform float HalfWidth, GridStep, Height;
uniform int AllLayers;
void main() {{
    vec2 horizontal=(gl_FragCoord.xy-HalfWidth)*GridStep;
    vec3 p=vec3(horizontal.x, Height, horizontal.y);
    {weather}
    if (AllLayers==0) w.xy=vec2(0.0);
    result=vec4(density({density_args},true),density({density_args},false),w.z,v);
}}
"""
    return gl.program(read_shader(folder / "cumulus.vert"), fragment, str(root))


def run(args):
    gl = GL()
    shape_data = np.fromfile(args.shape, dtype=np.uint8)
    noise_data = np.fromfile(args.weather_noise, dtype="<f4")
    textures = {
        "Shape": volume_texture(gl, shape_data, 128, 0x8058, 0x1401),  # RGBA8
        "Noise": volume_texture(gl, noise_data, 32, 0x881A, 0x1406),   # RGBA16F
    }
    versions = [program(gl, path) for path in (args.baseline, args.candidate)]

    def draw(version, height, scale, all_layers=False):
        uniforms = {"Height": float(height), "GridStep": scale * SPACING,
                    "HalfWidth": WIDTH / 2., "SeaLevel": 63.,
                    "WeatherEvolution": 0., "ImpulseCount": 0, "AllLayers": int(all_layers)}
        return gl.draw(versions[version], WIDTH, WIDTH, textures, uniforms)

    checks = []

    def check(name, success, **measurements):
        checks.append({"name": name, "passed": bool(success), **measurements})

    # 2815 lies in the anvil, above the maximum viable body envelope even
    # with the highest regional base. 110 and 3350 bracket the entire storm.
    for height in (110, 425, 850, 1500, 2050, 2500, 2815, 3350):
        old = draw(0, height, 1.)
        new = draw(1, height, 4.)
        if height == 1500:
            thunder = old[:, :, 2] > .001
            err = float(np.max(np.abs(old[:, :, 2] - new[:, :, 2])))
            check("regional_storm_dilation", 0 < thunder.sum() < thunder.size and err <= EPSILON,
                  storm_pixels=int(thunder.sum()), pixels=int(thunder.size), maximum_strength_error=err)
            err = float(np.max(np.abs(old[thunder, 3] - new[thunder, 3])))
            check("storm_base_variation_dilation", err <= EPSILON, maximum_variation_error=err)
        visible = old[:, :, 0] > VISIBLE
        enlarged = new[:, :, 0] > VISIBLE
        old_count, new_count = int(visible.sum()), int(enlarged.sum())
        # X and Z pitch are each 4x on the candidate. Compare the occupied
        # point sets before interpreting the resulting sampled world areas.
        error = float(np.max(np.abs(old[:, :, :2] - new[:, :, :2])))
        mismatches = int(np.count_nonzero(visible != enlarged))
        if height in (110, 3350):
            check(f"outside_storm_vertical_band_y{height}",
                  old[:, :, :2].max() == 0. and new[:, :, :2].max() == 0.)
        else:
            old_area = old_count * SPACING ** 2
            new_area = new_count * (4. * SPACING) ** 2
            check(f"horizontal_density_and_area_y{height}",
                  0 < old_count < visible.size and mismatches == 0 and error <= EPSILON,
                  baseline_occupied=old_count, candidate_occupied=new_count,
                  baseline_square_blocks=old_area, candidate_square_blocks=new_area,
                  sampled_area_ratio=(new_area / old_area if old_area else None),
                  mismatched_cells=mismatches, maximum_density_error=error)

    # Both points use the same coordinates. Check natural nonstorm bands
    # only where neither revision reports a storm.
    for height in (80, 500, 850, 3120):
        old = draw(0, height, 1., True)
        new = draw(1, height, 1., True)
        calm = (old[:, :, 2] == 0.) & (new[:, :, 2] == 0.)
        error = float(np.max(np.abs(old[calm, :2] - new[calm, :2])))
        positive = int(np.count_nonzero(old[calm, 0] > 0.))
        check(f"ordinary_density_same_coordinates_y{height}", positive > 0 and error <= EPSILON,
              calm_pixels=int(calm.sum()), occupied=positive, maximum_density_error=error)
    return {
        "renderer": gl.glGetString(0x1F01).decode(), "grid": [WIDTH, WIDTH],
        "baseline_grid_spacing": SPACING, "candidate_grid_spacing": 4. * SPACING,
        "weather_noise_sha256": hashlib.sha256(noise_data).hexdigest(),
        "shape_sha256": hashlib.sha256(shape_data).hexdigest(),
        "volume_sha256": [hashlib.sha256((path / SHADERS / "volume.glsl").read_bytes()).hexdigest()
                          for path in (args.baseline, args.candidate)],
        "checks": checks, "passed": all(item["passed"] for item in checks),
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", required=True, type=Path)
    parser.add_argument("--candidate", type=Path, default=ROOT)
    parser.add_argument("--shape", type=Path, default=ROOT / ASSETS / "clouds/shape128.rgba8")
    parser.add_argument("--weather-noise", type=Path, default=ROOT / "build/weather-tests/weather-noise.f32")
    parser.add_argument("--report", type=Path)
    options = parser.parse_args()
    result = run(options)
    output = json.dumps(result, indent=2, allow_nan=False)
    if options.report:
        options.report.parent.mkdir(parents=True, exist_ok=True)
        options.report.write_text(output + "\n", encoding="utf-8")
    print(output)
    raise SystemExit(0 if result["passed"] else 1)
