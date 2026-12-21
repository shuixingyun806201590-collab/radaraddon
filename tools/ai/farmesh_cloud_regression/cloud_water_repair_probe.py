"""Render the actual cloud repair pass in an isolated OpenGL context."""
from pathlib import Path
import numpy as np
from cloud_temporal_probe import Probe
from gl_harness import depth_for


def run():
    w, h = 48, 24
    probe = Probe(Path(__file__).resolve().parents[3], w, h)
    gl = probe.gl
    params = {**probe.common, "Camera": (0., 640., 0.), "Sun": (0., 1., 0.),
              "CloudLight": (.95, .98, 1.), "SkyLight": (.6, .65, .7),
              "SeaLevel": 63., "Frame": 0., "SunSamples": 5,
              "FullResolution": 1, "HasFar": 1, "FarPlanes": (32., 100000.)}
    field = probe.volume_field()
    y, x = np.indices((h, w))
    mask = ((x + y) % 3 != 0).astype(np.float32)
    checked = 0
    for distance in (150., 1500., 12000.):
        depths = {**probe.depth, "FarDepth": np.full_like(mask, depth_for(distance, 32., 100000.))}
        def draw(extra, repair):
            return gl.draw(probe.programs["cumulus"], w, h, {**depths, **field, **extra},
                           {**params, "WaterRepair": repair}, outputs=2, half_colour=True)
        ref, exact = draw({}, 0)
        assert np.isfinite(ref).all() and np.isfinite(exact).all()
        prior = np.full_like(ref, .125)
        meta = exact.copy()
        meta[:, :w//3, 1] = 64000.
        meta[:, 2*w//3:, 3] = 0.
        replace = (mask > .5) & ((x < w//3) | (x >= 2*w//3))
        actual, info = draw({"WaterMask": mask, "BaseCloud": prior, "BaseMeta": meta}, 1)
        for got, original, recomputed in ((actual, prior, ref), (info, meta, exact)):
            assert np.array_equal(got[~replace], original[~replace])
            np.testing.assert_allclose(got[replace], recomputed[replace], rtol=1e-5, atol=1e-5)
        checked += mask.size
    print("Water repair pixels passed:", checked)


if __name__ == "__main__":
    run()
