#!/usr/bin/env python3
"""PA-3 (CREW's container probe 11-18: a canopy in view 775 frames, 31 skipped): client.ParachuteSkippedDraw draws a
ParachuteEntity that vanilla LevelRenderer.renderLevel skipped only because the render section at its block position is
not compiled (vanilla, 1.20.1 bytecode: shouldRender -> isOutsideBuildHeight || isChunkCompiled -> renderEntity; the
AFTER_ENTITIES stage is dispatched after that loop, with no section compiled in between - so the same test cannot draw one
twice).
  1  source (comment-stripped): top-level, client, AFTER_ENTITIES only, a live level first; ParachuteEntity only; vanilla's
     test exactly (in view, inside the build height, section not compiled); vanilla's transform (lerped position and yaw,
     the dispatcher's light); its own buffer (no renderBuffers), flushed when it drew;
  2  mutants, each must fail a check here.
Run: python tools/ai/test_chute_skip_draw.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
F = ROOT / "src/main/java/com/yourname/radaraddon/client/ParachuteSkippedDraw.java"


def code(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    return re.sub(r"[ \t]+\n", "\n", text)


def checks(src):
    c = code(src)
    st = c[c.find("public static void stage("):]
    tops = re.findall(r"^(?:public |final |abstract )*(?:class|interface|record|enum) \w+", c, flags=re.M)
    nested = re.findall(r"^\s+(?:public |private |protected |static |final |abstract )*(?:class|interface|record|enum) \w+", c, flags=re.M)
    return {
        "1 one top-level class, nothing nested, client only": len(tops) == 1 and not nested
            and "@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, value = Dist.CLIENT)" in c,
        "1 AFTER_ENTITIES only; a live level first": (
            "if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {\n\t\t\treturn;" in st
            and st.index("isLiveMinecraftLevel(level)") < st.index("entitiesForRendering()")),
        "1 ParachuteEntity only": "if (!(en instanceof ParachuteEntity)) {\n\t\t\t\tcontinue;" in st,
        "1 vanilla's test: in view, inside the build height, the section not compiled": (
            "return inView && !outsideBuildHeight && !sectionCompiled;" in c
            and "skippedForSection(d.shouldRender(en, e.getFrustum(), cam.x, cam.y, cam.z), level.isOutsideBuildHeight(at.getY()),\n\t\t\t\t\tmc.levelRenderer.isChunkCompiled(at))" in st),
        "1 vanilla's transform: lerped position and yaw, the dispatcher's light": (
            "double x = Mth.lerp(pt, en.xOld, en.getX()), y = Mth.lerp(pt, en.yOld, en.getY()), z = Mth.lerp(pt, en.zOld, en.getZ());" in st
            and "float yaw = Mth.lerp(pt, en.yRotO, en.getYRot());" in st
            and "d.render(en, x - cam.x, y - cam.y, z - cam.z, yaw, pt, e.getPoseStack(), BUFFERS, d.getPackedLightCoords(en, pt));" in st),
        "1 its own buffer, flushed when it drew": (
            "BUFFERS = MultiBufferSource.immediate(new BufferBuilder(" in c and "renderBuffers()" not in c
            and "if (any) {\n\t\t\tBUFFERS.endBatch();" in st),
    }


MUTANTS = [
    ("drawn whatever vanilla did", "return inView && !outsideBuildHeight && !sectionCompiled;", "return inView;"),
    ("outside the build height drawn twice", "return inView && !outsideBuildHeight && !sectionCompiled;", "return inView && !sectionCompiled;"),
    ("vanilla's buffers", "BUFFERS = MultiBufferSource.immediate(new BufferBuilder(1 << 16));",
     "BUFFERS = Minecraft.getInstance().renderBuffers().bufferSource();"),
    ("never flushed", "\t\tif (any) {\n\t\t\tBUFFERS.endBatch();\n\t\t}\n", ""),
    ("every stage", "if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {", "if (false) {"),
    ("every entity", "\t\t\tif (!(en instanceof ParachuteEntity)) {\n\t\t\t\tcontinue;\n\t\t\t}\n", ""),
]


def main():
    src = F.read_text(encoding="utf-8")
    res = checks(src)
    caught = []
    for name, a, b in MUTANTS:
        if src.count(a) != 1:
            res[f"2 mutant anchor unique: {name} ({src.count(a)})"] = False
            continue
        caught.append(not all(checks(src.replace(a, b)).values()))
        if not caught[-1]:
            print("  mutant missed:", name)
    res[f"2 mutants caught {sum(caught)}/{len(MUTANTS)}"] = len(caught) == len(MUTANTS) and all(caught)
    bad = [k for k, v in res.items() if not v]
    for k, v in res.items():
        print(("ok   " if v else "FAIL ") + k)
    print(f"{len(res) - len(bad)}/{len(res)} passed")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
