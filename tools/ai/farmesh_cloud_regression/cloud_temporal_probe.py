#!/usr/bin/env python3
"""Read-only temporal cloud diagnosis using actual native-GL production shaders.

Two evidence layers are deliberately separate. Analytic optical-depth images
test the resolve contract, including deliberately invalid history. A controlled
3D density field then supplies *all* fresh colour/depth through the unchanged
production volume integrator. Neither layer is a captured Minecraft scene or a
performance benchmark. No production source is rewritten by this probe.
"""
from __future__ import annotations

import argparse
import ctypes as C
import hashlib
import json
from pathlib import Path

import numpy as np

from gl_harness import GL, depth_for, perspective, read_shader


ROOT = Path(__file__).resolve().parents[3]
PHASES = (0, 3, 1, 2)
BASELINE_GUARD_FAILURES = {
    "selected_measured_clear_clears_old_cloud",
    "selected_measured_clear_survives_invalid_history",
    "selected_current_trace_is_default_after_history_loss",
    "unselected_empty_neighborhood_keeps_valid_cloud",
    "partial_history_support_does_not_push_cloud_mean_to_scene",
    "roundoff_clear_history_does_not_revive_neighbor_cloud",
}


class TemporalGL(GL):
    """Same native backend, with the production half-float colour attachment."""

    def draw(self, program, width, height, textures=None, uniforms=None, outputs=1,
             *, half_colour=False):
        self.glActiveTexture(0x84C0)
        framebuffer = C.c_uint()
        self.glGenFramebuffers(1, C.byref(framebuffer))
        self.glBindFramebuffer(0x8D40, framebuffer.value)
        for i in range(outputs):
            target = self.texture(np.zeros((height, width, 4), np.float32))
            if i == 0 and half_colour:
                self.glTexImage2D(0x0DE1, 0, 0x881A, width, height, 0,
                                  0x1908, 0x1406, None)  # GL_RGBA16F
            self.glFramebufferTexture2D(0x8D40, 0x8CE0 + i, 0x0DE1, target, 0)
        attachments = (C.c_uint * outputs)(*(0x8CE0 + i for i in range(outputs)))
        self.glDrawBuffers(outputs, attachments)
        if self.glCheckFramebufferStatus(0x8D40) != 0x8CD5:
            raise AssertionError("Incomplete temporal framebuffer")
        self.glViewport(0, 0, width, height)
        self.glUseProgram(program)
        for unit, (name, data) in enumerate((textures or {}).items()):
            self.glActiveTexture(0x84C0 + unit)
            if isinstance(data, tuple):
                target, texture = data
            else:
                target = 0x0DE1
                texture = data if isinstance(data, int) else self.texture(data)
            self.glBindTexture(target, texture)
            self.uniform(program, name, unit)
        for name, value in (uniforms or {}).items():
            self.uniform(program, name, value)
        self.glClearColor(0, 0, 0, 0)
        self.glClear(0x4000)
        self.glDrawArrays(0x0004, 0, 3)
        self.glFinish()
        results = []
        for i in range(outputs):
            result = np.empty((height, width, 4), np.float32)
            self.glReadBuffer(0x8CE0 + i)
            self.glReadPixels(0, 0, width, height, 0x1908, 0x1406, result.ctypes.data)
            results.append(result)
        error = self.glGetError()
        if error:
            raise AssertionError(f"OpenGL error 0x{error:04x}")
        return results[0] if outputs == 1 else results


