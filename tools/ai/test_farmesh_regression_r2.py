#!/usr/bin/env python3
"""FarMesh R2 source contracts and float32 depth math; not a Forge/GL test."""
import math
import pathlib
import re
import struct
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
CLIENT = ROOT / "src/main/java/com/yourname/radaraddon/dhground/client"
SHADER = ROOT / "src/main/resources/assets/radaraddon/shaders"

def read(path):
    return path.read_text(encoding="utf-8")

def f32(x):
    return struct.unpack("f", struct.pack("f", x))[0]

class RegressionR2(unittest.TestCase):
    def test_depth_inverse(self):
        for near in (0.05, 0.1, 1, 7.5, 16):
            for far in (1024, 10000, 65536, 250000, 4000000):
                n, f = f32(near), f32(far)
                for raw in (0, 0.5, 0.9, 0.99, 0.999, 0.9999, 0.99999, 0.999999, 1):
                    d = f32(raw)
                    expected = n*f/(f*(1-d)+n*d)
                    result = f32(f32(n*f)/f32(f32(f*f32(1-d))+f32(n*d)))
                    self.assertTrue(math.isfinite(result))
                    self.assertLess(abs(result/expected-1), 1e-6)
    def test_pixel_centres(self):
        for main in (1, 2, 3, 5, 1920, 2560):
            for dh in (1, 2, 4, 5, 960, 2560):
                for raw in (-1, 0, main//2, main-1, main):
                    i = min(main-1,max(0,raw))
                    self.assertEqual(min(dh-1,int((i+0.5)/main*dh)),
                                     min(dh-1,(2*i+1)*dh//(2*main)))
    def test_depth_ownership_source(self):
        pack = read(CLIENT / "DhGroundMeshAfterPack.java")
        cover = read(SHADER / "include/far_cover.glsl")
        self.assertNotRegex(pack, r"texture\((?:Scene|Dh|MeshDepth),\s*\w+\)\.r")
        self.assertEqual(pack.count("nearOwnerEdge("), 2)
        self.assertLess(pack.index("if (lv != null) hazeHeight"),
                        pack.index("if (lv != null && DhGroundConfig.meshShaderWeatherTone())"))
        self.assertIn("vec2(clamp(p, ivec2(0), ms - 1)) + 0.5", cover)
    def test_dry_water_parts_source(self):
        mesh = read(CLIENT / "DhGroundMesh.java")
        build = read(CLIENT / "DhGroundMeshBuild.java")
        part = read(CLIENT / "DhGroundMeshPart.java")
        vert = read(SHADER / "core/far_mesh.vsh")
        frag = read(SHADER / "core/far_mesh.fsh")
        self.assertIn("drawTiers(shader, COMP_VIEW, COMP_PROJ, compCam, false, water);", mesh)
        self.assertIn("boolean waterOnly = WATER_PART_CULL && waterPass;", mesh)
        self.assertEqual(mesh.count("if (waterOnly && !part.hasWater)"), 2)
        self.assertLess(build.index("waterWritten[0] = true"), build.index("water(bb, xa, ys, za"))
        regular, local = build.split("private static int localWater(", 1)
        self.assertEqual(len(re.findall(r"\bwater\(bb,", regular)), 6)
        self.assertEqual(len(re.findall(r"\bwater\(bb,", local)), 1)
        self.assertLess(local.index("if (n == 0) continue;"), local.index("waterWritten[0] = true"))
        self.assertLess(local.index("waterWritten[0] = true"), local.index("water(bb,"))
        self.assertIn("this(buffer, vertices, group, hash, true)", part)
        self.assertIn("gk, hash, byKey, waterWritten[0], part == parts - 1, bounds", mesh)
        self.assertIn("(Long) r[10], (Boolean) r[12],", mesh)
        self.assertIn("vertexColor = Color;", vert)
        self.assertIn("bool water = vertexColor.a < 0.5;", frag)
        self.assertIn("if (FarPass > 0.5 && (FarPass < 1.5) == water) discard;", frag)

if __name__ == "__main__":
    unittest.main()
