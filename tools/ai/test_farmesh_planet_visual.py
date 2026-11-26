"""Independent synthetic planet and pack solar-orbit numerical checks."""
import math
import unittest


def hash2(x, z):
    v = (x % 128 * 1664525 + z % 128 * 1013904223 + 2246822519) & 0xffffffff
    v ^= v >> 16
    v = (v * 2246822519) & 0xffffffff
    v ^= v >> 13
    v = (v * 3266489917) & 0xffffffff
    v ^= v >> 16
    return (v & 16777215) / 16777216


def noise(x, z):
    i, j = math.floor(x), math.floor(z)
    a, b = x-i, z-j
    a, b = a*a*(3-2*a), b*b*(3-2*b)
    u = hash2(i,j)*(1-a) + hash2(i+1,j)*a
    v = hash2(i,j+1)*(1-a) + hash2(i+1,j+1)*a
    return u*(1-b)+v*b


def field(x,z):
    return (.48*noise(x*.625+17.3,z*.625+8.1)
            +.42*noise(x*4.1667+5.2,z*4.1667+19.6)
            +.10*noise(x*15.3846+41.1,z*15.3846+11.7))


def smooth(a,b,x):
    t=max(0,min(1,(x-a)/(b-a)))
    return t*t*(3-2*t)


class PlanetVisual(unittest.TestCase):
    def test_solar_orbit(self):
        # Independent matrix-order evaluation of Oculus celestial transform.
        for angle in range(-360,361,3):
            t=math.radians(angle)
            for tilt in range(-180,181,5):
                r=math.radians(tilt)
                x,y,z=0,math.cos(t),math.sin(t)
                x,y=x*math.cos(r)-y*math.sin(r),x*math.sin(r)+y*math.cos(r)
                x,z=-z,x
                expected=(-math.sin(t),math.cos(t)*math.cos(r),-math.cos(t)*math.sin(r))
                for a,b in zip((x,y,z),expected):
                    self.assertAlmostEqual(a,b,places=12)
                self.assertAlmostEqual(sum(v*v for v in expected),1,places=12)

    def test_field_continuity(self):
        for i in range(-90,91):
            for j in range(-81,82):
                x,z=i*.37,j*.41
                f=field(x,z)
                self.assertTrue(0<=f<=1)
                self.assertLess(abs(f-field(x+1e-7,z-1e-7)),1e-5)
        values=[field(i*.02,j*.02) for i in range(-35,36) for j in range(-35,36)]
        self.assertLess(min(values),.49)
        self.assertGreater(max(values),.53)

    def test_regional_land(self):
        for radius in (.30,.45,.70):
            samples=[field(i*radius/70,j*radius/70)
                for i in range(-70,71) for j in range(-70,71)
                if .128<=math.hypot(i*radius/70,j*radius/70)<=radius]
            self.assertGreater(sum(v>.53 for v in samples)/len(samples),.10)
            self.assertGreater(sum(v<.49 for v in samples)/len(samples),.10)

    def test_horizon_protection(self):
        for a in (-.1,-.045,-.006,-.003,0,.002,.02):
            side=smooth(-.006,0,a)
            below=1-smooth(-.045,.015,a)
            for known in (False,True):
                for d in (-1,0,.99,.995,1):
                    keep=smooth(.9902681,.9986295,d)*side if known else 0
                    for high in (0,.5,1):
                        for night in (0,.5,1):
                            prev=1
                            for l in (0,.4,.6,.88,1):
                                strength=high*(night*(1-below)+below)*(.52+.48*below)*(1-keep)*(1-smooth(.4,.88,l)*side)
                                self.assertTrue(0<=strength<=1+1e-12)
                                self.assertLessEqual(strength,prev+1e-12)
                                if a>=0 and (l>=.88 or known and d==1):
                                    self.assertEqual(strength,0)
                                if a<=-.045:
                                    self.assertAlmostEqual(strength,high)
                                prev=strength


if __name__ == "__main__":
    unittest.main()
