"""ControlCraft 2.25.6 block-entity sync to the chunk's trackers (user 10-21: "做ControlCraft补丁").

spark NesnlCCoTj: CompactFlap field sync, jet rudder / AsyncLazySynchronizer, camera: ~3.9% of the server thread,
nearly all of it PlayerList.broadcastAll -> one Connection.send per player (PacketDistributor.ALL).
Every ControlCraft client handler drops the packet unless that client has the chunk loaded, so the chunk's trackers
(ChunkMap.getPlayers, extended by VS for ship chunks and by ControlCraft for remote cameras) are the same audience.
Source contracts (no game here). Optional: CC_JAR=<path to Control_Craft 2.25.6 jar> also checks its bytecode.
Run: python tools/ai/test_cc_sync_tracking.py
"""
from pathlib import Path
import json
import os
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
HELP = (J / "compat/controlcraft/ControlCraftSyncTargets.java").read_text(encoding="utf-8")
FIELD = (J / "mixin/controlcraft/MixinCcFieldSyncTracking.java").read_text(encoding="utf-8")
NET = (J / "mixin/controlcraft/MixinCcNetworkHandlerTracking.java").read_text(encoding="utf-8")
BLOCK = (J / "mixin/controlcraft/MixinCcBlockSyncTracking.java").read_text(encoding="utf-8")
PLUGIN = (J / "mixin/RadarMixinPlugin.java").read_text(encoding="utf-8")
CFG = json.loads((ROOT / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8"))
NOARG = "Lnet/minecraftforge/network/PacketDistributor;noArg()Lnet/minecraftforge/network/PacketDistributor$PacketTarget;"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


# 1. the target choice
body = HELP.split("public static PacketDistributor.PacketTarget target(")[1].split("\n    }\n")[0]
check("dist == PacketDistributor.ALL" in body, "only ControlCraft's broadcast-to-all is narrowed")
check("block.getLevel() instanceof ServerLevel level" in body, "server levels only (client / fake levels keep theirs)")
check("getChunkNow(" in body and "getChunk(" not in body.replace("getChunkNow(", "")
      and "getChunkAt" not in body, "never loads a chunk (null off the main thread)")
check("PacketDistributor.TRACKING_CHUNK.with(() -> chunk)" in body, "the chunk's trackers (ChunkMap.getPlayers)")
check(body.rstrip().endswith("return dist.noArg();") and "catch (RuntimeException ignored)" in body,
      "anything else keeps ControlCraft's own target")
check('System.getProperty("radaraddon.ccSyncTracking")' in HELP and "ENABLED &&" in body, "-Dradaraddon.ccSyncTracking=false")
check("public final class ControlCraftSyncTargets" in HELP, "top-level helper (tick path)")

# 2. the injections: exact call, ControlCraft's own names, never fatal
for name, src, methods in (("field", FIELD, ['method = "flushQueued"']),
                           ("network", NET, ['method = "syncForAllPlayers"']),
                           ("block", BLOCK, ['method = {"syncClient", "syncForOtherPlayers", "setPitchYawForceServer"}'])):
    check("@Pseudo" in src and "remap = false)" in src and "require = 0" in src, f"{name}: pseudo, unmapped, optional")
    check(NOARG in src and "@Redirect(" in src, f"{name}: redirects the noArg() call only")
    check(all(m in src for m in methods), f"{name}: target methods")
    check("ControlCraftSyncTargets.target(dist, " in src, f"{name}: through the helper")
for src in (FIELD, NET):
    check("@Shadow(remap = false) @Final private SmartBlockEntity delegate;" in src, "the owning block entity")
check("ControlCraftSyncTargets.target(dist, this)" in BLOCK, "the block entity itself")
for t in ("camera.CameraBlockEntity", "slider.AbstractSlider", "propeller.PropellerBlockEntity", "jet.JetRudderBlockEntity"):
    check(f'"com.verr1.controlcraft.content.blocks.{t}"' in BLOCK, f"target {t}")

# 3. gated to the 2.25 layout, before the generic ControlCraft rule
gate = PLUGIN.split('mixinClassName.contains("MixinCcFieldSyncTracking")\n')[1].split('if (mixinClassName.contains(".controlcraft.")) {')[0]
check(PLUGIN.index("MixinCcFieldSyncTracking") < PLUGIN.index('mixinClassName.contains(".controlcraft.")'), "checked first")
check('resourceHasUtf8(sync, "flushQueued")' in gate and "SmartBlockEntity;" in gate and '"delegate"' in gate,
      "2.25 field sync with the shadowed field")
check('resourceHasUtf8(nh, "syncForAllPlayers")' in gate, "NetworkHandler method present")
check("resourcePresent(targetClassName.replace('.', '/') + \".class\")" in gate, "block targets: per class")
mix = CFG["mixins"]
for m in ("MixinCcFieldSyncTracking", "MixinCcNetworkHandlerTracking", "MixinCcBlockSyncTracking"):
    check(f"controlcraft.{m}" in mix and f"controlcraft.{m}" not in CFG.get("client", []), f"{m}: common (server) side")

# 4. optional: ControlCraft's own bytecode still has what the patch expects
jar = os.environ.get("CC_JAR")
if jar:
    with zipfile.ZipFile(jar) as z:
        def cls(p):
            return z.read("com/verr1/controlcraft/" + p + ".class")
        need = {"foundation/network/sync/ClientboundFieldSyncHandler": [b"flushQueued", b"delegate"],
                "foundation/network/handler/NetworkHandler": [b"syncForAllPlayers", b"delegate"],
                "content/blocks/camera/CameraBlockEntity": [b"syncForOtherPlayers", b"setPitchYawForceServer"],
                "content/blocks/slider/AbstractSlider": [b"syncClient"],
                "content/blocks/propeller/PropellerBlockEntity": [b"syncClient"],
                "content/blocks/jet/JetRudderBlockEntity": [b"syncClient"]}
        for p, words in need.items():
            b = cls(p)
            check(all(w in b for w in words) and b"noArg" in b and b"PacketDistributor" in b, f"bytecode {p}")
        hand = z.read("com/verr1/controlcraft/foundation/network/packets/BlockBoundClientPacket.class")
        check(b"getExistingBlockEntity" in hand, "client handler needs the block entity loaded")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} cc_sync_tracking {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
