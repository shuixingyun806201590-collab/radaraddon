"""Deterministic synthetic fixtures. All timings passed to Pulse are simulated."""
import threading
import unittest
from dataclasses import replace
from unittest.mock import patch

import pulse_reference as api
from pulse_reference import IDENTITY, MS, Pose, Pulse, Snapshot

W, H = 24, 16
N = W * H


def pan(x=0, y=0):
    values = list(IDENTITY)
    values[3], values[7] = 2*x/W, -2*y/H
    return values


def frame(**overrides):
    values = dict(epoch=0, sequence=1, time_ns=0, width=W, height=H,
                  world=range(N), final=range(N), hud_mask=bytes(N),
                  depth=[.7]*N, velocity=[(0., 0.)]*N)
    return Snapshot(**{**values, **overrides})


def late(t=20, x=0, y=0):
    return Pose(0, t*MS, pan(x, y))


def once(a, p):
    pulse = Pulse()
    assert pulse.publish(a)
    return pulse.poll(20*MS, p)


class Scheduling(unittest.TestCase):
    def test_deadline_and_hard_cap(self):
        for d in (18, 20, 22):
            for limit in (1, 2, 3):
                pulse = Pulse(d, limit)
                a = frame()
                self.assertIsNone(pulse.poll(0, None))
                self.assertTrue(pulse.publish(a))
                for n in range(limit):
                    t = d + n*10
                    self.assertIsNone(pulse.poll(t*MS-1, None))
                    out = pulse.poll(t*MS, late(t, 1))
                    self.assertEqual((out.reason, out.pixels[3]), ("warp", 2))
                    self.assertIsNone(pulse.poll(t*MS, late(t)))
                cap = pulse.poll((d+10*limit)*MS, None)
                self.assertEqual((cap.reason, cap.pixels), ("limit", a.final))
                self.assertIsNone(pulse.poll(200*MS, None))
                s = pulse.counters
                self.assertEqual((s.attempts, s.candidates, s.cap_holds), (limit, limit, 1))
                self.assertGreaterEqual(s.mean_cpu_ms, 0)

    def test_invalid_parameters(self):
        for d, n in ((17, 1), (23, 1), (20, 0), (20, 4), (20, 1.5)):
            with self.assertRaises(ValueError):
                Pulse(d, n)
        for args in ({"depth": []}, {"hud_mask": b''}, {"velocity": []},
                     {"world": [-1]*N}, {"clip_to_world": [float("inf")]*16}):
            with self.assertRaises(ValueError):
                frame(**args)

    def test_delayed_poll_and_stale(self):
        pulse = Pulse()
        pulse.publish(frame())
        self.assertEqual(pulse.poll(45*MS, late(45)).reason, "warp")
        self.assertIsNone(pulse.poll(46*MS, late(46)))
        self.assertEqual(pulse.poll(81*MS, late(81)).reason, "stale")
        self.assertEqual(pulse.counters.clarity_holds, 1)

    def test_real_priority_and_reset(self):
        pulse = Pulse(limit=1)
        a = frame()
        self.assertTrue(pulse.publish(a))
        pulse.poll(20*MS, late())
        b = replace(a, sequence=2, time_ns=24*MS)
        self.assertTrue(pulse.publish(b))
        self.assertFalse(pulse.publish(a))
        self.assertFalse(pulse.publish(replace(b, sequence=3)))
        self.assertFalse(pulse.publish(replace(b, sequence=3, time_ns=25*MS, width=H, height=W)))
        self.assertIsNone(pulse.poll(43*MS, late(43)))
        self.assertEqual(pulse.poll(44*MS, late(44)).sequence, 2)
        epoch = pulse.cut()
        self.assertIsNone(pulse.poll(65*MS, late(65)))
        self.assertFalse(pulse.publish(a))
        self.assertTrue(pulse.publish(replace(a, epoch=epoch, width=H, height=W)))
        self.assertEqual(pulse.poll(20*MS, late()).reason, "pose")

    def test_handoff_while_calculating(self):
        # Controlled interleavings. A real publisher must run while the consumer is busy.
        for cut in (False, True):
            pulse = Pulse()
            pulse.publish(frame())
            go = threading.Event()
            received = []
            started = threading.Event()
            warp = api.reproject

            def pause(*args):
                started.set()
                if not go.wait(3):
                    raise AssertionError("real-publisher lock held during warp")
                return warp(*args)

            with patch.object(api, "reproject", pause):
                worker = threading.Thread(target=lambda: received.append(pulse.poll(20*MS, late())))
                worker.start()
                try:
                    self.assertTrue(started.wait(3))
                    if cut:
                        pulse.cut()
                    else:
                        self.assertTrue(pulse.publish(frame(sequence=2, time_ns=21*MS)))
                finally:
                    go.set()
                    worker.join(3)
            self.assertEqual(received, [None])
            self.assertEqual((pulse.counters.superseded, pulse.counters.candidates), (1, 0))

    def test_pose_freshness(self):
        for p in (None, late(0), late(11), late(21)):
            out = once(frame(), p)
            self.assertEqual(out.reason, "pose")


