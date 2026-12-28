"""Offline contract and numerical bounds for opaque after-pack terrain."""
import math
from pathlib import Path
import re
import unittest


SOURCE = (Path(__file__).resolve().parents[2] /
          "src/main/java/com/yourname/radaraddon/dhground/client/DhGroundMeshAfterPack.java")


class LandHaze(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        text = SOURCE.read_text(encoding="utf-8")
        cls.shader = re.sub(r"\s+", "", re.sub(r"//[^\n]*", "", text))
        shown = cls.shader.split("vec3meshShown(vec2p,floatelev){", 1)[1]
        cls.land, cls.water = shown.split("vec3pic=texture(Pic,p).rgb;", 1)

    def test_sky_cannot_replace_land(self):
        self.assertIn("if(Clouds!=2)returnc;", self.land)
        self.assertIn("if(!meshWater(p)){", self.land)
        self.assertIn("texture(FogSky,vec2(0.5))", self.land)
        self.assertNotIn("texture(Pic,", self.land)
        self.assertIn("1.0-atmosphereT(meshDistance(p,elev),elev)", self.land)
        self.assertIn("returnmix(c,air,haze*strength);}", self.land)
        self.assertIn("air=waterAir(p,air);", self.water)

    def test_missing_depth_cannot_project_land_onto_sea(self):
        distance = self.shader.split("floatmeshDistance(vec2p,floatelev){", 1)[1]
        before_sea = distance.split("PackFog.z/", 1)[0]
        self.assertIn("floatz=terrainDepth(p,1);", before_sea)
        self.assertIn("if(!(z>0.0)&&!meshWater(p))returnMeshPlanes.y", before_sea)

    def test_relief_and_jump_bounds(self):
        # Use the weights from the shipped GLSL. Model the low-air optical
        # depth at the default haze cap, including the clear-day knee.
        wet, dry = map(float, re.search(
            r"strength=mix\(mix\(([.0-9]+),([.0-9]+),HighAir.w\),1.0,HighAir.x\)",
            self.land).groups())
        self.assertTrue(0 < dry < wet < 1)
        self.assertGreaterEqual(1 - 0.8 * dry, 0.50)
        self.assertGreaterEqual(1 - 0.8 * wet, 0.30)

        def haze(x, y):
            fx = math.hypot(x, y) / 1024
            fx = min(fx, (fx - 0.8) * 0.25 + 0.8)
            return min(1 - math.exp(-2 * fx ** 1.6), 0.8) * dry

        for x in (128, 256, 512, 819, 1024, 2048, 8192):
            for y in (-64, -1, 0, 1, 64, 192):
                self.assertLess(abs(haze(x, y) - haze(x, y - 1.25)), 0.001)


if __name__ == "__main__":
    unittest.main()
