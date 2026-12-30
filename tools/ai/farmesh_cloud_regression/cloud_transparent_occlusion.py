"""Replay opaque/cutout, cloud and translucent draws on surfaceless OpenGL.

Fixture materials emulate depth and blend state. This tests GLSL and framebuffer
ordering, not a running Minecraft client or a particular mod's material model.
Invoke with --root pointing to the mod repository containing the GL harness.
"""
import argparse
import ctypes as C
import json
import re
from pathlib import Path
import sys

import numpy as np

WIDTH, HEIGHT = 20, 8
SKY = (0.08, 0.21, 0.6, 1.)
SOLID = (0.13, 0.14, 0.16, 1.)
WALL = (0.37, 0.25, 0.15, 1.)
CLEAR = (0.68, 0.79, 0.9, 0.14)
BLUE = (0.1, 0.32, 0.88, 0.42)
CANOPY = (0.06, 0.10, 0.13, 0.64)
EFFECT = (1., 0.3, 0.05, 0.81)
NEAR, FAR = 0.05, 4096.

MATERIAL = """#version 330 core
in vec2 uv;
out vec4 result;
uniform vec4 Tint;
uniform sampler2D MaterialTexture;
uniform int Textured;
uniform ivec2 Extent;
uniform float AlphaCutoff;
uniform float Depth;
uniform int Cutout;
void main() {
    // Frame, a discarded central opening, and an opaque crossbar on its edge.
    int x = int(gl_FragCoord.x);
    if (Cutout != 0 && x >= 3 && x < 16 && x != 11) discard;
    gl_FragDepth = Depth;
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    if (Textured != 0) {
        ivec2 texel = (2 * pixel + 1) * textureSize(MaterialTexture, 0) / (2 * Extent);
        result = texelFetch(MaterialTexture, texel, 0);
    } else {
        result = Tint;
    }
    if (result.a < AlphaCutoff) discard;
}
"""

BLIT = """#version 330 core
in vec2 uv;
out vec4 result;
uniform sampler2D Layer;
void main() { result = texture(Layer, uv); }
"""


def over(foreground, background):
    rgb = np.asarray(foreground[:3])
    return rgb * foreground[3] + background * (1 - foreground[3])


