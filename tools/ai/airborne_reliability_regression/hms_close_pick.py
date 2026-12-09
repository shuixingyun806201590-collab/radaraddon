"""Replay the production HMS picker and contact eligibility against recorded ship/camera inputs."""
import argparse
import re
import tempfile
from pathlib import Path

from contact_adapter_probe import STUBS as CONTACT_STUBS, java_block
from hud_render_probe import PKG, STUBS as HUD_STUBS
from tier_probe import java_sources
from track_probe import CLASSES, compile_probe, run


def main():
    here = Path(__file__).resolve().parent
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=here.parents[2])
    root = parser.parse_args().root
    src = root / "src/main/java" / PKG
    hud = (src / "client/hmd/AirborneHmdHud.java").read_text(encoding="utf-8")
    block_entity = (src / "block/entity/AirborneRadarBlockEntity.java").read_text(encoding="utf-8")
    hms_range = re.search(r"public static final double HMS_RANGE\s*=\s*[^;]+;", block_entity).group(0)
    picker = java_block(hud, "public static long pickHmsShip(")
    helpers = [java_block(hud, marker) for marker in (
        "private static AirborneRadarTarget feedContact(", "private static boolean isFeedFriend("
    ) if marker in hud]
    fixture = (here / "HmsClosePick.java.in").read_text(encoding="utf-8")
    fixture = fixture.replace("/* PICKER */", picker).replace("/* HELPERS */", "\n".join(helpers))
    stubs = {
        "Vec3": HUD_STUBS["net/minecraft/world/phys/Vec3.java"],
        "BlockPos": HUD_STUBS["net/minecraft/core/BlockPos.java"],
        "Window": HUD_STUBS["net/minecraft/client/Window.java"],
        "Level": CONTACT_STUBS["net/minecraft/world/level/Level.java"],
        "Nullable": CONTACT_STUBS["org/jetbrains/annotations/Nullable.java"],
        "ControlCraftCameraCompat": HUD_STUBS[PKG + "client/ControlCraftCameraCompat.java"],
        "AirborneScanWire": CONTACT_STUBS[PKG + "network/AirborneScanWire.java"],
        "AirborneRadarBlockEntity": CONTACT_STUBS[PKG + "block/entity/AirborneRadarBlockEntity.java"]
                .replace("public enum AirborneMode", hms_range + " public enum AirborneMode"),
        "Minecraft": """package net.minecraft.client;
public class Minecraft {
    public net.minecraft.world.level.Level level = new net.minecraft.world.level.Level();
    public Window getWindow() { return new Window(); }
}""",
        "AABB": """package net.minecraft.world.phys;
public record AABB(double x, double y, double z, double radius) {
    public AABB inflate(double amount) { return new AABB(x, y, z, radius + amount); }
    public boolean intersects(AABB other) {
        double limit = radius + other.radius;
        return Math.abs(x - other.x) < limit && Math.abs(y - other.y) < limit && Math.abs(z - other.z) < limit;
    }
}""",
        "SensorFeedCache": """package com.yourname.radaraddon.client.display;
import java.util.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.network.AirborneScanWire;
public class SensorFeedCache {
    public static AirborneFeed feed;
    public static AirborneFeed getAirborne(BlockPos pos) { return feed; }
    public static class AirborneFeed {
        public List<AirborneRadarTarget> targets = new ArrayList<>();
        public AirborneRadarBlockEntity.AirborneMode mode = AirborneRadarBlockEntity.AirborneMode.HMS;
        public boolean powered = true, fromRadar = true;
        public long updatedAtMs, observationUpdatedAtMs, hmsLockId, primaryLockedId;
        public Vec3 targetPos, targetVel;
        public double displayRange, targetDistance;
        public AirborneScanWire scan = new AirborneScanWire();
    }
}""",
        "HmsClosePick": fixture,
    }
    sources = java_sources(root, "com.yourname.radaraddon.radar", CLASSES)
    sources += [src / name for name in (
        "block/entity/AirborneRadarTarget.java", "client/display/AirborneContactStyle.java",
        "client/display/AirborneContactView.java", "client/hmd/AirborneHmdHudPos.java",
    )]
    with tempfile.TemporaryDirectory() as temp:
        output = compile_probe(Path(temp), sources, stubs)
        print(run(["java", "-cp", str(output), "com.yourname.radaraddon.client.hmd.HmsClosePick"]).stdout.strip())


if __name__ == "__main__":
    main()
