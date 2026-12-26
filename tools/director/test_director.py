"""Regression tests for production planner, validator and assembler."""
import copy
import json
import re
import struct
import subprocess
import tempfile
import unittest
import wave
import zlib
from pathlib import Path
from unittest.mock import patch

from assemble_cut import assemble, executable, filters, sources, tempo
from assemble_promo import assemble_promo, merge_manifests, mix_graph
from plan_director import plan_take
from validate_director_plan import ARCHETYPES, read_json, validate

HERE = Path(__file__).resolve().parent


class DirectorTests(unittest.TestCase):
    def setUp(self):
        self.take = read_json(HERE / "take_v2_sample.json")
        self.plan = plan_take(self.take)

    def test_plan(self):
        p = self.plan
        self.assertEqual(p, read_json(HERE / "director_plan.json"))
        self.assertEqual({c["archetype"] for c in p["cameras"]}, ARCHETYPES)
        self.assertTrue(20 <= validate(p, self.take) <= 30)
        self.assertIs(p["output"]["subtitles"], False)
        self.assertEqual(p["timeline"][-1]["pacingTag"], "impact_hold")
        pairs = {cam["archetype"]: clip for cam, clip in zip(p["cameras"], p["timeline"])}
        self.assertEqual(pairs["intent_closeup"]["startTick"], 328-30)
        self.assertEqual(pairs["projectile_bridge"]["startTick"], 504)
        self.assertEqual(pairs["aftermath_pullback"]["startTick"], 552)
        self.assertTrue(pairs["lead_chase_dutch"]["startTick"] < 216 < pairs["lead_chase_dutch"]["endTick"])
        self.assertEqual(p["cameras"][1]["dollyStart"], [-14, 67.35, 8])

    def test_no_events(self):
        self.take["events"] = []
        for duration in (640, 400):
            self.take["durationTicks"] = duration
            self.take["frames"] = [f for f in self.take["frames"] if f["t"] < duration]
            p = plan_take(self.take)
            self.assertTrue(20 <= validate(p, self.take) <= 30)
            self.assertGreater(len({str(c.get("localOffset")) for c in p["cameras"]}), 2)

    def test_opening_cluster_and_ground_clearance(self):
        self.take["events"][1]["t"] = 0
        p = plan_take(self.take)
        self.assertEqual(p["cameras"][0]["dollyStart"], [-14, 67.35, 8])
        cpa = next(c for c in p["cameras"] if c["archetype"] == "cpa_whip_pass")
        self.assertGreater(cpa["anchor"][1], 72)
        self.assertGreater(p["cameras"][-1]["lookAt"][1], 72)

    def test_lineup_tracks_only_the_recorded_group_kind(self):
        event = self.take["events"][1]
        event["t"] = 0
        actors = self.take["frames"][0]["actors"]
        actors.extend(dict(id=kind, kind=kind, pos=[x, 65, 12], vel=[0, 0, 0])
                      for kind, x in (("ship", 1), ("vehicle", 2), ("living", 4)))
        for group, expected in (("infantry_line", "living"), ("ship_line", "ship"),
                                ("vehicle_line", "vehicle")):
            event["groupKind"] = group
            self.assertEqual(plan_take(self.take)["cameras"][0]["lookAtEntity"], expected)
        event["groupKind"] = "infantry_line"
        actors.pop()
        fallback = plan_take(self.take)["cameras"][0]
        self.assertNotIn("lookAtEntity", fallback)
        self.assertEqual(fallback["lookAt"], [1, 66.3, 12])
        actors.append(dict(id="pilot", kind="player", pos=[5, 65, 12], vel=[0, 0, 0]))
        self.assertEqual(plan_take(self.take)["cameras"][0]["lookAtEntity"], "pilot")

    def test_bad_take(self):
        with self.assertRaises(ValueError):
            plan_take(dict(self.take, durationTicks=399))
        with self.assertRaises(ValueError):
            plan_take(dict(self.take, frames=self.take["frames"][5:]))

    def test_intent_at_launch_keeps_the_lead_in(self):
        # A lock confirmed four ticks after launch, 26 ticks before impact.
        self.take["events"][2]["t"] = 328
        self.take["events"][4]["t"] = 324
        self.take["events"][5]["t"] = 354
        p = plan_take(self.take)
        pairs = {cam["archetype"]: clip for cam, clip in zip(p["cameras"], p["timeline"])}
        self.assertEqual(pairs["intent_closeup"]["startTick"], 298)
        self.assertEqual(pairs["intent_closeup"]["endTick"], 324)
        self.assertEqual(pairs["projectile_bridge"]["startTick"], 324)
        self.assertEqual(pairs["aftermath_pullback"]["startTick"], 354)
        self.assertTrue(20 <= validate(p, self.take) <= 30)

    def test_lineup_cannot_replace_matched_launch(self):
        self.take["events"][1]["t"] = 498
        plan = plan_take(self.take)
        shots = {c["archetype"]: s for c, s in zip(plan["cameras"], plan["timeline"])}
        self.assertEqual(shots["projectile_bridge"]["startTick"], 504)
        self.assertEqual(shots["aftermath_pullback"]["startTick"], 552)
        self.assertTrue(20 <= validate(plan, self.take) <= 30)

    def test_late_target_after_impact(self):
        t = self.take
        t["events"][2]["t"] = 550
        t["events"][4]["t"] = 394
        t["events"][5]["t"] = 425
        for frame in t["frames"]:
            frame["actors"][0]["vel"] = [0, 0, 0]
            frame["actors"][1:] = [
                dict(id="ship_55", kind="ship", pos=[10, 72, 126], vel=[0, 0, 2]),
                dict(id="trooper", kind="living", pos=[6, 65, 12], vel=[0, 0, 0])]
        plan = plan_take(t)
        pairs = list(zip(plan["cameras"], plan["timeline"]))
        self.assertTrue(20 <= validate(plan, t) <= 30)
        self.assertTrue(any(c["archetype"] == "intent_closeup" and shot["startTick"] == 520
                            for c, shot in pairs))
        self.assertTrue(any(shot["startTick"] == 425 for _, shot in pairs))
        self.assertTrue(any(c.get("lookAtEntity") == "trooper" for c, _ in pairs))
        self.assertTrue(any(c["archetype"] == "lead_chase_dutch" and c["followEntity"] == "ship_55"
                            for c, _ in pairs))

    def test_v1(self):
        self.plan["schemaVersion"] = 1
        del self.plan["cameras"][0]["archetype"]
        self.assertTrue(20 <= validate(self.plan) <= 30)
        self.plan["output"]["subtitles"] = True
        with self.assertRaises(ValueError):
            validate(self.plan)

    def test_rejections(self):
        for path, val in [
            (("schemaVersion",), 3), (("takeId",), "../bad"), (("output", "subtitles"), 0),
            (("output", "audio"), "false"), (("output", "fps"), True), (("output", "fps"), 121),
            (("timeline", 2, "caption"), ""), (("timeline", 1, "camId"), "unknown"),
            (("timeline", 1, "speed"), 0), (("timeline", 1, "speed"), float("nan")),
            (("timeline", 1, "pacingTag"), "invalid"), (("timeline", 0, "startTick"), -1),
            (("timeline", 1, "startTick"), 64), (("timeline", -1, "endTick"), 641),
            (("timeline", 1, "fadeInSec"), 6), (("cameras", 0, "rollDeg"), -8.01),
            (("cameras", 0, "rollDeg"), 8.01), (("cameras", 0, "dollyEnd"), [1, 2]),
            (("cameras", 1, "camId"), self.plan["cameras"][0]["camId"]),
            (("cameras", 0, "extra"), {"subtitleTrack": []}),
        ]:
            with self.subTest(path=path, val=val):
                p = copy.deepcopy(self.plan)
                item = p
                for key in path[:-1]:
                    item = item[key]
                item[path[-1]] = val
                with self.assertRaises(ValueError):
                    validate(p, self.take)

    def test_duration_bounds_and_actor(self):
        for speed in (.25, 4):
            p = copy.deepcopy(self.plan)
            for clip in p["timeline"]:
                clip["speed"] = speed
            with self.assertRaisesRegex(ValueError, "18–32"):
                validate(p)
        cam = self.plan["cameras"][2]
        cam["followEntity"] = "missing"
        validate(self.plan, self.take)
        del cam["lookAt"]
        with self.assertRaisesRegex(ValueError, "轨迹"):
            validate(self.plan, self.take)

    def test_filter_graph(self):
        self.assertEqual(tempo(.25), ["atempo=0.5", "atempo=0.500000000000"])
        self.assertEqual(tempo(4), ["atempo=2", "atempo=2.000000000000"])
        head, bridge, tail = [self.plan["timeline"][i] for i in (0, -2, -1)]
        self.assertIn("afade=t=in", filters(head, 30, 98, True)[-1])
        self.assertNotIn("fade=", str(filters(bridge, 30, 46, True)))
        self.assertIn("d=0.500000000", filters(tail, 30, 113, True)[-1])
        self.assertNotIn("-af", filters(tail, 30, 113, False))
        middle = dict(self.plan["timeline"][1], pacingTag="quiet_build")
        graph = filters(middle, 30, 90, True, first=False, last=False)
        self.assertNotIn("fade=", graph[1])
        self.assertIn("afade=t=in", graph[-1])
        self.assertIn("afade=t=out", graph[-1])
        explicit = dict(middle, fadeInSec=.2, fadeOutSec=.4)
        graph = filters(explicit, 30, 90, False, first=False, last=False)
        self.assertIn("fade=t=in:st=0.000000000:d=0.200000000", graph[1])
        self.assertIn("fade=t=out:st=2.600000000:d=0.400000000", graph[1])
        impact = dict(middle, pacingTag="impact_hold")
        self.assertNotIn("fade=", filters(impact, 30, 90, False, first=False, last=False)[1])
        self.assertIn("fade=t=out", filters(impact, 30, 90, False, first=False, last=True)[1])

    def test_manifest_validation(self):
        with tempfile.TemporaryDirectory() as root:
            folder = Path(root).resolve()
            manifest = fixtures(folder, self.plan)
            for field, value in (("frames", "../%06d.png"), ("audio", "../audio.wav"),
                                 ("camId", "missing"), ("frameCount", 0)):
                bad = copy.deepcopy(manifest)
                bad["segments"][0][field] = value
                with self.assertRaises(ValueError):
                    sources(self.plan, bad, folder)
            with self.assertRaises(ValueError):
                sources(self.plan, dict(manifest, complete=False), folder)
            with self.assertRaisesRegex(ValueError, "未覆盖"):
                sources(self.plan, manifest, folder, folder / "run_1/shot_001/audio.wav")
            del manifest["segments"][0]["audio"]
            with patch("sys.stderr") as stderr:
                self.assertIsNone(sources(self.plan, manifest, folder)[0][1])
                stderr.write.assert_called()
            (folder / "run_1/shot_001/000011.png").unlink()
            with self.assertRaisesRegex(ValueError, "缺帧"):
                sources(self.plan, manifest, folder)

    def promo(self):
        plan = dict(self.plan, profile="promo38", targetDurationSec=37.8)
        plan["timeline"] = [
            dict(self.plan["timeline"][0], startTick=0, endTick=378),
            dict(self.plan["timeline"][1], startTick=378, endTick=756, fadeOutSec=.8)]
        return plan

    def test_promo_requires_explicit_profile_and_frame_count(self):
        plan = self.promo()
        self.assertEqual(validate(plan), 37.8)
        ordinary = plan.copy()
        del ordinary["profile"], ordinary["targetDurationSec"]
        with self.assertRaisesRegex(ValueError, "18–32"):
            validate(ordinary)
        with self.assertRaisesRegex(ValueError, "30 fps"):
            validate(dict(plan, output=dict(plan["output"], fps=60)))
        with self.assertRaisesRegex(ValueError, "字幕|subtitles"):
            validate(dict(plan, output=dict(plan["output"], subtitles=True)))
        plan["timeline"][-1]["endTick"] -= 1
        with self.assertRaisesRegex(ValueError, "1134"):
            validate(plan)

    def test_promo_multimanifest_and_mix(self):
        plan = self.promo()
        ffmpeg = executable()
        with tempfile.TemporaryDirectory(prefix="director 音视频 ") as root:
            folder = Path(root).resolve()
            data = fixtures(folder, plan)
            paths = [folder / f"manifest_{i:02d}.json" for i in (1, 2)]
            for path, row in zip(paths, reversed(data["segments"])):
                path.write_text(json.dumps(dict(data, segments=[row])), encoding="utf-8")
            self.assertEqual(merge_manifests(plan, paths)[0]["segments"], data["segments"])
            with self.assertRaisesRegex(ValueError, "重复"):
                merge_manifests(plan, paths*2)
            with self.assertRaisesRegex(ValueError, "缺少"):
                merge_manifests(plan, paths[:1])
            with self.assertRaisesRegex(ValueError, "takeId"):
                merge_manifests(dict(plan, takeId="other"), paths)
            with self.assertRaisesRegex(ValueError, "不足"):
                mix_graph(ffmpeg, folder / data["segments"][0]["audio"])
            bgm = folder / "source.mp4"
            # Broadband test noise in an MP4. The source video must not enter the output.
            subprocess.run([ffmpeg, "-loglevel", "error", "-f", "lavfi", "-i",
                            "color=black:s=32x18:r=1:d=38", "-f", "lavfi", "-i",
                            "anoisesrc=d=37.824:r=48000:a=0.02:s=19",
                            "-c:v", "libx264", "-c:a", "aac", str(bgm)], check=True)
            out = folder / "promo38.mp4"
            self.assertEqual(assemble_promo(plan, paths, bgm, out, ffmpeg=ffmpeg), 37.8)
            result = subprocess.run([ffmpeg, "-hide_banner", "-i", str(out), "-filter:a", "ebur128=peak=true",
                                     "-f", "null", "-"], check=True, capture_output=True,
                                    encoding="utf-8", errors="replace")
            self.assertRegex(result.stderr, r"Video: h264.*1920x1080")
            self.assertRegex(result.stderr, r"Audio: aac.*48000 Hz, stereo")
            self.assertNotIn("Subtitle:", result.stderr)
            self.assertEqual(int(re.findall(r"frame=\s*(\d+)", result.stderr)[-1]), 1134)
            self.assertIn("30k tbn", result.stderr)
            end = subprocess.check_output([ffmpeg, "-loglevel", "error", "-i", str(out),
                                           "-vf", "select='eq(n,1133)',format=yuv420p,extractplanes=y",
                                           "-an", "-fps_mode", "passthrough", "-f", "rawvideo", "-"])
            self.assertEqual(len(end), 1920*1080)
            self.assertAlmostEqual(sum(end)/len(end), 16, delta=.2)
            self.assertLess(max(end), 22)
            self.assertRegex(result.stderr, r"Duration: 00:00:37\.8\d")
            level = float(re.findall(r"I:\s+(-?[\d.]+) LUFS", result.stderr)[-1])
            self.assertAlmostEqual(level, -14, delta=1)
            pcm = subprocess.check_output([ffmpeg, "-loglevel", "error", "-i", str(out),
                                           "-vn", "-f", "s16le", "-ac", "1", "-"])
            def peak(start):
                offset = round(start * 48000) * 2
                return max(abs(x) for x, in struct.iter_unpack("<h", pcm[offset:offset+4800]))
            self.assertGreater(peak(0), 1000)
            self.assertLess(peak(37.75), peak(36.9) / 4)

    def test_actual_ffmpeg(self):
        ffmpeg = executable()
        with tempfile.TemporaryDirectory(prefix="director 集成 ") as root:
            folder = Path(root).resolve()
            manifest = fixtures(folder, self.plan)
            info = folder / "manifest.json"
            info.write_text(json.dumps(manifest), encoding="utf-8")
            out = folder / "final_cut.mp4"
            seconds = assemble(self.plan, info, out, ffmpeg=ffmpeg)
            self.assertAlmostEqual(seconds, validate(self.plan), delta=1/30)
            result = subprocess.run([ffmpeg, "-hide_banner", "-i", str(out), "-f", "null", "-"],
                                    check=True, capture_output=True, encoding="utf-8", errors="replace")
            meta = result.stderr
            self.assertRegex(meta, r"Video: h264.*1920x1080")
            self.assertRegex(meta, r"Audio: aac.*48000 Hz")
            self.assertNotIn("Subtitle:", meta)
            self.assertAlmostEqual(float(re.search(r"Duration: 00:00:([\d.]+)", meta).group(1)),
                                   seconds, delta=.05)
            self.assertEqual(int(re.findall(r"frame=\s*(\d+)", meta)[-1]), round(seconds * 30))
            # A single black frame at a cut is shorter than blackdetect's usual
            # threshold. Decode the middle of every known non-black swatch.
            gray = subprocess.check_output([ffmpeg, "-loglevel", "error", "-i", str(out), "-an",
                                            "-vf", "crop=2:2,format=gray", "-fps_mode", "passthrough",
                                            "-f", "rawvideo", "-"])[::4]
            self.assertEqual(len(gray), round(seconds * 30))
            self.assertEqual([i for i, level in enumerate(gray) if level == 0], [])
            self.assertLess(gray[0], gray[15])
            self.assertLess(gray[-1], gray[-20])
            self.assertGreater(min(gray[15:-20]), 50)
            pcm = subprocess.check_output([ffmpeg, "-loglevel", "error", "-ss", "1", "-i", str(out),
                                           "-t", "0.5", "-f", "s16le", "-ac", "1", "-"])
            self.assertGreater(max(v[0] for v in struct.iter_unpack("<h", pcm)), 500)
            with self.assertRaises(ValueError):
                assemble(self.plan, info, out)