class Probe:
    def __init__(self, root, width=64, height=32, phase_fixture=None):
        self.root = root
        self.width, self.height = width, height
        self.gl = TemporalGL()
        folder = root / "src/main/resources/assets/radaraddon/shaders/cloud"
        vertex = (folder / "cumulus.vert").read_text()
        self.sources = {name: read_shader(folder / f"{name}.frag")
                        for name in ("cumulus", "resolve", "composite")}
        self.layered_wind = "ShearDelta" in self.sources["resolve"]
        # Independent ABI expectation. Do not infer the expected cap from
        # the very constant whose shader behaviour the clipping guards test.
        self.reach = 64000. if self.layered_wind else 14000.
        self.periodic_volume = "WeatherPhase" in self.sources["cumulus"]
        self.full_recovery = "uniform int FullResolution;" in self.sources["cumulus"]
        self.phase_fixture_path = phase_fixture
        self.phase_fixture = json.loads(phase_fixture.read_text()) if phase_fixture else None
        if self.phase_fixture and self.phase_fixture["failed_checks"]:
            raise AssertionError("Actual Java motion producer did not pass its own checks")
        if self.periodic_volume and self.phase_fixture:
            for relative, expected in self.phase_fixture["source_sha256"].items():
                if hashlib.sha256((root / relative).read_bytes()).hexdigest() != expected:
                    raise AssertionError("Motion producer hash does not match tested Java: " + relative)
        self.programs = {name: self.gl.program(vertex, source, "temporal " + name)
                         for name, source in self.sources.items()}
        # Only the reference entry point differs. The entire production volume
        # function and all its weather, lighting, density and integration remain.
        direct_prefix = self.sources["cumulus"].split("void main()", 1)[0]
        direct = direct_prefix + """
void main() {
    float mean, scene;
    cloud = traceCloud(uv, floor(gl_FragCoord.xy), Frame, mean, scene);
    metadata = REFERENCE_METADATA;
}
"""
        # Older frozen volume fixtures also take a per-frame jitter argument.
        if "uniform float Frame;" not in direct_prefix:
            direct = direct.replace("), Frame, mean, scene)", "), mean, scene)")
        direct = direct.replace("REFERENCE_METADATA", "vec4(mean, scene, 0.0, 1.0)"
                                if "out vec4 metadata;" in direct_prefix else "vec2(mean, scene)")
        self.direct = self.gl.program(vertex, direct, "full-ray same-volume reference")
        self.projection = perspective(aspect=width / height)
        self.inverse = np.linalg.inv(self.projection)
        self.sky = np.ones((height, width), np.float32)
        self.depth = {"SceneDepth": self.sky, "FarDepth": self.sky, "DhDepth": self.sky}
        self.common = {
            "InverseProjection": self.inverse, "InverseView": np.eye(4),
            "PreviousViewProjection": self.projection,
            "PreviousInverseViewProjection": self.inverse,
            "CurrentViewProjection": self.projection,
            "Resolution": (float(width), float(height)),
            "HasFar": 0, "HasDh": 0, "FarPlanes": (.05, 100000.),
            "DhPlanes": (7.5, 12000.), "WindDelta": 0.,
        }

    def resolve(self, fresh, meta, history, old_meta, phase, *, valid=True,
                delta=(0., 0., 0.), linear_history=True, wind_delta=0., scene_depth=None,
                eye_altitude=0., shear=(0., 0., 0., 0.), far_depth=None, dh_depth=None):
        # Production history colours are LINEAR; metadata is NEAREST. Ordinary
        # ndarray inputs in the older harness default to NEAREST, so be explicit.
        color_texture = self.gl.texture(history, linear=linear_history)
        textures = {**self.depth, "Fresh": fresh, "FreshMeta": meta[..., :2],
                    "History": color_texture, "HistoryMeta": old_meta}
        if scene_depth is not None:
            textures["SceneDepth"] = scene_depth
        values = {**self.common, "SampleOffset": (float(phase & 1), float(phase >> 1)),
                  "HistoryValid": int(valid), "CameraDelta": delta, "WindDelta": wind_delta,
                  "EyeAltitude": float(eye_altitude), "ShearDelta": shear}
        for tag, axial in (("Far", far_depth), ("Dh", dh_depth)):
            if axial is None:
                continue
            planes = (64., 100000.)
            values["Has" + tag] = 1
            values[tag + "Planes"] = planes
            textures[tag + "Depth"] = np.full_like(self.sky, depth_for(axial, *planes))
        return self.gl.draw(self.programs["resolve"], self.width, self.height,
                            textures, values, outputs=2, half_colour=True)

    def plane(self, camera_x=0., *, depth=1000., edge=18., width=36.):
        y, x = np.mgrid[:self.height, :self.width].astype(np.float64)
        x_eye = ((x + .5) / self.width * 2 - 1) / self.projection[0, 0]
        y_eye = ((y + .5) / self.height * 2 - 1) / self.projection[1, 1]
        mean = depth * np.sqrt(1 + x_eye * x_eye + y_eye * y_eye)
        # An analytic absorbing plane, not a claim about the production volume.
        tau = 2.0 * (1 + np.tanh((depth * x_eye + camera_x - edge) / width)) / 2
        alpha = 1 - np.exp(-tau)
        color = alpha[..., None] * np.array([.75, .80, .85, 1.])
        meta = np.stack((mean, np.full_like(mean, self.reach),
                         np.zeros_like(mean), np.ones_like(mean)), axis=-1)
        return color.astype(np.float32), meta.astype(np.float32)

    @staticmethod
    def select(color, meta, phase):
        return color[(phase >> 1)::2, (phase & 1)::2], meta[(phase >> 1)::2, (phase & 1)::2]

    def contract_sequence(self, name, *, movement_pixels=0., history_mode="normal", frames=32):
        history = np.zeros((self.height, self.width, 4), np.float32)
        old_meta = np.zeros_like(history)
        dx = movement_pixels * 1000. / (self.projection[0, 0] * self.width / 2)
        outputs, references, metadata = [], [], []
        for frame in range(frames):
            reference, full_meta = self.plane(frame * dx)
            phase = PHASES[frame % 4]
            fresh, meta = self.select(reference, full_meta, phase)
            valid = frame > 0 and history_mode != "always_invalid"
            if history_mode == "invalidate_every_four" and frame % 4 == 0:
                valid = False
            result, result_meta = self.resolve(fresh, meta, history, old_meta, phase,
                                               valid=valid, delta=(dx if frame else 0., 0., 0.))
            outputs.append(result); references.append(reference); metadata.append(result_meta)
            history, old_meta = result, result_meta
        return summarize_sequence(name, outputs, references, metadata, self.width,
                                  history_mode=history_mode, movement_pixels=movement_pixels,
                                  evidence_layer="analytic_resolve_contract")

    def age_threshold(self):
        reference, meta = self.plane()
        history, _ = self.plane(camera_x=-45.)
        phase = 3  # The central even/even pixel is not selected.
        fresh, fresh_meta = self.select(reference, meta, phase)
        measured = []
        images = []
        for age in (3., 3.999, 4.):
            old = meta.copy(); old[..., 2] = age
            out, out_meta = self.resolve(fresh, fresh_meta, history, old, phase)
            images.append(out)
            measured.append({"input_age": age,
                             "alpha": float(out[self.height // 2, self.width // 2, 3]),
                             "output_age": float(out_meta[self.height // 2, self.width // 2, 2])})
        return {"name": "history_age_four_hard_cut", "evidence_layer": "analytic_resolve_contract",
                "scope": "Deliberately stale, geometrically valid history; a hard-cut measurement is not proof that real volume reaches it periodically.",
                "measurements": measured,
                "max_alpha_jump_at_threshold": float(np.max(np.abs(images[2][..., 3] - images[1][..., 3])))}

    def filter_boundary(self):
        history, old_meta = self.plane(camera_x=0., edge=18.)
        # Deliberately unresolved adjacent history cells: their zero colour is
        # not an observed transparent ray. The baseline production validity test
        # examines only nearest metadata before linearly filtering colour.
        split = self.width // 2 + 1
        old_meta[:, split:, 3] = 0
        history[:, split:] = 0
        results = []
        for shift in np.linspace(.25, 1.25, 41):
            dx = float(shift) * 1000. / (self.projection[0, 0] * self.width / 2)
            reference, meta = self.plane(camera_x=dx)
            fresh, fresh_meta = self.select(reference, meta, 3)
            linear, linear_meta = self.resolve(fresh, fresh_meta, history, old_meta, 3, delta=(dx, 0., 0.))
            nearest, _ = self.resolve(fresh, fresh_meta, history, old_meta, 3,
                                      delta=(dx, 0., 0.), linear_history=False)
            y, x = self.height // 2, self.width // 2
            results.append({"camera_shift_pixels": float(shift), "direct_alpha": float(reference[y, x, 3]),
                            "production_linear_alpha": float(linear[y, x, 3]),
                            "nearest_colour_control_alpha": float(nearest[y, x, 3]),
                            "output_age": float(linear_meta[y, x, 2])})
        return {"name": "linear_colour_nearest_validity_boundary",
                "evidence_layer": "analytic_resolve_contract",
                "scope": "Controlled unresolved history neighbor; NEAREST colour is a diagnostic control, not a proposed production fix.",
                "measurements": results,
                "max_adjacent_step_alpha": max(abs(b["production_linear_alpha"] - a["production_linear_alpha"])
                                               for a, b in zip(results, results[1:])),
                "max_direct_adjacent_step_alpha": max(abs(b["direct_alpha"] - a["direct_alpha"])
                                                      for a, b in zip(results, results[1:]))}

    def guards(self):
        """Narrow behavioral contracts for a temporal repair, not volume images."""
        h, w = self.height, self.width
        center = (h // 2, w // 2)
        base_color = np.empty((h // 2, w // 2, 4), np.float32)
        base_color[...] = np.array([.75, .80, .85, 1.]) * .8
        base_meta = np.empty_like(base_color); base_meta[...] = [500., self.reach, 0., 1.]
        history = np.empty((h, w, 4), np.float32)
        history[...] = np.array([.75, .80, .85, 1.]) * .8
        history_meta = np.empty_like(history); history_meta[...] = [500., self.reach, 0., 1.]
        checks = []

        def check(name, fresh, meta, old, old_meta, phase, expected_alpha, **kwargs):
            out, out_meta = self.resolve(fresh, meta, old, old_meta, phase, **kwargs)
            observed = float(out[center][3])
            checks.append({"name": name, "expected_alpha": expected_alpha,
                           "observed_alpha": observed, "output_age": float(out_meta[center][2]),
                           "output_validity": float(out_meta[center][3]),
                           "passed": bool(abs(observed - expected_alpha) < .001
                                          and np.all(np.isfinite(out)) and np.all(np.isfinite(out_meta)))})

        fresh = base_color.copy(); meta = base_meta.copy()
        fresh[h // 4, w // 4] = 0.; meta[h // 4, w // 4, 0] = 1.
        check("selected_measured_clear_clears_old_cloud", fresh, meta, history, history_meta, 0, 0.)
        check("selected_measured_clear_survives_invalid_history", fresh, meta, history, history_meta, 0, 0., valid=False)
        fresh = np.zeros_like(base_color); meta = base_meta.copy(); meta[..., 0] = 1.
        fresh[h // 4, w // 4] = base_color[0, 0]; meta[h // 4, w // 4, 0] = 500.
        check("selected_current_trace_is_default_after_history_loss", fresh, meta, history, history_meta, 0, .8, valid=False)

        empty = np.zeros_like(base_color); empty_meta = base_meta.copy(); empty_meta[..., 0] = 1.
        check("unselected_empty_neighborhood_keeps_valid_cloud", empty, empty_meta, history, history_meta, 3, .8)
        check("unselected_empty_without_valid_history_stays_clear", empty, empty_meta, history, history_meta, 3, 0., valid=False)
        for name, component, value in (
                ("invalid_metadata", 3, 0.), ("expired_age_four", 2, 4.),
                ("negative_mean", 0, -5.), ("zero_mean", 0, 0.),
                ("nan_mean", 0, float("nan")), ("infinite_mean", 0, float("inf")),
                ("mean_beyond_current_scene", 0, self.reach + 1000.), ("negative_scene", 1, -5.),
                ("nan_scene", 1, float("nan")), ("infinite_age", 2, float("inf"))):
            old_meta = history_meta.copy(); old_meta[..., component] = value
            check("unselected_empty_rejects_" + name, empty, empty_meta, history, old_meta, 3, 0.)
        check("unselected_empty_rejects_outside_reprojection", empty, empty_meta, history, history_meta, 3, 0., delta=(5000., 0., 0.))
        # Camera moved forward past the old cloud: old -Z500 minus current
        # camera delta -Z600 puts that old point at current +Z100, behind view.
        check("unselected_empty_rejects_behind_camera", empty, empty_meta, history, history_meta, 3, 0., delta=(0., 0., -600.))
        foreground = np.full((h, w), depth_for(100., .05, 1024.), np.float32)
        _, scene_meta = self.plane(depth=100.)
        fore_meta = empty_meta.copy(); fore_meta[..., 1] = scene_meta[1::2, 1::2, 0]
        check("unselected_empty_rejects_cloud_behind_foreground", empty, fore_meta, history, history_meta, 3, 0., scene_depth=foreground)
        partial_meta = history_meta.copy(); partial_meta[:, w // 2 + 1:, 3] = 0.
        partial, partial_out_meta = self.resolve(empty, empty_meta, history, partial_meta, 3,
                                                 delta=(3., 0., 0.))
        alpha, mean = float(partial[center][3]), float(partial_out_meta[center][0])
        checks.append({"name": "partial_history_support_does_not_push_cloud_mean_to_scene",
                       "expected_mean_interval": [480., 520.], "observed_mean": mean,
                       "observed_alpha": alpha,
                       "passed": bool(480. < mean < 520. and .01 < alpha < .799
                                      and np.all(np.isfinite(partial)) and np.all(np.isfinite(partial_out_meta)))})
        old_clear = np.zeros_like(history)
        old_clear_meta = history_meta.copy(); old_clear_meta[..., 0] = 1.; old_clear_meta[..., 1] = 100.
        check("short_old_clear_ray_cannot_hide_newly_revealed_cloud", base_color, base_meta,
              old_clear, old_clear_meta, 3, .8)
        # Reproduces the measured ~4e-7 colour left by a nearly-one valid
        # footprint in the earlier candidate; its depth is not a cloud centroid.
        roundoff = np.empty_like(history); roundoff[...] = np.array([.75, .80, .85, 1.]) * 4.17e-7
        roundoff_meta = history_meta.copy(); roundoff_meta[..., 0] = 1198.208; roundoff_meta[..., 2] = 1.
        neighbor_meta = base_meta.copy(); neighbor_meta[..., 0] = 1105.359
        check("roundoff_clear_history_does_not_revive_neighbor_cloud", base_color, neighbor_meta,
              roundoff, roundoff_meta, 3, 0.)
        if self.layered_wind:
            # A 15 km centroid now lies inside the sky range but must stay
            # occluded by real geometry at 14 km. Exercise each depth owner,
            # nearest-surface arbitration and the 64 km radial cap.
            far_history = history_meta.copy()
            far_history[..., 0] = 15000.
            check("15km_cloud_visible_in_clear_sky", empty, empty_meta, history, far_history, 3, .8)
            old_limit = history_meta.copy()
            old_limit[..., 1] = 14000.
            check("14km_history_cannot_certify_64km_sky", empty, empty_meta, history, old_limit, 3, 0.)
            for far, dh in ((14000., None), (None, 14000.), (38000., 14000.),
                            (14000., 38000.), (38000., None), (78000., None), (None, None)):
                axial = min(x for x in (far, dh, 100000.) if x is not None)
                _, plane = self.plane(depth=axial)
                expected = np.minimum(plane[..., 0], self.reach)
                current = empty_meta.copy()
                current[..., 1] = expected[1::2, 1::2]
                old = far_history.copy()
                old[..., 1] = expected
                out, metadata = self.resolve(empty, current, history, old, 3, far_depth=far, dh_depth=dh)
                error = float(np.max(np.abs(metadata[..., 1] - expected)))
                alpha = float(out[center][3])
                wanted = 0. if axial == 14000. else .8
                checks.append({"name": f"radial_clip_far_{far}_dh_{dh}",
                               "expected_alpha": wanted, "observed_alpha": alpha,
                               "max_range_error": error, "center_range": float(metadata[center][1]),
                               "passed": bool(error < 8. and abs(alpha - wanted) < .001
                                              and np.all(np.isfinite(out)) and np.all(np.isfinite(metadata)))})

            # A translating planar texture provides direction-sensitive history.
            # One pixel at Z=35 corresponds to ~1.26 blocks here. Test opposite
            # low/high drift and a partially sheared layer at world Y=925.
            _, sheet = self.plane(depth=35.)
            pixel_step = 70. / (self.projection[0, 0] * w)
            vertical = 35. / (self.projection[1, 1] * h)
            ramp = np.clip((np.arange(w) - w // 2) * .3 + .5, 0., 1.)
            stripes = history * (ramp / .8)[None, :, None].astype(np.float32)
            layer_meta = sheet[1::2, 1::2]
            for y in (160., 925., 3270.):
                def ease(lo, hi):
                    k = min(1., max(0., (y - lo) / (hi - lo)))
                    return k * k * (3. - 2. * k)
                shift = 1. - ease(250., 1600.) - ease(680., 3190.)
                check(f"wind_at_world_y_{int(y)}", empty, layer_meta, stripes, sheet, 3, .5 + .3 * shift,
                      eye_altitude=y - vertical, shear=(pixel_step, 0., -pixel_step, 0.))
            check("wind_invalid_history_uses_current", base_color, layer_meta, stripes, sheet, 3, .8,
                  valid=False, eye_altitude=160., shear=(pixel_step, 0., -pixel_step, 0.))
        return {"kind": "synthetic_temporal_repair_contracts",
                "tests": checks, "passed": sum(t["passed"] for t in checks),
                "failed": sum(not t["passed"] for t in checks)}

    def volume_field(self, body_offset=(0., 0.)):
        weather = np.empty((32, 32, 32, 4), np.float32)
        weather[...] = [.59, .1, .3, .5]  # Dry ordinary clouds; no low fog or storm.
        # Smooth, periodic, normalized shape fixture. These are not the game's
        # generated Perlin/Worley bytes. All opacity is generated by volume.glsl.
        n = 64
        z, y, x = np.mgrid[:n, :n, :n].astype(np.float64)
        coordinates = np.stack(((x + .5) / n, (y + .5) / n, (z + .5) / n), axis=-1)
        center = np.array([(.03 + body_offset[0]) % 1., .13, (.84 + body_offset[1]) % 1.])
        displacement = (coordinates - center + .5) % 1. - .5
        distance = np.sqrt(np.sum((displacement / np.array([.075, .16, .075])) ** 2, axis=-1))
        t = np.clip((distance - .55) / .45, 0, 1)
        shape = np.zeros((n, n, n, 4), np.float32)
        shape[..., 0] = 1 - t * t * (3 - 2 * t)
        return {"Noise": self.gl.texture3d(weather), "Shape": self.gl.texture3d(shape)}

    def volume_sequence(self, name, *, history_mode="normal", camera_step=0.,
                        animate_jitter=False, frames=32, field=None, motion_scenario=None):
        field = self.volume_field() if field is None else field
        history = np.zeros((self.height, self.width, 4), np.float32)
        old_meta = np.zeros_like(history)
        outputs, references, metadata, composites, composite_refs = [], [], [], [], []
        route_records, recovery_errors, recovery_meta = [], [], []
        cache = {}
        if self.periodic_volume and self.phase_fixture is None:
            raise AssertionError("New periodic volume requires --phase-fixture with actual Java producer output")
        scenario = motion_scenario or ("camera_translate_time_zero" if camera_step else "static_zero")
        motion_frames = self.phase_fixture["scenarios"][scenario] if self.phase_fixture else None
        routing_frames = (self.phase_fixture.get("routing", {}).get("scenarios", {}).get(history_mode)
                          if self.full_recovery and self.phase_fixture else None)
        if motion_frames is not None and frames > len(motion_frames):
            raise AssertionError("Not enough actual motion producer frames for " + scenario)
        for frame in range(frames):
            phase = PHASES[frame % 4]
            valid = frame > 0 and history_mode != "always_invalid"
            if history_mode == "invalidate_every_four" and frame % 4 == 0:
                valid = False
            if history_mode == "reset_resume" and frame == 12:
                valid = False
            if history_mode == "multiple_invalid_then_resume" and frame in (12, 13, 14):
                valid = False
            # The old shader/Renderer have no dense recovery ABI. Never apply
            # the new routing to that baseline simply because a uniform is absent.
            full_refresh = self.full_recovery and not valid
            trace_width, trace_height = ((self.width, self.height) if full_refresh
                                         else (self.width // 2, self.height // 2))
            resolve_executed, march_frame = not full_refresh, 0 if full_refresh else frame
            if routing_frames is not None:
                route = routing_frames[frame]
                if bool(route["history_valid"]) != valid:
                    raise AssertionError("Actual Java fixture does not match the requested history input")
                phase = int(route["phase"])
                full_refresh = bool(route["full_resolution"])
                trace_width, trace_height = map(int, route["march_size"])
                resolve_executed = bool(route["resolve_executed"])
                march_frame = int(route["march_frame"])
            jitter = float(march_frame) if animate_jitter else 0.
            values = {**self.common, "Camera": (frame * camera_step, 640., 0.),
                      "Sun": (0., 1., 0.), "CloudLight": (.95, .98, 1.),
                      "SkyLight": (.6, .65, .7), "SeaLevel": 63., "Time": 0.,
                      "Frame": jitter, "SunSamples": 5,
                      "FullResolution": int(full_refresh),
                      "SampleOffset": (float(phase & 1), float(phase >> 1))}
            delta, wind_delta = (camera_step if frame else 0., 0., 0.), 0.
            if motion_frames is not None:
                motion = motion_frames[frame]
                # Sampler units are bound by this harness, while every other
                # volume uniform comes directly from the actual Java method.
                uniforms = {k: v for k, v in motion["uniforms"].items() if k not in ("Noise", "Shape")}
                values.update(uniforms)
                delta = tuple(float(x) for x in uniforms["CameraDelta"])
                wind_delta = float(uniforms["WindDelta"])
                if not self.periodic_volume:
                    # Explicit original Java outputs for the old shader ABI.
                    # Do not feed a relative camera to the old absolute volume.
                    values["Camera"] = tuple(float(x) for x in motion["camera"])
                    values["Time"] = float(motion["old_time_seconds"])
                    wind_delta = float(motion["old_delta_seconds"])
            # Caching only identical calls avoids repeating the expensive volume
            # when diagnosing phase reconstruction of an exactly static field.
            motion_key = frame if scenario != "static_zero" else 0
            key = (motion_key, jitter, phase, full_refresh)
            ref_key = (motion_key, jitter, "reference")
            if key not in cache:
                cache[key] = self.gl.draw(self.programs["cumulus"], trace_width, trace_height,
                                         {**self.depth, **field}, values, outputs=2, half_colour=True)
            fresh, fresh_meta = cache[key]
            if ref_key not in cache:
                cache[ref_key] = self.gl.draw(self.direct, self.width, self.height,
                                             {**self.depth, **field}, values, outputs=2, half_colour=True)
            reference, reference_meta = cache[ref_key]
            if not resolve_executed:
                # The production recovery marcher writes the existing history
                # target itself; resolve is skipped and metadata is real RGBA.
                result, result_meta = fresh, fresh_meta
                recovery_errors.append(float(np.max(np.abs(result - reference))))
                recovery_meta.append({"frame": frame, "minimum_validity": float(np.min(result_meta[..., 3])),
                                      "maximum_age": float(np.max(result_meta[..., 2]))})
            else:
                result, result_meta = self.resolve(fresh, fresh_meta, history, old_meta, phase,
                                                   valid=valid, delta=delta, wind_delta=wind_delta,
                                                   eye_altitude=values["Camera"][1],
                                                   shear=values.get("ShearDelta", (0., 0., 0., 0.)))
            route_records.append({"frame": frame, "phase": phase, "history_valid": valid,
                                  "full_resolution": full_refresh,
                                  "march_frame": march_frame,
                                  "diagnostic_jitter_frame": jitter,
                                  "march_size": [trace_width, trace_height],
                                  "resolve_executed": resolve_executed})
            finished = self.gl.draw(self.programs["composite"], self.width * 2, self.height * 2,
                                    {**self.depth, **field,
                                     "Cloud": self.gl.texture(result, linear=True), "Metadata": result_meta}, values)
            # Resolve-free control uses independently traced full-history-resolution
            # rays then the *same* production display upsampler, avoiding a change
            # in the display spatial filter between the two paths.
            direct_meta = reference_meta.copy(); direct_meta[..., 2] = 0.; direct_meta[..., 3] = 1.
            # CumulusRenderer allocates COLORS with GL_LINEAR. Arrays passed directly
            # to this harness default to NEAREST, which was hidden by texelFetch in
            # the old compositor and is not the production upsampling contract.
            direct_finished = self.gl.draw(self.programs["composite"], self.width * 2, self.height * 2,
                                           {**self.depth, **field, "Cloud": self.gl.texture(reference, linear=True),
                                            "Metadata": direct_meta}, values)
            outputs.append(result); references.append(reference); metadata.append(result_meta)
            composites.append(finished); composite_refs.append(direct_finished)
            history, old_meta = result, result_meta
        report = summarize_sequence(name, outputs, references, metadata, self.width,
                                    history_mode=history_mode, camera_step_blocks=camera_step,
                                    jitter="Frame advances each frame" if animate_jitter else "Frame fixed at zero",
                                    motion_scenario=scenario if motion_frames else "explicit_test_uniforms",
                                    evidence_layer="actual_production_volume_with_controlled_3D_textures")
        report["display_composite"] = image_sequence_metrics(composites, composite_refs, warmup=12)
        report["routing_scenario"] = history_mode
        report["routing_records"] = route_records
        report["routing_scope"] = ("Actual extracted-Java draw-body records drive FullResolution, viewport, phase, Frame and resolve bypass; fixed-jitter controls explicitly override only the normal march Frame."
                                   if routing_frames is not None else
                                   "GPU follows the observed source route; no extracted-Java routing fixture was present. Baselines without FullResolution retain compact march plus resolve.")
        report["recovery"] = {"supported_by_production_ABI": self.full_recovery,
                              "full_refresh_frames": [r["frame"] for r in route_records if r["full_resolution"]],
                              "max_full_refresh_reference_component_error": max(recovery_errors) if recovery_errors else None,
                              "metadata": recovery_meta,
                              "passed": all(error < 2e-6 for error in recovery_errors)
                              and all(r["minimum_validity"] == 1. and r["maximum_age"] == 0. for r in recovery_meta)}
        report["per_frame_max_reference_component_error"] = [float(np.max(np.abs(a - b)))
                                                               for a, b in zip(outputs, references)]
        report["physical_scope"] = ("Unmodified volume.glsl makes colour, opacity and mean distance from a smooth normalized 3D shape fixture; "
                                    "dry ordinary cloud at camera Y640, sky depth, same production sunlight sample count. "
                                    "No alpha contour or cloud mean is manufactured for this evidence layer.")
        return report

    def clock_sequence(self, scenario):
        """Actual Java time/phase values into direct volume, without resolve."""
        if not self.phase_fixture:
            raise AssertionError("Clock diagnosis requires --phase-fixture")
        frames = self.phase_fixture["scenarios"][scenario]
        # Put the same smooth normalized fixture near the view at this world's
        # initial true body phase. This is a fixed 3D texture for the entire run,
        # not a time-varying input or manufactured per-frame opacity contour.
        initial_phase = frames[0]["uniforms"]["BodyPhase"]
        field = self.volume_field(body_offset=initial_phase)
        images, means = [], []
        for motion in frames:
            uniforms = {k: v for k, v in motion["uniforms"].items() if k not in ("Noise", "Shape")}
            values = {**self.common, **uniforms, "Frame": 0.}
            if not self.periodic_volume:
                values["Camera"] = tuple(float(x) for x in motion["camera"])
                values["Time"] = float(motion["old_time_seconds"])
            out, meta = self.gl.draw(self.direct, self.width, self.height,
                                     {**self.depth, **field}, values, outputs=2, half_colour=True)
            images.append(out); means.append(meta)
        alpha = np.asarray(images)[..., 3]
        difference = np.abs(np.diff(alpha, axis=0))
        y, x = np.unravel_index(np.argmax(np.ptp(alpha, axis=0)), alpha.shape[1:])
        stationary_steps = [int(i + 1) for i, d in enumerate(difference) if np.max(d) == 0.]
        return {
            "name": "direct_volume_clock_" + scenario,
            "evidence_layer": "actual_Java_uniforms_and_production_volume_without_temporal_resolve",
            "shader_time_abi": "periodic_CPU_phases_relative_camera" if self.periodic_volume else "original_absolute_float_Time_camera",
            "frames": len(frames), "jitter_frame": 0,
            "initial_ticks": frames[0]["ticks"], "shape_body_offset_cycles": initial_phase,
            "finite": bool(np.all(np.isfinite(images)) and np.all(np.isfinite(means))),
            "maximum_alpha": float(np.max(alpha)),
            "consecutive_identical_alpha_image_count": len(stationary_steps),
            "identical_image_frame_indices": stationary_steps,
            "per_frame_max_alpha_step": [float(np.max(d)) for d in difference],
            "per_frame_mean_alpha_step": [float(np.mean(d)) for d in difference],
            "largest_alpha_range_pixel_xy": [int(x), int(y)],
            "pixel_alpha": [float(a) for a in alpha[:, y, x]],
            "old_float_Time_values": [f["old_time_seconds"] for f in frames],
            "CPU_delta_seconds": [f["deltaSeconds"] for f in frames],
            "scope": "The smooth normalized shape is shifted once to place a cloud in view; exact production volume makes every alpha. Real Java fixtures supply time/camera/phases. No history or interleaving can cause the measured pauses.",
        }


def image_sequence_metrics(outputs, references, *, warmup=12):
    actual = np.asarray(outputs)[..., 3]
    truth = np.asarray(references)[..., 3]
    error = actual - truth
    active = np.any((truth[warmup:] > .005) & (truth[warmup:] < .995), axis=0)
    # Include the adjacent truly clear pixels: a cloud resurrected just outside
    # the true contour must not be hidden by an alpha>0-only error mask.
    edge = active.copy()
    padded = np.pad(edge, 2)
    for dy in range(5):
        for dx in range(5):
            active |= padded[dy:dy + active.shape[0], dx:dx + active.shape[1]]
    # Border clipping is a different, legitimate loss of history. Keep the
    # reported cloud-edge maximum away from the viewport's reprojection margin.
    active[:2] = False; active[-2:] = False; active[:, :2] = False; active[:, -2:] = False
    if not np.any(active):
        raise AssertionError("Fixture has no resolved nontrivial cloud/opacity edge")
    last = error[warmup:]
    variation = np.ptp(last, axis=0)
    y, x = np.unravel_index(np.argmax(np.where(active, variation, -1)), variation.shape)
    phase_error = np.stack([np.mean(error[warmup:][np.arange(warmup, len(error)) % 4 == p], axis=0)
                            for p in range(4)])
    residual_steps = np.diff(error, axis=0)[warmup - 1:, active]
    return {
        "warmup_frames": warmup, "excluded_viewport_border_pixels": 2, "edge_pixels": int(np.sum(active)),
        "edge_mask": "Nontrivial reference alpha plus its two-pixel neighborhood, including truly clear contour pixels",
        "finite": bool(np.all(np.isfinite(actual)) and np.all(np.isfinite(truth))),
        "max_edge_temporal_error_range": float(np.max(variation[active])),
        "mean_edge_absolute_error": float(np.mean(np.abs(last[:, active]))),
        "max_error_step": float(np.max(np.abs(residual_steps))),
        "p95_error_step": float(np.percentile(np.abs(residual_steps), 95)),
        "max_four_phase_mean_error_range": float(np.max(np.ptp(phase_error, axis=0)[active])),
        "max_history_alpha_step": float(np.max(np.abs(np.diff(actual, axis=0)[warmup - 1:, active]))),
        "max_reference_alpha_step": float(np.max(np.abs(np.diff(truth, axis=0)[warmup - 1:, active]))),
        "largest_error_range_pixel_xy": [int(x), int(y)],
        "pixel_selection": "Each run chooses its own maximum error-range pixel; curves from different runs are not necessarily the same ray.",
        "pixel_output_alpha": [float(a) for a in actual[:, y, x]],
        "pixel_reference_alpha": [float(a) for a in truth[:, y, x]],
    }


def summarize_sequence(name, outputs, references, metadata, width, **details):
    report = {"name": name, **details, **image_sequence_metrics(outputs, references)}
    meta = np.asarray(metadata)
    truth = np.asarray(references)[..., 3]
    edge = (truth > .005) & (truth < .995)
    y, x = np.mgrid[:meta.shape[1], :meta.shape[2]]
    selected = np.stack([((x & 1) == (PHASES[i % 4] & 1)) & ((y & 1) == (PHASES[i % 4] >> 1))
                         for i in range(len(meta))])
    candidates = edge & ~selected
    candidates[:12] = False
    report.update({
        "unselected_nonexpired_carried_age_fraction": float(np.mean((meta[..., 2][candidates] > 0.)
                                                                   & (meta[..., 2][candidates] < 4.))) if np.any(candidates) else None,
        "unselected_age_four_fraction": float(np.mean(meta[..., 2][candidates] == 4.)) if np.any(candidates) else None,
        "history_age_observation_limit": "Age four can be carried history reaching its budget or candidate spatial fallback; these fractions are not an instrumented history-acceptance counter.",
        "metadata_age_max": float(np.max(meta[..., 2])),
        "metadata_age_at_least_four_count": int(np.count_nonzero(meta[12:, ..., 2] >= 4.)),
        "invalid_metadata_count": int(np.count_nonzero(meta[12:, ..., 3] < .5)),
        "all_metadata_finite": bool(np.all(np.isfinite(meta))),
    })
    x0, y0 = report["largest_error_range_pixel_xy"]
    report["pixel_metadata_age"] = [float(a) for a in meta[:, y0, x0, 2]]
    report["pixel_selected"] = [bool(s) for s in selected[:, y0, x0]]
    return report


def verify_routing(report, fixture_path):
    fixture = json.loads(fixture_path.read_text())
    if fixture["failed_checks"]:
        raise AssertionError("Actual Java routing fixture has failed checks")
    routing = fixture["routing"]
    renderer = "src/main/java/com/yourname/radaraddon/dhground/client/cloud/CumulusRenderer.java"
    if report["source_sha256"][renderer] != routing["renderer_sha256"]:
        raise AssertionError("Cannot certify routing against a different Renderer revision")
    fields = ("frame", "phase", "history_valid", "full_resolution", "march_frame", "march_size", "resolve_executed")
    errors, comparisons, sequences, jitter_controls = [], 0, 0, 0
    for result in report["actual_volume_results"]:
        expected = routing["scenarios"][result["routing_scenario"]]
        actual = result["routing_records"]
        if len(actual) != len(expected):
            errors.append(result["name"] + ": frame count mismatch")
            continue
        sequences += 1
        for observed, wanted in zip(actual, expected):
            for key in fields:
                comparisons += 1
                if observed[key] != wanted[key]:
                    errors.append(f"{result['name']} frame {observed['frame']} {key}: {observed[key]} != {wanted[key]}")
            jitter_controls += observed["diagnostic_jitter_frame"] != observed["march_frame"]
    return {"passed": not errors and sequences > 0, "matched_sequences": sequences,
            "field_comparisons": comparisons, "mismatches": errors,
            "declared_fixed_jitter_control_frames": jitter_controls,
            "actual_Java_checks": fixture["checks"], "actual_Java_failed_checks": fixture["failed_checks"],
            "renderer_sha256": routing["renderer_sha256"],
            "extracted_body_sha256": routing["extracted_body_sha256"],
            "fixture_sha256": hashlib.sha256(fixture_path.read_bytes()).hexdigest(),
            "scope": routing["scope"]}


def execute(root, *, layer="both", phase_fixture=None):
    probe = Probe(root, phase_fixture=phase_fixture)
    contracts, volumes, clocks = [], [], []
    guards = probe.guards() if layer in ("both", "contract", "guards", "stationary", "camera", "final") else None
    if layer in ("both", "contract"):
        contracts.extend([
            probe.contract_sequence("static_edge_valid_history"),
            probe.contract_sequence("static_edge_history_always_invalid", history_mode="always_invalid"),
            probe.contract_sequence("static_edge_history_invalid_every_four", history_mode="invalidate_every_four"),
            probe.contract_sequence("continuous_edge_quarter_pixel", movement_pixels=.25),
            probe.contract_sequence("continuous_edge_half_pixel", movement_pixels=.5),
            probe.age_threshold(), probe.filter_boundary(),
        ])
    if layer in ("both", "volume", "stationary"):
        field = probe.volume_field()
        volumes.append(probe.volume_sequence("volume_static_fixed_jitter_valid_history", field=field))
        if layer != "stationary":
            volumes.extend([
            probe.volume_sequence("volume_static_fixed_jitter_history_invalid", field=field, history_mode="always_invalid"),
            probe.volume_sequence("volume_static_fixed_jitter_invalidate_every_four", field=field, history_mode="invalidate_every_four"),
            probe.volume_sequence("volume_continuous_camera_fixed_jitter", field=field, camera_step=2.),
            probe.volume_sequence("volume_static_production_frame_jitter", field=field, animate_jitter=True),
            ])
    if layer == "clock":
        clocks = [probe.clock_sequence(scenario) for scenario in ("time_flow", "old_world_2p24")]
    if layer == "advection":
        volumes = [probe.volume_sequence("volume_Java_time_flow_production_jitter",
                                         motion_scenario="time_flow", animate_jitter=True)]
    if layer == "camera":
        volumes = [probe.volume_sequence("volume_continuous_camera_fixed_jitter", camera_step=2.)]
    if layer == "recovery":
        volumes = [probe.volume_sequence("volume_recovery_" + mode, history_mode=mode)
                   for mode in ("normal", "always_invalid", "invalidate_every_four",
                                "reset_resume", "multiple_invalid_then_resume")]
    if layer == "final":
        field = probe.volume_field()
        volumes = [probe.volume_sequence("volume_static_production_frame_jitter", field=field, animate_jitter=True),
                   probe.volume_sequence("volume_Java_time_flow_production_jitter", field=field,
                                         motion_scenario="time_flow", animate_jitter=True),
                   probe.volume_sequence("volume_continuous_camera_fixed_jitter", field=field, camera_step=2.)]
    files = sorted((root / "src/main/resources/assets/radaraddon/shaders/cloud").glob("*"))
    files += sorted((root / "src/main/java/com/yourname/radaraddon/dhground/client/cloud").glob("*.java"))
    return {"kind": "read_only_cloud_temporal_mechanism_diagnosis",
            "renderer": probe.gl.renderer, "version": probe.gl.version,
            "production_root": str(root), "history_resolution": [probe.width, probe.height],
            "display_resolution": [probe.width * 2, probe.height * 2],
            "production_formats": "native RGBA16F fresh/resolve colour; full-precision metadata; LINEAR history colour / NEAREST metadata",
            "probe_sha256": hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
            "contract_results": contracts, "actual_volume_results": volumes,
            "clock_volume_results": clocks,
            "repair_contracts": guards,
            "motion_producer": ({"path": str(phase_fixture), "checks": probe.phase_fixture["checks"],
                                 "failed_checks": probe.phase_fixture["failed_checks"],
                                 "source_sha256": probe.phase_fixture["source_sha256"],
                                 "report_sha256": hashlib.sha256(phase_fixture.read_bytes()).hexdigest()}
                                if phase_fixture else None),
            "source_sha256": {str(p.relative_to(root)): hashlib.sha256(p.read_bytes()).hexdigest()
                               for p in files if p.is_file()},
            "limits": ["Mechanism diagnosis, not a fix-pass suite or identification of the user's screenshot cause.",
                       "The analytic contract deliberately controls alpha and can inject unresolved/stale history; it is not volume evidence.",
                       "Actual-volume tests use controlled normalized shape/weather textures, not the game's generated texture bytes.",
                       "No Forge/Mixin/game integration, real server clock sequence, resolution-cap benchmark or hardware timing is exercised."]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--report", type=Path)
    parser.add_argument("--layer", choices=("both", "contract", "volume", "guards", "clock", "stationary", "advection", "camera", "recovery", "final"), default="both")
    parser.add_argument("--phase-fixture", type=Path, help="Actual Java cloud_motion_probe JSON uniforms")
    parser.add_argument("--expect-baseline-guards", action="store_true",
                        help="Require exactly the named original guard failures, never an arbitrary failure")
    parser.add_argument("--routing-fixture", type=Path, help="Verify native-GL route records against the actual extracted Java draw body")
    parser.add_argument("--verify-routing-report", type=Path,
                        help="Augment an existing GPU report with actual Java route verification, without rerunning GL")
    args = parser.parse_args()
    if args.verify_routing_report:
        if not args.routing_fixture:
            parser.error("--verify-routing-report requires --routing-fixture")
        if args.report and args.report.resolve() == args.verify_routing_report.resolve():
            parser.error("Preserve the original GPU report; choose a new output path")
        report = json.loads(args.verify_routing_report.read_text())
        report["saved_GPU_report"] = {"path": str(args.verify_routing_report),
                                      "sha256": hashlib.sha256(args.verify_routing_report.read_bytes()).hexdigest()}
    else:
        report = execute(args.root.resolve(), layer=args.layer, phase_fixture=args.phase_fixture)
    if args.routing_fixture:
        report["routing_verification"] = verify_routing(report, args.routing_fixture)
    guards = report["repair_contracts"]
    if args.expect_baseline_guards and guards is None:
        parser.error("--expect-baseline-guards requires a layer that includes guards")
    observed = {t["name"] for t in guards["tests"] if not t["passed"]} if guards else set()
    guard_result = observed == BASELINE_GUARD_FAILURES if args.expect_baseline_guards else not observed
    sequences = [*report["contract_results"], *report["actual_volume_results"], *report["clock_volume_results"]]
    finite = all(r.get("finite", True) and r.get("all_metadata_finite", True)
                 and r.get("display_composite", {}).get("finite", True)
                 and r.get("recovery", {}).get("passed", True) for r in sequences)
    report["process_gate"] = {"kind": "named_repair_contracts_and_finite_outputs_only_not_visual_acceptance",
                              "expected_original_guard_failures": args.expect_baseline_guards,
                              "guard_result": guard_result, "finite": finite}
    routing_passed = report.get("routing_verification", {}).get("passed", True)
    text = json.dumps(report, indent=2)
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(text + "\n")
    print(text)
    return 0 if guard_result and finite and routing_passed else 1


if __name__ == "__main__":
    raise SystemExit(main())

