#!/usr/bin/env python3
"""FarMesh High Air V2 numeric/source contract checks; not a GL/game test."""
import math
import pathlib
import re
import json
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
CLIENT = ROOT / "src/main/java/com/yourname/radaraddon/dhground/client"
SHADERS = ROOT / "src/main/resources/assets/radaraddon/shaders/core"

def text(path):
    return path.read_text(encoding="utf-8")

def tangent(h, r, start):
    t = math.hypot(start, math.sqrt(2*h*r))
    beyond = 2*h*r/(t+start)
    return t, math.atan2(h+beyond*beyond/(2*r), t)

def column(h, dip, elev):
    H = 8000.0
    cd = math.cos(min(1.4, max(0, dip)))
    r = min(6371000, max(100000, h*cd/max(1-cd, 1e-6)))
    y = math.sin(max(elev, -dip))
    k = math.sqrt(H/r)
    local = math.exp(-h/H)/(abs(y)+k)
    low = max(0, h-(r+h)*y*y/(1+math.sqrt(max(0, 1-y*y))))
    return local+2*math.exp(-low/H)*(1-math.exp(-max(-y, 0)/k))/k

class HighAirV2(unittest.TestCase):
    def test_optical_column_and_tangent(self):
        previous = math.inf
        for h in (8000, 20000, 35000, 50000, 80000):
            for start in (0, 10000, 64000):
                with self.subTest(h=h, start=start):
                    t, d = tangent(h, 6371000, start)
                    self.assertAlmostEqual(t*t/(start*start+2*h*6371000), 1)
                    a, b, c = (column(h, d, e) for e in (-d, 0, math.pi/2))
                    self.assertTrue(all(math.isfinite(v) for v in (a,b,c)))
                    self.assertGreaterEqual(a,b)
                    self.assertGreaterEqual(b,c)
            self.assertLess(c, previous)
            previous = c

    def test_twilight_opacity(self):
        def smooth(a,b,x):
            z=max(0,min(1,(x-a)/(b-a)))
            return z*z*(3-2*z)
        for sun_y in (-1,-0.3,-0.2,0,1):
            prev = 1
            twilight=smooth(-0.30,-0.12,sun_y+math.sin(0.15)*0.45)
            for i in range(301):
                angle = -0.1 + i * 0.001
                lower=1-smooth(0.015,0.16,angle)
                a=lower+(1-lower)*twilight
                self.assertGreaterEqual(a, 0)
                self.assertLessEqual(a, 1+1e-12)
                self.assertLessEqual(a, prev+1e-12)
                prev = a

    def test_stratosphere_palette(self):
        def smooth(a, b, x):
            u = max(0, min(1, (x-a)/(b-a)))
            return u*u*(3-2*u)
        def palette(h, dip, elev):
            fog = (0.66, 0.79, 0.96)
            density = math.exp(-max(h-6000, 0)/6500)
            space = smooth(35000, 80000, h)
            scatter = 1-math.exp(-0.14*column(h, dip, elev))
            width = 0.035+(0.007-0.035)*smooth(8000,50000,h)
            join = smooth(-width,0,elev+dip)
            result = []
            for v, base, tint, mul in zip(fog,(0.006,0.012,0.028),(0.13,0.30,0.58),(0.76,0.94,1.08)):
                top = base*(1-0.75*space)+tint*density
                rim = 0.3*v+0.7*min(1,v*mul)
                result.append(v+(top*(1-scatter)+rim*scatter-v)*join)
            return result
        previous = [1,1,1]
        for h in (8000,20000,35000,50000,80000):
            dip = math.acos(6371000/(6371000+h))
            zenith, limb = palette(h,dip,math.pi/2), palette(h,dip,-dip)
            for z, old, rim in zip(zenith,previous,limb):
                self.assertLess(z,old)
                self.assertLess(z,rim)
            previous = zenith
            for j in range(-50,51):
                self.assertTrue(all(0<=v<=1 and math.isfinite(v) for v in palette(h,dip,-dip+j*0.0001)))
            left,right=palette(h,dip,-dip-0.00001),palette(h,dip,-dip+0.00001)
            self.assertLess(max(abs(a-b) for a,b in zip(left,right)),0.005)

    def test_planet_default(self):
        config = text(CLIENT.parent / "DhGroundConfig.java")
        client = text(CLIENT / "DhGroundClient.java")
        self.assertIn("DEFAULT_PLANET_KM = 5000", config)
        self.assertIn('defineInRange("meshPlanetKm", DEFAULT_PLANET_KM, 50, 20000)', config)
        self.assertIn("return of(MESH_PLANET_KM, DEFAULT_PLANET_KM);", config)
        self.assertIn("if (radius == 3000 || (radius == 300 && !legacyMigrated))", config)
        self.assertIn("if (MESH_PLANET_5000_MIGRATED.get()) return true;", config)
        self.assertIn("MESH_PLANET_5000_MIGRATED.set(true);", config)
        self.assertIn('define("meshPlanet5000Migrated", false)', config)
        self.assertIn("planetRadiusChecked = DhGroundConfig.migratePlanetRadius()", client)
        self.assertAlmostEqual(math.sqrt(2*5000*50), 707.1067812)
        self.assertAlmostEqual(100**2/(2*5000), 1.0)
        for h in (8000,20000,35000,50000,80000):
            for start in (0,10000,64000):
                t0,d0=tangent(h,3000000,start)
                t1,d1=tangent(h,5000000,start)
                self.assertGreater(t1,t0)
                self.assertLess(d1,d0)
                self.assertAlmostEqual(t1*t1/(start*start+2*h*5000000),1)

    def test_radius_migration_policy(self):
        def migrate(radius,old,new):
            if new: return radius,old,new
            if radius==3000 or (radius==300 and not old): radius=5000
            return radius,True,True
        for radius in (50,300,1500,3000,5000,6371,20000):
            for old in (False,True):
                for new in (False,True):
                    actual=migrate(radius,old,new)
                    expected=5000 if not new and (radius==3000 or (radius==300 and not old)) else radius
                    self.assertEqual(actual[0],expected)
                    self.assertEqual(migrate(*actual),actual)

    def test_planet_outer_surface(self):
        def smooth(a,b,x):
            t = max(0,min(1,(x-a)/(b-a)))
            return t*t*(3-2*t)
        for h in (8000,12000,20000,35000,50000,80000):
            for r in (300000,1500000,3000000,5000000,6371000):
                for start in (0,10000,64000):
                    _,dip = tangent(h,r,start)
                    prev = 0
                    for i in range(101):
                        e = -dip-(math.pi/2-dip)*i/100
                        w = 0
                        if e < -dip and h > 8000:
                            slope = -math.sin(e)/max(math.cos(e),0.0001)
                            local,offset = h/r,start/r
                            if local <= slope*offset:
                                inc = slope/math.hypot(1,slope)
                            else:
                                c=2*(local-slope*offset)
                                disc=slope*slope-c
                                root=math.sqrt(max(0,disc))
                                hit=c/max(slope+root,1e-8)
                                inc=root/(math.hypot(1,slope)*math.hypot(1,hit))
                            w=smooth(8000,18000,h)*smooth(0,0.028,-e-dip)*smooth(0,0.22,inc)
                        self.assertTrue(math.isfinite(w) and 0<=w<=1)
                        self.assertGreaterEqual(w+1e-9,prev)
                        prev=w

    def test_cloud_wrap(self):
        for scale, period in ((24000,128),(8000,384),(3000,1024),(1500,2048)):
            self.assertEqual(scale*period,3072000)
            for coordinate in (-123456.7,-0.001,0,123456.7,192000):
                self.assertAlmostEqual((coordinate/scale)%period, ((coordinate+3072000)/scale)%period, places=8)

    def test_outer_cloud_hit(self):
        for h in (8000,20000,50000,80000):
            for r in (300000,3000000,5000000,6371000):
                for start in (0,10000,64000):
                    for degree in range(1,91):
                        slope=math.tan(math.radians(degree))
                        if h <= slope*start:
                            hit=h/slope
                        else:
                            c=2*(h-slope*start)/r
                            disc=slope*slope-c
                            if disc<0: continue
                            hit=start+c/(slope+math.sqrt(disc))*r
                        self.assertTrue(math.isfinite(hit) and hit>=0)
                        self.assertLess(abs(h+max(0,hit-start)**2/(2*r)-slope*hit),1e-6*h)

    def test_directional_twilight_and_disc(self):
        def sm(a,b,x):
            z=max(0,min(1,(x-a)/(b-a)))
            return z*z*(3-2*z)
        for h in (8000,21365,35000,50000,80000):
            _,dip=tangent(h,5000000,0)
            for sun_alt in (-0.35,-0.15,0,0.15,0.30):
                lit=sm(-0.25,0.10,sun_alt+dip*0.55)
                dusk=lit*(1-sm(0.03,0.43,sun_alt))
                def warm(elev, alignment):
                    return dusk*math.exp(-max(elev+dip,0)/0.075)*(0.12+0.88*(0.5+0.5*alignment)**5)
                self.assertGreaterEqual(warm(-dip,1),warm(-dip,-1))
                self.assertGreaterEqual(warm(-dip,1),warm(math.pi/2,1))
                self.assertTrue(0<=warm(-dip,1)<=1)
            for i in range(-24,25):
                centre=i*0.005
                for j in range(-25,26):
                    y=j*0.002
                    core=1-sm(0.036,0.038,abs(y))
                    occlusion=sm(-0.001,0.001,centre+y)
                    value=core*occlusion
                    self.assertTrue(0<=value<=1)
                    if centre+y<=-0.001: self.assertEqual(value,0)

    def test_layered_twilight_and_cloud_cap(self):
        def sm(a,b,x):
            t=max(0,min(1,(x-a)/(b-a)))
            return t*t*(3-2*t)
        for h in (8000,20000,35000,50000,80000):
            _,dip=tangent(h,5000000,0)
            for altitude in (-0.5,-0.28,-0.12,-0.05,0,0.1,0.4):
                for above in (0,0.01,0.055,0.1,0.5,1.5):
                    limb=math.exp(-above/0.075)
                    gate=sm(-0.50,-0.35,altitude)
                    def illumination(az):
                        local=altitude+dip*az*limb
                        return tuple(gate*v for v in (sm(-0.25,0.10,local),sm(-0.12,0.04,local),sm(-0.30,-0.04,local+0.06)))
                    sunward,opposite=illumination(1),illumination(-1)
                    for a,b in zip(sunward,opposite):
                        self.assertTrue(0<=b<=a<=1)
                    if altitude==-0.5:
                        self.assertEqual(sunward,(0,0,0))
            for start in (0,10000,64000):
                cap=min(math.sqrt(start*start+2*h*5000000),1000000)
                self.assertLessEqual(cap,1000000)
                for i in range(101):
                    distance=cap*i/100
                    w=(1-(1-sm(.85,1,distance/64000))*(1-sm(.76,.99,distance/64000)))*(1-sm(0.78,0.99,distance/cap))*sm(8000,18000,h)
                    self.assertTrue(0<=w<=1)
                    if i>=99: self.assertAlmostEqual(w,0)

    def test_solar_basis_and_pack_mask(self):
        def dot(a,b): return sum(x*y for x,y in zip(a,b))
        def cross(a,b):
            return (a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0])
        def sm(a,b,x):
            t=max(0,min(1,(x-a)/(b-a)))
            return t*t*(3-2*t)
        for i in range(181):
            theta=math.pi*i/180
            for j in range(72):
                phi=math.tau*j/72
                sun=(math.sin(theta)*math.cos(phi),math.sin(theta)*math.sin(phi),math.cos(theta))
                axis=(0,1,0) if abs(sun[2])>0.9999 else (0,0,1)
                raw=cross(axis,sun)
                norm=math.sqrt(dot(raw,raw))
                self.assertGreater(norm,0)
                side=tuple(v/norm for v in raw)
                up=cross(sun,side)
                self.assertAlmostEqual(dot(up,up),1)
                self.assertAlmostEqual(dot(side,sun),0)
                self.assertAlmostEqual(dot(side,up),0)
        for centre in (-0.12,-0.05,0,0.05,0.2):
            for above in (-0.10,-0.003,0,0.006,0.1):
                for dry in (0,0.5,1):
                    prev=0
                    for i in range(401):
                        d=0.80+0.20*i/400
                        keep=sm(0.8660254,0.9902681,d)
                        self.assertTrue(0<=keep<=1)
                        self.assertGreaterEqual(keep+1e-12,prev)
                        if d>=0.9902681: self.assertEqual(keep,1)
                        if d<=0.8660254: self.assertEqual(keep,0)
                        prev=keep

    def test_fog_solar_probe_confidence(self):
        def sm(a,b,x):
            t=max(0,min(1,(x-a)/(b-a)))
            return t*t*(3-2*t)
        fallback=0.25
        for count in range(9):
            for filter in (0,0.25,0.5,1):
                for dot in (-1,0,0.8660254,0.90,0.95,0.9902681,1):
                    w=1-filter*sm(0.8660254,0.9902681,dot)
                    # Two brightest discarded when at least five probes.
                    k=(count-2 if count>=5 else count)*w
                    estimate=0.9 if k>0.0001 else fallback
                    confidence=1-filter*(1-sm(0,1.5,k))
                    result=fallback+(estimate-fallback)*confidence
                    self.assertTrue(fallback<=result<=0.9+1e-12)
                    if count==0 or (filter==1 and dot>=0.9902681):
                        self.assertAlmostEqual(result,fallback)
                    if count>0 and filter==0: self.assertAlmostEqual(result,0.9)

    def test_pack_solar_grade_strength(self):
        def sm(a,b,x):
            t=max(0,min(1,(x-a)/(b-a)))
            return t*t*(3-2*t)
        for known in (False,True):
            for d in (-1,0,0.99,0.995,1):
                for above in (-0.1,-0.045,-0.018,0,0.008,0.2):
                    side=sm(-0.006,0.0,above)
                    below=1-sm(-0.045,0.015,above)
                    keep=0 # no angle-dependent colour hole
                    for high in (0,0.5,1):
                        for night in (0,0.5,1):
                            prev=1
                            for l in (0,0.4,0.6,0.88,1):
                                highlights=sm(0.4,0.88,l)*side
                                strength=high*(night*(1-below)+below)*(0.42+0.58*below)*(1-highlights)
                                self.assertTrue(0<=strength<=1+1e-12)
                                self.assertLessEqual(strength,prev+1e-12)
                                if above<=-0.045: self.assertAlmostEqual(strength,high)
                                if above>=0.008 and l>=0.88: self.assertEqual(strength,0)
                                prev=strength

    def test_pack_warm_highlights_and_clouds(self):
        def sm(a,b,x):
            t=max(0,min(1,(x-a)/(b-a)))
            return t*t*(3-2*t)
        for r in (0,0.25,0.5,0.75,1):
            for g in (0,0.25,0.5,0.75,1):
                for b in (0,0.25,0.5,0.75,1):
                    lum=0.2126*r+0.7152*g+0.0722*b
                    old=sm(0.62,0.96,lum)
                    new=sm(0.62,0.96,max(lum,0.8*max(r,g,b)))
                    self.assertTrue(0<=old<=new<=1)
        for high in (0,0.25,0.5,0.75,1):
            for keep in (0,0.25,0.5,0.75,1):
                for cloud in (0,0.25,0.5,0.75,1):
                    result=cloud*(1-high*keep)
                    self.assertTrue(0<=result<=cloud)
                    if high==0 or keep==0: self.assertEqual(result,cloud)
                    if high==1 and keep==1: self.assertEqual(result,0)

    def test_pack_coverage_clear_contract(self):
        for clear in (False,True):
            for clouds in (0,1,2):
                for terrain in (0,0.1,0.5,1):
                    for sky in (0,0.1,0.5,1):
                        for edge in (0,0.1,0.5,1):
                            eligible=clear and clouds==2 and terrain>0 and sky>0
                            coverage=1-min(terrain,sky)*edge if eligible else 1
                            self.assertTrue(0<=coverage<=1)
                            if coverage<1: self.assertTrue(eligible)

    def test_pack_sky_depth_ownership(self):
        import itertools
        samples=(0.0,0.5,0.99998,0.99999,0.999998,1.0,float("nan"))
        for scene,dh,dh_opaque,scene_opaque in itertools.product(samples,repeat=4):
            for has_dh,has_dh_opaque,has_scene_opaque in itertools.product((False,True),repeat=3):
                clear=(scene>=0.999999 and (not has_dh or dh>=0.99999)
                       and (not has_dh_opaque or dh_opaque>=0.99999)
                       and (not has_scene_opaque or scene_opaque>=0.99999))
                if clear:
                    self.assertEqual(scene,1.0)
                    for enabled,value in ((has_dh,dh),(has_dh_opaque,dh_opaque),(has_scene_opaque,scene_opaque)):
                        if enabled: self.assertTrue(value>=0.99999)
                if has_dh_opaque and not dh_opaque>=0.99999: self.assertFalse(clear)
                if has_scene_opaque and not scene_opaque>=0.99999: self.assertFalse(clear)

    def test_twilight_pole_fade(self):
        for i in range(401):
            hz=i*0.0001
            t=max(0,min(1,hz/0.035))
            fade=t*t*(3-2*t)
            for a in (-1,-0.5,0,0.5,1):
                az=max(-1,min(1,a*hz/max(hz,0.0001)))*fade
                self.assertTrue(math.isfinite(az) and abs(az)<=1)
                if i==0: self.assertEqual(az,0)
                if hz>=0.035: self.assertAlmostEqual(az,a)

    def test_solar_optical_halo(self):
        def sm(a,b,x):
            t=max(0,min(1,(x-a)/(b-a)))
            return t*t*(3-2*t)
        for h in (8000,20000,35000,50000,80000):
            for r in (300000,3000000,5000000,6371000):
                _,dip=tangent(h,r,0)
                for i in range(181):
                    elev=-dip+(math.pi/2+dip)*i/180
                    air=1-math.exp(-0.12*column(h,dip,elev))
                    warm=air*(1-sm(0.02,0.42,elev+dip))
                    inner,outer=0.30+0.18*air,0.022+0.073*air
                    self.assertTrue(0<=warm<=air<=1)
                    self.assertTrue(0.30<=inner<=0.48 and 0.022<=outer<=0.095)
                    if elev+dip>=0.42: self.assertEqual(warm,0)

    def test_water_half_vector(self):
        for i in range(3601):
            a = math.pi*i/3600
            light=(math.sin(a),math.cos(a),0)
            half=(light[0],light[1]-1,0)
            len2=sum(v*v for v in half)
            spec=max(0,min(1,-half[1]/math.sqrt(max(len2,1e-8))))
            self.assertTrue(math.isfinite(spec) and 0<=spec<=1)
            if i==0: self.assertEqual(spec,0)
        for x in (0,1e-12,1e-8,1e-5,1e-4,1e-3,1):
            spec=x/math.sqrt(max(x*x,1e-8))
            self.assertTrue(0<=spec<=1)

    def test_dither(self):
        values=[]
        for x in range(4):
            for y in range(4):
                lo=x%2*2+(x+y)%2
                hi=x//2*2+(x//2+y//2)%2
                values.append(((4*lo+hi+0.5)/16-0.5)/255)
        self.assertEqual(len(set(values)),16)
        self.assertAlmostEqual(sum(values),0)
        self.assertLess(max(abs(v) for v in values),0.5/255)

    def test_source_contracts(self):
        mesh, sky, cloud = (text(SHADERS / name) for name in ("far_mesh.fsh", "far_high_sky.fsh", "far_cloud.fsh"))
        pack = text(CLIENT / "DhGroundMeshAfterPack.java")
        java = text(CLIENT / "DhGroundMesh.java")
        gl = text(CLIENT / "DhGroundGlState.java")
        l1 = text(CLIENT / "DhGroundL1Feed.java")
        def body(source, name):
            return re.search(r"(?:float|vec3) "+name+r"\([^\n]*\) \{[\s\S]*?\n\}", source).group()
        # The terrain shader can soften the shadow transfer function. Check
        # both opt-in curves and parity of the legacy branch with the sky.
        cover = body(mesh, "cloudCover")
        for curve in ("FarPolish.x > 0.5 ? smoothstep(0.24, 0.80, n)",
                      "FarSurface.x > 0.5 ? smoothstep(0.36, 0.68, n)",
                      "FarSurface.x > 0.5 ? smoothstep(0.42,0.72,density) * smoothstep(0.26,0.59,macro)"):
            self.assertIn(curve, cover)
            cover = re.sub(re.escape(curve) + r"\s*:\s*", "", cover)
        self.assertEqual(cover, body(cloud, "cloudCover"))
        self.assertEqual(body(mesh, "airColumn"), body(sky, "airColumn"))
        self.assertEqual(body(mesh, "atmosphereColour"), body(sky, "atmosphereColour"))
        self.assertEqual(body(mesh, "outerSurfaceWeight"), body(sky, "outerSurfaceWeight"))
        self.assertEqual(body(mesh, "outerSurfaceColour"), body(sky, "outerSurfaceColour"))
        self.assertEqual(body(mesh, "outerCloudHit"), body(sky, "outerCloudHit"))
        overlap = body(mesh, "outerCloudColour")
        self.assertIn("if (cap <= 0.76*params.w) return base;", overlap)
        self.assertEqual(re.sub(r"    // Allow the overlap[^\n]*\n", "", overlap)
                         .replace("cap <= 0.76*params.w", "cap <= params.w"), body(sky, "outerCloudColour"))
        self.assertIn("min(tangent, 1000000.0)", sky)
        self.assertIn("float localSun = sunAlt+dip*azimuth*limb;", sky)
        self.assertIn("nightGate", sky)
        self.assertIn("smoothstep(0.0,0.035,hz)", sky)
        self.assertIn("float determinant = INV.determinant();", pack)
        self.assertIn("FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16)", pack)
        self.assertIn("for (int i = 0; i < 16; i++) if (!Float.isFinite(MATRIX.get(i))) return;", pack)
        self.assertNotIn("for (float value : MATRIX)", pack)
        self.assertIn("roseLight", sky)
        self.assertIn("if (day >= 1.0)", sky)
        self.assertIn("airColumn(h,dip,sunAlt)", sky)
        self.assertIn("smoothstep(0.75,0.85,d)*unoccluded*dry", sky)
        self.assertEqual(cover, body(sky, "cloudCover"))
        self.assertIn("DhGroundHighAir.meshFarPlane", java)
        self.assertIn("DhGroundMeshAfterPack.meshProjection(near,far,(float)reach)", java)
        self.assertIn("uniform float MeshReach;", pack)
        self.assertIn("GL30.glBindBuffer(GL30.GL_PIXEL_UNPACK_BUFFER, unpack)", pack)
        self.assertIn("edgeW = edgeH = 0;", pack)
        self.assertNotIn("edgeBroken", pack)
        self.assertIn("if (fogThisFrame) queryBegin();", pack)
        self.assertIn("DhGroundMeshAfterPack.release(); // never reuse another world", java)
        self.assertEqual(body(mesh, "cloudPeriodic"), body(cloud, "cloudPeriodic"))
        self.assertIn("uniform vec2 PlanetCurve;", pack)
        self.assertIn("MeshPlanes.y <= 0.0 || !clearPackSky(p)", pack)
        self.assertIn("HighAir.y <= 2500.0 || MeshPlanes.y", pack)
        self.assertIn("smoothstep(2500.0, 4900.0, HighAir.y) * edge", pack)
        self.assertIn("DhGroundMesh.radialReach(meshReach)", pack)
        self.assertIn("float horizonAA = clamp(fwidth(rayAbove)", sky)
        self.assertIn("airDither(gl_FragCoord.xy)", sky)
        self.assertIn("abs(sun.z) > 0.9999", sky)
        self.assertIn("/max(d,0.25)", sky)
        self.assertIn("skyDepthAt(SceneOpaque,p)", pack)
        self.assertIn("any(lessThanEqual(ss,ivec2(0)))", pack)
        self.assertIn("if (Clouds != 2 || HighAir.z <= 0.0 || !clearPackSky(uv)) discard;", pack)
        self.assertEqual(pack.count("highSkyGradeClear(uv,"),2)
        self.assertNotIn("highSkyGrade(", pack)
        self.assertLess(pack.index("if (!(strength > 0.0)) return pic;"),pack.index("vec3 target = packAirTarget(p,elev);"))
        self.assertIn("skyDepthAt(Dh,p)", pack)
        self.assertIn("HasDhOpaque == 1 && !(skyDepthAt(DhOpaque,p) >= 0.99999)", pack)
        self.assertIn("smoothstep(0.8660254,0.9902681,clamp(d,-1.0,1.0))", pack)
        self.assertNotIn("PackSunKnown==1 ? smoothstep(0.9902681,0.9986295,d)*skySide", pack)
        self.assertIn("c=packCloudLayer(c,uv,elev,coverageFade);", pack)
        self.assertIn("if (PackSkyGrade == 0) return pic;", pack)
        self.assertIn("fogSolarWeights(n, DhGroundPackSun.direction(l), solarFilter);", pack)
        self.assertIn("GL20.glUniform1fv(uFogWeights, FOG_WEIGHTS);", pack)
        self.assertIn('glGetUniformLocation(p, "Weights[0]")', pack)
        self.assertIn("smoothstep(0.0,1.5,k)", pack)
        self.assertIn("max(lum(pic),0.92*peak)", pack)
        self.assertIn("smoothstep(-0.006,0.0,above)", pack)
        self.assertIn("cloud *= 1.0-HighAir.x*packSolarKeep", pack)
        self.assertIn("if (HighAir.x < 1.0) air = waterAir(p, air);", pack)
        self.assertIn("air = mix(air, clamp(base,0.0,1.0), LowWaterHaze);", pack)
        self.assertIn("GL20.glUniform1i(uPackSkyGrade, PACK_SKY_GRADE ? 1 : 0);", pack)
        self.assertNotIn("max(core,0.30*halo)", pack)
        self.assertIn("if (!afterPack && art && DhGroundConfig.meshArtSky()", java)
        self.assertIn("vec3 highAirSun()", pack)
        self.assertIn("vec3 meshAirSun()", mesh)
        self.assertNotIn("normalize(FarAirSun)", mesh)
        self.assertIn("float tw = twilightMix;", mesh)
        self.assertIn("inversesqrt(max(halfLen2,1e-8))", mesh)
        self.assertNotIn("normalize(SunDir + v)", mesh)
        self.assertEqual(mesh.count("waterHalfSpec(n,SunDir,v)"),2)
        def normalized_pack_body(name):
            return body(re.sub(r"(?m)^\t{3}", "", pack), name)
        for name in ("airColumn", "atmosphereColour", "atmosphereOpacity", "outerSurfaceWeight", "outerSurfaceColour", "outerCloudHit", "planetHash", "planetNoise", "planetIllumination", "planetSurface"):
            self.assertEqual(body(sky,name),normalized_pack_body(name))
        self.assertIn("packAirTarget(p,elev)", pack)
        self.assertIn("g = g * Tb + hazeTarget", mesh)
        self.assertNotIn("sunMask", sky)
        self.assertIn("water ? 0.75 : 1.0", mesh)
        self.assertIn("float coverageFade = highCoverage", pack)
        self.assertIn("if (afterPack) DhGroundMeshAfterPack.abort();", java)
        self.assertIn("GL20.glBlendEquationSeparate(blendEquationRgb, blendEquationAlpha);", gl)
        self.assertIn("ticket != epoch", l1)
        self.assertLess(java.index("DhGroundL1Feed.forget();"), java.index("DhGroundMeshTruth.forget();"))
        self.assertIn("synchronized (PUBLISH_GATE)", l1)
        self.assertIn("if (readNs >= 25_000_000L || did", l1)
        self.assertIn("else DhGroundL1Feed.suspend();", java)
        self.assertIn("if (!started) finishPass();", pack)
        self.assertIn("!colourSizeOk || !depthSizeOk", pack)
        self.assertIn("boolean complete = boundSize(1, 1)", pack)
        self.assertEqual(body(mesh, "atmosphereOpacity"), body(sky, "atmosphereOpacity"))
        self.assertIn("atmosphereOpacity(elev,AirParams.y,sun.y)", sky)
        self.assertIn("atmosphereOpacity(elev,FarSkyParams.x,sun.y)", mesh)
        self.assertIn("uniform vec3 FarAirSun;", mesh)
        self.assertIn("uniform vec3 PackSun;", pack)
        self.assertIn("0.47*primary+0.21*secondary", sky)
        self.assertNotIn("HighAir.w <= 0.0", pack)
        self.assertIn("GL13.glActiveTexture(GL13.GL_TEXTURE0 + u);\n\t\t\tcom.mojang.blaze3d.platform.GlStateManager._activeTexture", gl)
        self.assertIn("uniform vec3 FarSkyParams;", mesh)
        uniforms = json.loads(text(SHADERS / "far_mesh.json"))["uniforms"]
        self.assertEqual([u["count"] for u in uniforms if u["name"] == "FarSkyParams"], [3])

if __name__ == "__main__":
    unittest.main()