def check_hooks(root):
    base = root / "src/main/java/com/yourname/radaraddon/dhground/client"

    def java(path):
        return re.sub(r"/\*.*?\*/|//[^\n]*", "", path.read_text(), flags=re.S)

    def ordered(source, *tokens):
        pos = 0
        for token in tokens:
            at = source.find(token, pos)
            if at < 0:
                raise AssertionError(f"Missing or misplaced production render hook {token}")
            pos = at + len(token)

    renderer = java(base / "cloud/CumulusRenderer.java")
    render = renderer.split("void render(RenderLevelStageEvent", 1)[1].split("private static", 1)[0]
    assert re.search(r"@SubscribeEvent\s*\(\s*priority\s*=\s*EventPriority\.LOWEST\s*\)"
                     r"\s*public static void render\(", renderer)
    assert render.count("drawClouds(event)") == 1
    ordered(render, "AFTER_BLOCK_ENTITIES", "captureDepth(main.frameBufferId)", "drawClouds(event)",
            "DhGroundComposite.captureCloudBackdrop(main, sceneDepth)", "AFTER_WEATHER",
            "CloudPrefixVolume.needsDispatch()", "captureDepth(main.frameBufferId, DhGroundComposite.EFFECT_DEPTH)",
            "AFTER_LEVEL", "drawEffects(event)")
    ordered(renderer, "void drawClouds(", "groundDepthInputs(composite)", "compositeCloud(", ", write, 0)",
            "write = 1 - write", "void repairFarWater(", "depthInputs(composite, farDepthTexture",
            "compositeCloud(", ", waterGrid ? write : 1 - write, coverageTexture)")
    mesh = java(base / "DhGroundMesh.java")
    ordered(mesh, "AFTER_CUTOUT_BLOCKS", "compositePass(e, false)", "AFTER_TRANSLUCENT_BLOCKS",
            "compositePass(e, true)")
    water_pass = mesh.split("void compositePass(", 1)[1]
    ordered(water_pass, "DhGroundComposite.prime(", "FarWaterCloudCoverage.begin()", "drawTiers(",
            "FarWaterCloudCoverage.restrictToWater()", "FarWaterCloudCoverage.finishMask()",
            "repairFarWater(e, coverage, DhGroundComposite.terrainDepth())",
            "FarFxDepth.opaqueGround(compNear, compFar)",
            "FarFxDepth.publishCloudGround(DhGroundComposite.terrainDepth()")
    view = java(base.parent.parent / "client/FarEffectView.java")
    ordered(view, "boolean weaponStage(", "AFTER_BLOCK_ENTITIES", "AFTER_LEVEL", "FarFxDepth.request()",
            "opaque.capture(", "FarFxDepth.saveWeaponGround()", "boolean beginWeapon(", "opaque.begin(",
            "FarFxDepth.weaponPass(true)", "void endWeapon()", "FarFxDepth.weaponPass(false)", "opaque.end()")
    prime = java(base / "DhGroundComposite.java")
    ordered(prime, "void captureCloudBackdrop(", "FarWaterCloudCoverage.captureBackdrop(",
            "FarWaterCloudCoverage.bindForeground()", "glUniform1i(uGuard, guard ? 1 : 0)",
            "glUniform1i(uBackdrop, guard ? 2 : 0)", "glUniform1i(uCurrentColor, guard ? 3 : 0)",
            "glUniform1i(uOpaqueDepth, guard ? 4 : 0)", "glDrawArrays(", "FarWaterCloudCoverage.unbindForeground()")
    mask_ops = java(base / "FarWaterCloudCoverage.java")
    ordered(mask_ops, "boolean bindForeground()", "glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer)",
            "bindInput(0, backdrop)", "bindInput(1, color)", "bindInput(2, opaqueDepth)", "int unit = index + 2")
    ordered(mask_ops, "void begin()", "glClearBufferiv(GL_STENCIL", "glStencilFunc(GL_ALWAYS",
            "glStencilOp(GL_KEEP, GL_KEEP, GL_REPLACE)", "void restrictToWater()",
            "glStencilFunc(GL_EQUAL, 1", "int finishMask()", "glBindFramebuffer(GL_DRAW_FRAMEBUFFER",
            "glClearBufferfv(GL_COLOR", "glDrawArrays(")
    return "cloud after opaque entity and block-entity batches, repair after W, late effect depth and draw"