class Image(unittest.TestCase):
    def test_owned_snapshot(self):
        pix = list(range(N))
        hud, depth, v = bytearray(N), [.7]*N, [[0, 0] for _ in range(N)]
        source, target = pan(), pan(x=1)
        a = frame(world=pix, final=pix, hud_mask=hud, depth=depth, velocity=v, clip_to_world=source)
        p = Pose(0, 20*MS, target)
        pix[:] = [0]*N
        depth[:] = [float("nan")]*N
        v[2][0] = 1
        hud[:] = bytes([1])*N
        source[3] = target[3] = 7
        out = once(a, p)
        self.assertEqual((out.reason, out.pixels[3], a.final[3]), ("warp", 2, 3))

    def test_exact_pixels_and_hud(self):
        mask = bytearray(N)
        final = list(range(N))
        for i in (0, 24, 46, W*8+12, N-1):
            mask[i], final[i] = 1, 0x8100ffff
        a = frame(hud_mask=mask, final=final)
        self.assertEqual(once(a, late()).pixels, a.final)
        out = once(a, late(x=1))
        for j, value in enumerate(out.pixels):
            self.assertEqual(value, a.final[j] if mask[j] or j%W == 0 else a.world[j-1])
        self.assertEqual(out.pixels.count(0x8100ffff), 5)

    def test_matrix_and_object_motion(self):
        a = frame(clip_to_world=pan(x=-1), velocity=[(.05, 0)]*N)
        # -1 from A inverse, +2 from camera, +1 residual object motion.
        out = once(a, late(x=2))
        self.assertEqual((out.reason, out.pixels[4]), ("warp", 2))
        self.assertEqual(once(frame(), late(y=1)).pixels[W+5], 5)
        # Perspective divide changes horizontal translation with depth.
        m = pan(x=1)
        m[14] = .25
        p = Pose(0, 20*MS, m)
        near = once(frame(depth=[.50]*N), p)
        far = once(frame(depth=[.62]*N), p)
        self.assertEqual((near.reason, far.reason), ("warp", "warp"))
        self.assertEqual((near.pixels[2], far.pixels[2]), (1, 0))

    def test_closer_surface_wins_projection_collision(self):
        # Two texels land at x=4. Both are within the allowed depth difference.
        d, v = [.70]*N, [(0, 0)]*N
        d[4], v[3] = .69, (.05, 0)
        out = once(frame(depth=d, velocity=v), late())
        self.assertEqual((out.reason, out.pixels[4]), ("warp", 4))
        d[4] = .71
        out = once(frame(depth=d, velocity=v), late())
        self.assertEqual((out.reason, out.pixels[4]), ("warp", 3))

    def test_depth_and_velocity_rejection(self):
        depth = [.9 if i % W < W//2 else .99 for i in range(N)]
        out = once(frame(depth=depth), late(x=1))
        self.assertEqual((out.reason, out.rejected_pixels), ("warp", 2*H))
        self.assertEqual(out.pixels[W//2], W//2)
        for bad in ((float("nan"), 1), (3, 0), (0, float("-inf"))):
            v = [(0, 0)]*N
            v[5] = bad
            out = once(frame(velocity=v), late(x=1))
            self.assertEqual((out.reason, out.pixels[5:7]), ("warp", (5, 6)))

    def test_fast_turn_and_edge_coverage(self):
        a = frame()
        for p in (late(x=4), Pose(0, 20*MS, [0]*16)):
            self.assertEqual(once(a, p).reason, "turn")
        for a in (frame(depth=[float("nan")]*N), frame(hud_mask=bytes([1])*N),
                  frame(depth=[.1, .99]*(N//2))):
            out = once(a, late(x=1))
            self.assertEqual((out.reason, out.pixels), ("coverage", a.final))


if __name__ == "__main__":
    unittest.main(verbosity=2)
