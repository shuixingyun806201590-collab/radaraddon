package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.ai.ground.GroundOpticalSight;
import com.yourname.radaraddon.ai.ground.GroundTacSight;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvFireGate;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.ai.ground.secondary.GroundGuardDevices;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** State belongs to a specific loaded core instance, not a reusable TAOV pool ship number. */
final class GroundGuardState {
    final TankInfantryLink link=new TankInfantryLink();
    final ServerLevel level;
    final long shipId, createdAt;
    final GroundCoreBlockEntity core;
    final String model;
    final GroundGuardDevices devices;
    final GroundGuardMotion motion;
    final GroundTacSight terrain;
    final GroundOpticalSight sight;
    final GroundIfvFireGate gate = new GroundIfvFireGate();
    final GroundIfvTarget[] candidates = new GroundIfvTarget[GroundGuardRules.SCAN_INTERVAL * 8];
    final Set<String> scanChecked = new HashSet<>();
    GroundGuardGun gun;
    GroundIfvTarget target, infantry;
    long nextInfantryScan;
    GroundIfvTarget focus;
    long focusUntil;
    long checkedAttacker, checkedUntil;
    int infantryCursor;
    Vec3 center, look;
    boolean upper,battery,indirect;
    long fixedUntil,spotUntil;
    java.util.UUID spotter;
    GroundIfvTarget mark;
    int sightTests, armorChecks, armorMasked, aimBlocked, laneBlocked, friendlyBlocked;
    long lastTick = Long.MIN_VALUE, nextScan, nextFind, shots, armorShots, lastArmor;
    final GroundGuardReview review = new GroundGuardReview();
    long nextReview, reserveArmorUntil;
    String status = "等待车体与炮塔";

    GroundGuardState(ServerLevel level, long shipId, GroundCoreBlockEntity core, String model, long now) {
        this.level = level; this.shipId = shipId; this.core = core; this.model = model; this.createdAt = now;
        motion = new GroundGuardMotion(this);
        devices = new GroundGuardDevices(shipId, core);
        terrain = GroundTacSight.of(level);
        sight = terrain == null ? null : new GroundOpticalSight(level, terrain);
        nextScan = now + Math.floorMod(shipId, GroundGuardRules.SCAN_INTERVAL);
    }

    void clear(String why) { target = null; upper = false; gate.clear(); review.resetAim(); status = why; }
    void searchNow(long now, String why) { clear(why); scanChecked.clear(); nextScan = now; }
    void release(String why) {
        motion.cancel();
        clear(why);
        if (gun != null) gun.release();
        devices.release(level, level.getGameTime());
    }
    String disabledMessage() {
        return GroundGuardRules.hasAps(model) ? "攻击关闭，APS保持激活" : "攻击关闭";
    }
    String describe() {
        return model.toUpperCase(java.util.Locale.ROOT) + " 船" + shipId + "；" + status + motion.describe() + "；目标 "
                + (target == null ? "无" : target.key()) + (focus == null ? "" : "；反击船" + focus.shipId() + " 剩余" + Math.max(0, (focusUntil - lastTick + 19) / 20) + "秒")
                + "；主武器已发 " + shots + "；副武器已发 " + devices.shots()
                + (infantry == null ? "" : "；机枪跟踪 " + infantry.key())
                + (GroundGuardRules.hasAps(model) ? "；APS " + devices.apsRemaining() + "/4" : "；未安装 APS");
    }
}