def run(root, client_assets=None):
    sys.path.insert(0, str(root / "tools/ai/farmesh_cloud_regression"))
    from gl_harness import GL, depth_for, perspective, read_shader

    gl = GL()
    uint = C.c_uint
    for name, args in {"glEnable": [uint], "glDepthMask": [C.c_ubyte],
                       "glBlendFunc": [uint, uint]}.items():
        fun = C.CFUNCTYPE(None, *args)(gl.egl.eglGetProcAddress(name.encode()))
        setattr(gl, name, fun)
    shader_dir = root / "src/main/resources/assets/radaraddon/shaders/cloud"
    vert = read_shader(shader_dir / "cumulus.vert")
    trace = gl.program(vert, read_shader(shader_dir / "cumulus.frag"), "production cloud trace")
    composite = gl.program(vert, read_shader(shader_dir / "composite.frag"), "production composite")
    material = gl.program(vert, MATERIAL, "material fixture")
    blit = gl.program(vert, BLIT, "premultiplied layer blit")

    # A real D24 attachment and RGB(A) float target are shared by all draws.
    framebuffer, depth = uint(), uint()
    gl.glGenFramebuffers(1, C.byref(framebuffer))
    gl.glBindFramebuffer(0x8D40, framebuffer.value)
    color = gl.texture(np.zeros((HEIGHT, WIDTH, 4)))
    gl.glFramebufferTexture2D(0x8D40, 0x8CE0, 0x0DE1, color, 0)
    gl.glGenTextures(1, C.byref(depth))
    gl.glBindTexture(0x0DE1, depth.value)
    gl.glTexImage2D(0x0DE1, 0, 0x88F0, WIDTH, HEIGHT, 0, 0x84F9, 0x84FA, None)
    for pname in (0x2800, 0x2801):
        gl.glTexParameteri(0x0DE1, pname, 0x2600)
    gl.glFramebufferTexture2D(0x8D40, 0x821A, 0x0DE1, depth.value, 0)
    if gl.glCheckFramebufferStatus(0x8D40) != 0x8CD5:
        raise RuntimeError("Scene framebuffer is incomplete")

    # Dense clouds well beyond every nearby fixture, with independently testable sky contrast.
    noise = np.array([0.75, 0.4, 0.52, 0.5], dtype=np.float32).reshape(1, 1, 1, 4)
    noise_tex, shape_tex = gl.texture3d(noise), gl.texture3d(np.ones_like(noise))
    view = np.eye(4)
    view[1:3, 1:3] = [[0., -1.], [1., 0.]]
    projection = perspective(NEAR, FAR, WIDTH / HEIGHT, 42.)
    uniforms = {"InverseProjection": np.linalg.inv(projection), "InverseView": view,
                "Camera": (0., 80., 0.), "Resolution": (float(WIDTH), float(HEIGHT)),
                "SeaLevel": 63., "Sun": (0., 1., 0.), "CloudLight": (.95, .98, 1.),
                "SkyLight": (.6, .65, .7), "SunSamples": 3, "FullResolution": 1,
                "Frame": 1., "RepairWaterOnly": 0, "FarPlanes": (1., 80000.), "DhPlanes": (7.5, 12000.)}

    def scene():
        gl.glBindFramebuffer(0x8D40, framebuffer.value)
        gl.glViewport(0, 0, WIDTH, HEIGHT)

    def surface(tint, distance, writes_depth=True, *, cutout=False, texture=None, alpha_cutoff=0.):
        scene()
        gl.glEnable(0x0B71)
        gl.glDepthMask(writes_depth)
        gl.glEnable(0x0BE2)
        gl.glBlendFunc(0x0302, 0x0303)
        gl.glUseProgram(material)
        gl.uniform(material, "Tint", tint)
        gl.uniform(material, "Textured", int(texture is not None))
        gl.uniform(material, "Extent", (WIDTH, HEIGHT))
        gl.uniform(material, "AlphaCutoff", alpha_cutoff)
        if texture is not None:
            gl.glActiveTexture(0x84C0)
            gl.glBindTexture(0x0DE1, texture)
            gl.uniform(material, "MaterialTexture", 0)
        gl.uniform(material, "Depth", float(depth_for(distance, NEAR, FAR)))
        gl.uniform(material, "Cutout", int(cutout))
        gl.glDrawArrays(4, 0, 3)

    def blend_cloud(layer):
        scene()
        gl.glActiveTexture(0x84C0)
        layer_tex = gl.texture(layer)
        gl.glBindTexture(0x0DE1, layer_tex)
        gl.glEnable(0x0BE2)
        gl.glBlendFunc(1, 0x0303)
        gl.glUseProgram(blit)
        gl.uniform(blit, "Layer", 0)
        gl.glDrawArrays(4, 0, 3)

    def cloud(distant_depth=None):
        scene()
        scene_depth = np.empty((HEIGHT, WIDTH), dtype=np.float32)
        gl.glReadPixels(0, 0, WIDTH, HEIGHT, 0x1902, 0x1406, scene_depth.ctypes.data)
        gl.glDisable(0x0BE2)
        gl.glDisable(0x0B71)
        textures = {"SceneDepth": scene_depth, "FarDepth": scene_depth, "DhDepth": scene_depth,
                    "Noise": noise_tex, "Shape": shape_tex}
        cloud_uniforms = dict(uniforms)
        if distant_depth:
            source, near_plane, far_plane = distant_depth
            depth_map = np.ones((HEIGHT, WIDTH), dtype=np.float32)
            depth_map[:, :WIDTH // 2] = depth_for(20., near_plane, far_plane)
            textures[source + "Depth"] = depth_map
            cloud_uniforms["Has" + source] = 1
        cloud_color, meta = gl.draw(trace, WIDTH, HEIGHT, textures, cloud_uniforms, outputs=2)
        textures.update(Cloud=gl.texture(cloud_color, linear=True), Metadata=meta)
        layer = gl.draw(composite, WIDTH, HEIGHT, textures, cloud_uniforms)
        blend_cloud(layer)
        return textures, cloud_uniforms, layer

    def render(layers=(), *, stage="after_block_entities", foreground=None, entity=None, distant_depth=None,
               before_material=None, after_material=None):
        scene()
        gl.glDepthMask(True)
        gl.glClearColor(*SKY)
        gl.glClear(0x4100)
        if foreground == "wall":
            surface(WALL, 12.)
        elif foreground == "cutout":
            surface(SOLID, 0.7, cutout=True)
        if before_material:
            surface(*before_material[0], **before_material[1])
        if stage == "after_cutout":
            cloud(distant_depth)
        if entity is not None:
            surface(*entity)
        if stage == "after_block_entities":
            cloud(distant_depth)
        for tint, distance, depth_write in layers:
            surface(tint, distance, writes_depth=depth_write)
        if after_material:
            surface(*after_material[0], **after_material[1])
        if stage == "late":
            cloud(distant_depth)
        rgb = np.empty((HEIGHT, WIDTH, 4), dtype=np.float32)
        gl.glReadBuffer(0x8CE0)
        gl.glReadPixels(0, 0, WIDTH, HEIGHT, 0x1908, 0x1406, rgb.ctypes.data)
        if gl.glGetError():
            raise AssertionError("OpenGL error reading final framebuffer")
        return rgb[:, :, :3]

    bare = render()
    checks = {"java_wiring": check_hooks(root)}
    checks["unobstructed_min_cloud_difference_from_clear_sky"] = float(
        np.min(np.linalg.norm(bare - SKY[:3], axis=2)))
    assert checks["unobstructed_min_cloud_difference_from_clear_sky"] > .1, checks
    fixtures = {
        "zero_alpha_depth_writer": [((0., 0., 0., 0.), 2., True)],
        "clear_glass": [(CLEAR, 2., True)],
        "stained_glass": [(BLUE, 1.7, True)],
        "cockpit_canopy": [(CANOPY, 1.2, True)],
        "two_panes": [(CLEAR, 2., True), (BLUE, 1., True)],
        "canopy_and_near_particle": [(CANOPY, 2., True), (EFFECT, 1., False)],
        "near_particle_only": [(EFFECT, 1., False)],
    }
    for name, layers in fixtures.items():
        expected = bare
        for tint, _, _ in layers:
            expected = over(tint, expected)
        fixed, old = render(layers), render(layers, stage="late")
        fixed_error = float(np.max(np.abs(fixed - expected)))
        old_error = float(np.max(np.abs(old - expected)))
        checks[name] = {"max_fixed_rgb_error": fixed_error, "max_late_rgb_error": old_error}
        assert fixed_error < 2e-5 and old_error > .025, (name, checks[name])
    # Opaque entities and opaque block-entity batches finish after cutouts. A
    # near frame still occludes the cloud; a distant solid behind the cloud must
    # retain intervening haze. Over each, a later buffered translucent sheet tints
    # the composited background even if that sheet writes no depth.
    for label, distance in (("near", 5.), ("distant", 1800.)):
        scene()
        gl.glDepthMask(True)
        gl.glClearColor(*SKY)
        gl.glClear(0x4100)
        surface(WALL, distance)
        _, _, entity_layer = cloud()
        entity_rgb = entity_layer[..., :3] + np.asarray(WALL[:3]) * (1. - entity_layer[..., 3:4])
        alpha = float(np.max(entity_layer[..., 3]))
        if label == "near":
            assert alpha < 1.e-5, alpha
        else:
            assert alpha > .5, alpha
        for depth_write in (True, False):
            sheet = [(BLUE, 1.5, depth_write)]
            reference = over(BLUE, entity_rgb)
            errors = {stage: float(np.max(np.abs(render(sheet, entity=(WALL, distance), stage=stage) - reference)))
                      for stage in ("after_block_entities", "after_cutout", "late")}
            assert errors["after_block_entities"] < 2.e-5, errors
            if label == "distant":
                assert errors["after_cutout"] > .1 and errors["late"] > .03, errors
            checks[f"{label}_opaque_entity_under_BER_glass_depth_write_{depth_write}"] = errors

    # A pane in front of a nearby wall should tint the wall. A frame/crossbar
    # rendered before clouds must occlude them, and its discarded holes reveal sky.
    wall_error = float(np.max(np.abs(render([(BLUE, 1.5, True)], foreground="wall")
                                     - over(BLUE, np.asarray(WALL[:3])))))
    checks["wall_behind_tinted_glass_max_error"] = wall_error
    assert wall_error < 2e-5, wall_error
    frame = render([(CLEAR, 2., True)], foreground="cutout")
    xs = np.arange(WIDTH)
    hole = (xs >= 3) & (xs < 16) & (xs != 11)
    aperture_error = float(np.max(np.abs(frame[:, hole] - over(CLEAR, bare[:, hole]))))
    frame_error = float(np.max(np.abs(frame[:, ~hole] - SOLID[:3])))
    checks["cutout_frame_and_holes"] = {"opaque_max_error": frame_error,
                                       "aperture_max_error": aperture_error}
    # Bilateral filtering renormalizes a different footprint at a silhouette.
    assert frame_error < 2e-5 and aperture_error < .02, checks["cutout_frame_and_holes"]
    for source, near_plane, far_plane in (("Dh", 7.5, 12000.), ("Far", 1., 80000.)):
        result = render([(BLUE, 1.5, True)], distant_depth=(source, near_plane, far_plane))
        clipped = float(np.max(np.abs(result[:, :WIDTH // 2] - over(BLUE, np.asarray(SKY[:3])))))
        visible = float(np.max(np.abs(result[:, WIDTH // 2:] - over(BLUE, bare[:, WIDTH // 2:]))))
        checks[source + "_opaque_depth_under_glass"] = {"clipped_max_error": clipped,
                                                        "visible_max_error": visible}
        assert clipped < 2e-5 and visible < .02, checks

    def check_water_repair(guard_foreground):
        # The late far-water mesh may replace the early cloud color. Exercise the
        # actual FarMesh shader, shared D24S8 and R8 stencil conversion:
        # far water, glass, near wall, rejected land, and water ahead of clouds.
        gl.glScissor = C.CFUNCTYPE(None, *([C.c_int] * 4))(gl.egl.eglGetProcAddress(b"glScissor"))
        mesh_vertex = """#version 150
        out vec4 vertexColor; out vec2 texCoord0, relXZ, worldXZ;
        out float vertexDistance, curveSagV, fadeV; out vec3 normalV, upV, viewPos;
        uniform float WindowDepth, MaterialAlpha;
        void main() {
            vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
            gl_Position = vec4(p * 2.0 - 1.0, WindowDepth * 2.0 - 1.0, 1.0);
            vertexColor = vec4(1.0, 0.0, 1.0, MaterialAlpha);
            texCoord0 = p; relXZ = worldXZ = vec2(0.0); curveSagV = 0.0;
            vertexDistance = 100.0; fadeV = 1.0; normalV = upV = vec3(0.,1.,0.);
            viewPos = vec3(0., -10., -100.);
        }"""
        client_dir = root / "src/main/java/com/yourname/radaraddon/dhground/client"
        def java_literal(file, pattern):
            literal = re.search(pattern, (client_dir / file).read_text()).group(1)
            return json.loads(literal)
        render_source = (client_dir / "DhGroundComposite.java").read_text()
        prime_main = re.search(r'PRIME_MAIN\s*=\s*"""(.*?)""";', render_source, re.S).group(1)
        far_cover = (shader_dir.parent / "include/far_cover.glsl").read_text()
        mask_vert = java_literal("DhGroundComposite.java", r'PRIME_VSH\s*=\s*(".*?");')
        prime = gl.program(mask_vert, "#version 150\n" + far_cover + "\n" + prime_main, "production water depth prime")
        mask_frag = java_literal("FarWaterCloudCoverage.java", r'GL_FRAGMENT_SHADER,\s*(".*?")\);')
        convert = gl.program(mask_vert, mask_frag, "production stencil-to-R8")
        for name, signature in (("glStencilMask", [uint]), ("glStencilFunc", [uint, C.c_int, uint]),
                                ("glStencilOp", [uint, uint, uint])):
            setattr(gl, name, C.CFUNCTYPE(None, *signature)(gl.egl.eglGetProcAddress(name.encode())))
        mesh_dir = shader_dir.parent / "core"
        mesh = gl.program(mesh_vertex, read_shader(mesh_dir / "far_mesh.fsh"), "production W")
        gl.glActiveTexture(0x84C0)
        water_tex = gl.texture(np.full((2, 2, 4), [.02, .16, .46, 1.], np.float32))
        owners = gl.texture_int(np.zeros((2, 2, 4), dtype=np.int32))
        mask = uint()
        gl.glGenTextures(1, C.byref(mask))
        gl.glBindTexture(0x0DE1, mask.value)
        gl.glTexImage2D(0x0DE1, 0, 0x8229, WIDTH, HEIGHT, 0, 0x1903, 0x1401, None)
        for pname in (0x2800, 0x2801):
            gl.glTexParameteri(0x0DE1, pname, 0x2600)

        def crop(first, last):
            gl.glEnable(0x0C11)
            gl.glScissor(first, 0, last - first, HEIGHT)

        def draw_water(first, last, distance, *, land=False):
            scene()
            crop(first, last)
            gl.glEnable(0x0B71)
            gl.glDepthMask(True)
            gl.glDisable(0x0BE2)
            gl.glUseProgram(mesh)
            gl.glActiveTexture(0x84C0)
            gl.glBindTexture(0x0DE1, water_tex)
            gl.glActiveTexture(0x84C1)
            gl.glBindTexture(*owners)
            for name, value in {"FarPass": 2., "FarFog": (1000., 2000.),
                                "FarDhCoverage": 1, "MaterialAlpha": 1. if land else 0.,
                                "WindowDepth": float(depth_for(distance, NEAR, FAR))}.items():
                gl.uniform(mesh, name, value)
            gl.glDrawArrays(4, 0, 3)
            gl.glDisable(0x0C11)

        def read_color():
            pixels = np.empty((HEIGHT, WIDTH, 4), np.float32)
            gl.glReadBuffer(0x8CE0)
            gl.glReadPixels(0, 0, WIDTH, HEIGHT, 0x1908, 0x1406, pixels.ctypes.data)
            return pixels[..., :3].copy()

        scene()
        gl.glDepthMask(True)
        gl.glClearColor(*SKY)
        gl.glClear(0x4100)
        crop(8, 12)
        surface(SOLID, .7)
        gl.glDisable(0x0C11)
        textures, cloud_uniforms, _ = cloud()

        # Both colour inputs have the normalized RGBA8 format of the ordinary
        # main target. Index the exact display pixels, including a 1-code change.
        def rgba8(rgb):
            handle = gl.texture(np.zeros((HEIGHT, WIDTH, 4)))
            data = np.full((HEIGHT, WIDTH, 4), 255, dtype=np.uint8)
            data[..., :3] = np.rint(np.clip(rgb, 0., 1.) * 255.).astype(np.uint8)
            gl.glTexImage2D(0x0DE1, 0, 0x8058, WIDTH, HEIGHT, 0, 0x1908, 0x1401, data.ctypes.data)
            return handle

        backdrop = read_color()
        crop(0, 2)
        surface((0., 0., 0., 0.), 2., writes_depth=False)
        crop(2, 3)
        surface(BLUE, 3800.)  # geometry behind W changed depth; retain distance ownership
        crop(4, 6)
        surface(BLUE, 2.)
        crop(6, 8)
        surface(BLUE, 2., writes_depth=False)
        gl.glDisable(0x0C11)
        rgb = np.rint(backdrop[0, 3] * 255.).astype(int)
        rgb[0] += 1 if rgb[0] < 255 else -1
        # One stored code on one pixel, not exaggerated high-contrast tint.
        gl.glEnable(0x0C11)
        gl.glScissor(3, 0, 1, 1)
        gl.glClearColor(*(rgb / 255.), 1.)
        gl.glClear(0x4000)
        gl.glDisable(0x0C11)
        early = read_color()

        mc_depth = np.empty((HEIGHT, WIDTH), np.float32)
        gl.glReadPixels(0, 0, WIDTH, HEIGHT, 0x1902, 0x1406, mc_depth.ctypes.data)
        # Reproduce the no-feedback layout for W. Its depth is shared with a
        # different draw-colour target while the prime samples the two scene colours.
        mask_fbo = uint()
        gl.glGenFramebuffers(1, C.byref(mask_fbo))
        gl.glBindFramebuffer(0x8D40, mask_fbo.value)
        gl.glFramebufferTexture2D(0x8D40, 0x8CE0, 0x0DE1, mask.value, 0)
        private_depth = uint()
        gl.glGenTextures(1, C.byref(private_depth))
        gl.glBindTexture(0x0DE1, private_depth.value)
        gl.glTexImage2D(0x0DE1, 0, 0x88F0, WIDTH, HEIGHT, 0, 0x84F9, 0x84FA, None)
        gl.glFramebufferTexture2D(0x8D40, 0x821A, 0x0DE1, private_depth.value, 0)
        assert gl.glCheckFramebufferStatus(0x8D40) == 0x8CD5
        gl.glDepthMask(True)
        gl.glClear(0x0100)
        gl.glUseProgram(prime)
        depth_sample = gl.texture(mc_depth)
        inputs = {"Mc": depth_sample, "Dh": depth_sample,
                  "CloudBackdrop": rgba8(backdrop), "CurrentSceneColor": rgba8(early),
                  "OpaqueDepth": gl.texture(textures["SceneDepth"])}
        for unit, (sampler, texture) in enumerate(inputs.items()):
            gl.glActiveTexture(0x84C0 + unit)
            gl.glBindTexture(0x0DE1, texture)
            gl.uniform(prime, sampler, unit)
        for name, value in {"FarScene": (NEAR, FAR, 0., FAR),
                            "FarProj": (projection[0, 0], projection[1, 1], NEAR, FAR),
                            "GuardForeground": int(guard_foreground)}.items():
            gl.uniform(prime, name, value)
        gl.glEnable(0x0B71)
        gl.glDepthMask(True)
        gl.glDisable(0x0BE2)
        gl.glDrawArrays(4, 0, 3)
        scene()
        gl.glFramebufferTexture2D(0x8D40, 0x821A, 0x0DE1, private_depth.value, 0)

        # Depth failures and shader discards leave the stencil unchanged.
        gl.glEnable(0x0B90)
        gl.glStencilMask(0xff)
        gl.glClear(0x0400)
        gl.glStencilFunc(0x0207, 1, 0xff)
        gl.glStencilOp(0x1E00, 0x1E00, 0x1E01)
        draw_water(0, 12, 3000.)
        draw_water(12, 16, 3000., land=True)
        draw_water(16, WIDTH, 10.)
        before_repair = read_color()
        water_depth = np.empty((HEIGHT, WIDTH), np.float32)
        gl.glReadPixels(0, 0, WIDTH, HEIGHT, 0x1902, 0x1406, water_depth.ctypes.data)
        gl.glStencilMask(0)
        gl.glStencilFunc(0x0202, 1, 0xff)
        gl.glStencilOp(0x1E00, 0x1E00, 0x1E00)
        gl.glBindFramebuffer(0x8D40, mask_fbo.value)
        gl.glDisable(0x0B71)
        gl.glDisable(0x0BE2)
        gl.glDepthMask(False)
        gl.glClearColor(0., 0., 0., 0.)
        gl.glClear(0x4000)
        gl.glUseProgram(convert)
        gl.glDrawArrays(4, 0, 3)
        gl.glDisable(0x0B90)
        gl.glReadBuffer(0x8CE0)
        coverage = np.zeros((HEIGHT, WIDTH), np.uint8)
        gl.glReadPixels(0, 0, WIDTH, HEIGHT, 0x1903, 0x1401, coverage.ctypes.data)
        should_repair = np.broadcast_to(((np.arange(WIDTH) < 4) | (np.arange(WIDTH) >= 16)),
                                        coverage.shape).copy()
        if guard_foreground:
            should_repair[0, 3] = False
        else:
            should_repair[:, 6:8] = True
        np.testing.assert_array_equal(coverage, should_repair.astype(np.uint8) * 255)
        # Retain the early history and opaque depth snapshot as the game does.
        # Only W's fresh depth and coverage may change for the repair.
        textures.update(FarDepth=water_depth, WaterCoverage=mask.value)
        cloud_uniforms.update(HasFar=1, FarPlanes=(NEAR, FAR))
        gl.glDisable(0x0BE2)
        gl.glDisable(0x0B71)
        reference = gl.draw(composite, WIDTH, HEIGHT, textures, cloud_uniforms)
        masked = gl.draw(composite, WIDTH, HEIGHT, textures,
                         {**cloud_uniforms, "RepairWaterOnly": 1})
        def compose(layer):
            return layer[..., :3] + before_repair * (1. - layer[..., 3:4])
        expected = early.copy()
        expected[should_repair] = compose(reference)[should_repair]
        blend_cloud(masked)
        actual = read_color()
        np.testing.assert_allclose(actual, expected, atol=2e-5, rtol=0.)
        np.testing.assert_array_equal(masked[~should_repair], 0.)
        np.testing.assert_allclose(actual[:, 8:12], np.broadcast_to(SOLID[:3], (HEIGHT,4,3)), atol=2e-6)
        assert np.min(reference[:, :3, 3]) > .25 and np.max(reference[:, 16:, 3]) < 1e-5
        # A colour-only pane has no close depth to stop W. Check its exact RGB
        # survives before any later foreground is drawn. The guard-off run is the
        # negative control; its colour is replaced despite the opaque-depth fix.
        depthless_error = float(np.max(np.abs(actual[:, 6:8] - early[:, 6:8])))
        if guard_foreground:
            assert depthless_error < 2e-5, depthless_error
        else:
            assert depthless_error > .05, depthless_error
        missing_repair = float(np.max(np.abs(before_repair[:, :4] - expected[:, :4])))
        assert missing_repair > .1
        # An unmasked repair may still skip glass if late far depth contains it.
        # The mask must suppress repair even with an unconstrained far-depth tap.
        unprotected = np.where(should_repair, water_depth, 1.).astype(np.float32)
        gl.glDisable(0x0BE2)
        unmasked = gl.draw(composite, WIDTH, HEIGHT, {**textures, "FarDepth": unprotected}, cloud_uniforms)
        no_mask_error = float(np.max(np.abs(compose(unmasked)[:, 4:8] - early[:, 4:8])))
        assert no_mask_error > .05
        scene()
        gl.glFramebufferTexture2D(0x8D40, 0x821A, 0x0DE1, depth.value, 0)
        # A modded translucent foreground drawn after water/composite should blend
        # correctly over the repaired scene without needing a depth write.
        scene()
        crop(0, 4)
        surface(BLUE, .6, writes_depth=False)
        gl.glDisable(0x0C11)
        after_water_glass = read_color()
        after_water_error = float(np.max(np.abs(after_water_glass[:, :4] - over(BLUE, actual[:, :4]))))
        assert after_water_error < 2e-5, after_water_error
        return {"pre_water_depthless_glass_max_error": depthless_error,
                "one_code_pixel_protected": bool(coverage[0, 3] == 0),
                "farther_depth_writing_pixels_owned_by_water": int(np.count_nonzero(coverage[:, 2])),
                "zero_alpha_water_pixels": int(np.count_nonzero(coverage[:, :2])),
                "after_water_depthless_glass_max_error": after_water_error,
                "water_coverage_pixels": int(np.count_nonzero(coverage)),
                "total_pixels": int(coverage.size), "masked_max_error": float(np.max(np.abs(actual - expected))),
                "skipping_repair_max_error": missing_repair,
                "unmasked_with_open_far_depth_glass_error": no_mask_error}

    checks["far_water_repair"] = check_water_repair(True)
    checks["water_guard_off_negative"] = check_water_repair(False)
    if client_assets:
        from io import BytesIO
        from zipfile import ZipFile

        from PIL import Image

        with ZipFile(client_assets) as assets:
            for name, cutoff in (("glass", .1), ("glass_pane_top", .5),
                                 ("blue_stained_glass", 0.), ("tinted_glass", 0.),
                                 ("ice", 0.)):
                entry = f"assets/minecraft/textures/block/{name}.png"
                with Image.open(BytesIO(assets.read(entry))) as tile:
                    texels = np.asarray(tile.convert("RGBA"), dtype=np.float32) / 255.
                texture = gl.texture(texels)
                xs = ((np.arange(WIDTH) + .5) / WIDTH * texels.shape[1]).astype(int)
                ys = ((np.arange(HEIGHT) + .5) / HEIGHT * texels.shape[0]).astype(int)
                sampled = texels[ys[:, None], xs]
                alpha = sampled[:, :, 3:4]
                accepted = alpha >= cutoff
                expected = np.where(accepted, sampled[:, :, :3] * alpha + bare * (1. - alpha), bare)
                kw = {"before_material" if cutoff else "after_material":
                      ((CLEAR, 2.), {"texture": texture, "alpha_cutoff": cutoff})}
                error = float(np.max(np.abs(render(**kw) - expected)))
                # The reconstruction kernel changes its neighborhood at cutout texture edges.
                assert error < (.02 if cutoff else 2e-5), (entry, error)
                old = float(np.max(np.abs(render(stage="late", **kw) - expected)))
                if not cutoff:
                    assert old > .05, (entry, old)
                checks["minecraft_texture_" + name] = {"fixed_max_error": error,
                                                      "late_max_error": old}
    return {"renderer": gl.renderer, "version": gl.version,
            "scope": "Java source hooks; native GL trace, composite, far-water fragments, D24 and R8; no Forge client",
            "checks": checks}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    parser.add_argument("--client-assets", type=Path, help="optional Minecraft 1.20.1 client jar for actual block textures")
    args = parser.parse_args()
    print(json.dumps(run(args.root.resolve(), args.client_assets), indent=2))