def fixtures(folder, plan):
    """Produce tiny PNG swatches and non-musical noise as disposable test inputs."""
    def chunk(tag, payload):
        return struct.pack(">I", len(payload)) + tag + payload + struct.pack(">I", zlib.crc32(tag+payload))
    segments = []
    fps = plan["output"]["fps"]
    for index, clip in enumerate(plan["timeline"], 1):
        part = folder / "run_1" / f"shot_{index:03d}"
        part.mkdir(parents=True)
        ticks = clip["endTick"] - clip["startTick"]
        count = (ticks * fps + 19) // 20
        pixels = (b"\x00" + bytes([index*30, 100, 70]) * 16) * 10
        png = (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 16, 10, 8, 2, 0, 0, 0))
               + chunk(b"IDAT", zlib.compress(pixels)) + chunk(b"IEND", b""))
        for j in range(count):
            (part / f"{j:06d}.png").write_bytes(png)
        with wave.open(str(part / "audio.wav"), "wb") as wav:
            wav.setparams((1, 1, 8000, 0, "NONE", ""))
            wav.writeframes(bytes(96 + zlib.crc32(struct.pack("<I", j)) % 64 for j in range(ticks*400)))
        segments.append(dict(camId=clip["camId"], startTick=clip["startTick"], endTick=clip["endTick"],
                             frameCount=count, frames=f"run_1/{part.name}/%06d.png", audio=f"run_1/{part.name}/audio.wav"))
    return dict(schemaVersion=2, takeId=plan["takeId"], complete=True, fps=fps, segments=segments)


if __name__ == "__main__":
    unittest.main(verbosity=2)
