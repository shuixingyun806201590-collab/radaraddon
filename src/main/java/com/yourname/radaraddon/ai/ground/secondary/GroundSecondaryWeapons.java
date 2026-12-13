package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.tac.GroundObs;
import com.yourname.radaraddon.ai.ground.tac.GroundPicture;
import com.yourname.radaraddon.ai.ground.tac.GroundTactician;
import com.yourname.radaraddon.campaign.CampaignIntel;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import com.yourname.radaraddon.campaign.soldier.SiegeSoldier;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

/** Per tactical tank, beside its existing main gun/coax. Lost/pooled units cannot retain a global weapon lease. */
public final class GroundSecondaryWeapons {
    private final long shipId;
    private List<GroundSecondaryRef> guns = List.of();
    private List<GroundSecondaryRef> defenses = List.of();
    private long lastScan = Long.MIN_VALUE, lastTick = Long.MIN_VALUE, lastWarning = Long.MIN_VALUE;
    private int cursor;
    private long shots;
    private final double[] predicted = new double[3];

    public GroundSecondaryWeapons(long shipId) { this.shipId = shipId; }

    public void tick(ServerLevel level, long now, GroundTactician tac, GroundPicture picture, GroundObs[] obs, int nObs) {
        if (lastTick == now || level == null || !VsPhysics.isLiveLevel(level) || !level.getServer().isSameThread()) return;
        lastTick = now;
        if (VsPhysics.loadedShipById(level, shipId) == null || picture.hp <= 0) {
            for (var defense : defenses) GroundTankAps.release(defense.block.get());
            guns = List.of(); defenses = List.of(); lastScan = Long.MIN_VALUE;
            return;
        }
        if (lastScan == Long.MIN_VALUE || now < lastScan || now - lastScan >= GroundSecondaryRules.SCAN_PERIOD) {
            List<GroundSecondaryRef> found = GroundSecondaryMounts.scan(level, shipId);
            List<GroundSecondaryRef> attack = new ArrayList<>(), protection = new ArrayList<>();
            for (var next : found) for (var old : guns) {
                if (next.address != null ? next.address.equals(old.address) : old.address == null && next.block.get() == old.block.get()) {
                    next.controlled = old.controlled;
                    break;
                }
            }
            for (var next : found) {
                if (GroundTankAps.supported(next.block.get())) protection.add(next);
                else attack.add(next);
            }
            for (var old : defenses) {
                boolean retained = false;
                for (var next : protection) if (next.block.get() == old.block.get()) { retained = true; break; }
                if (!retained) GroundTankAps.release(old.block.get());
            }
            guns = attack; defenses = protection;
            lastScan = now;
        }
        // Defensive leases are refreshed every tank tick, independent of the offensive weapon service budget.
        for (var defense : defenses) {
            var be = GroundSecondaryMounts.resolve(level, shipId, defense);
            var mount = defense.address == null ? null : ContraptionWeapons.resolve(level, defense.address);
            if (be == null || defense.address != null && mount == null) { GroundTankAps.release(defense.block.get()); continue; }
            try {
                if (mount == null) GroundTankAps.service(level, shipId, be, null, now);
                else ContraptionWeapons.run(mount, () -> GroundTankAps.service(level, shipId, be, mount, now));
            } catch (RuntimeException failure) { warn(now, failure); }
        }
        var track = tac.memory.target();
        boolean want = GroundSecondaryRules.target(track, tac.order.aimId, tac.order.coax,
                now, tac.rules.fireLosAge > 0 ? Math.min(tac.rules.fireLosAge, tac.rules.losHold) : tac.rules.losHold,
                tac.rules.vanishTicks);
        Vec3 target = null, velocity = Vec3.ZERO;
        if (want && currentEnemy(level, track.id, track.kind, obs, nObs)) {
            track.predict(now, tac.rules.maxLead, predicted);
            target = new Vec3(predicted[0], predicted[1], predicted[2]);
            velocity = new Vec3(track.vx, track.vy, track.vz);
            if (!tac.planner.laneClear(picture, target.x, target.z)) target = null;
        }
        int n = Math.min(guns.size(), GroundSecondaryRules.SERVICES_PER_TICK);
        for (int i = 0; i < n; i++) {
            GroundSecondaryRef gun = guns.get(Math.floorMod(cursor++, guns.size()));
            try {
                if (GroundSecondaryGuns.service(level, shipId, gun, target, velocity, tac.rules.coaxRange, now)) shots++;
            } catch (RuntimeException failure) { warn(now, failure); }
        }
    }

    private void warn(long now, RuntimeException failure) {
        if (lastWarning == Long.MIN_VALUE || now < lastWarning || now - lastWarning >= 200) {
            lastWarning = now;
            RadarAddonMod.LOGGER.warn("[tank-secondary] device failed on ship {}", shipId, failure);
        }
    }

    /** The current feed still authorizes this contact; recheck death, creative exemption and same-side infantry. */
    static boolean currentEnemy(ServerLevel level, long id, int kind, GroundObs[] obs, int nObs) {
        if (id <= 0 || id > Integer.MAX_VALUE || obs == null) return false;
        boolean present = false;
        for (int i = 0; i < nObs && i < obs.length; i++) if (obs[i] != null && obs[i].id == id && obs[i].kind == kind) { present = true; break; }
        if (!present || !(level.getEntity((int) id) instanceof LivingEntity entity) || !entity.isAlive() || entity.isRemoved()
                || entity instanceof SiegeSoldier || entity instanceof FakePlayer) return false;
        return !(entity instanceof ServerPlayer player) || !CampaignIntel.exempt(CampaignSavedData.get(level), player);
    }

    public String status() { return "副武器 " + guns.size() + " / APS " + defenses.size() + " / 已发 " + shots; }
}
