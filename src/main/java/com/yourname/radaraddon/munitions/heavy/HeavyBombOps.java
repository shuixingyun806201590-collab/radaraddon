package com.yourname.radaraddon.munitions.heavy;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.procedures.AgmVsBlastHelper;
import com.yourname.radaraddon.destruction.WarheadDestructionProfile;
import com.yourname.radaraddon.destruction.WeaponDestruction;
import com.yourname.radaraddon.munitions.EarthPenetratorOps;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Heavy bomb terminal effects: EarthPenetratorOps.detonate with the type's scaled numbers, plus a ring of child
 * destruction events around the burst so the crater reaches the scaled radius (one event is capped at power 40).
 */
public final class HeavyBombOps {
    private HeavyBombOps() {}

    public static void detonate(HeavyBombEntity bomb, Vec3 at) {
        if (bomb == null || at == null) return;
        var tag = bomb.getPersistentData();
        if (tag.getBoolean(EarthPenetratorOps.NBT_BOOM)) return;
        tag.putBoolean(EarthPenetratorOps.NBT_BOOM, true);
        if (!(bomb.level() instanceof ServerLevel sl)) {
            if (!bomb.level().isClientSide()) bomb.discard();
            return;
        }
        if (BreadMissileVsSafety.isOwnShipBlast(bomb, at)) {
            tag.putBoolean(EarthPenetratorOps.NBT_BOOM, false);
            return;
        }
        HeavyBombType type = bomb.kind();
        float power = type.power();
        if (!WeaponDestruction.beginTerminal(bomb, at, Math.min(40, power))) return;
        try {
            com.yourname.radaraddon.FcrStrikeTracker.notifyImpact(bomb, at);
        } catch (Throwable ignored) {
        }
        WeaponSpectacle.broadcast(sl, at.x, at.y, at.z, WeaponSpectacle.LARGE, power);
        Vec3 impulse = bomb.getDeltaMovement();
        if (impulse.lengthSqr() < 1.0e-6) impulse = new Vec3(0, -1, 0);
        long shipId = AgmVsBlastHelper.targetShipId(bomb);
        try {
            // AI mass debit, ship splash and impulse take the scaled power; its crater is the central power-40 event.
            AgmVsBlastHelper.sphereBlast(sl, bomb, at, power, shipId, impulse);
        } catch (Throwable ignored) {
            TaovHeBlast.detonate(sl, bomb, at, power);
            TaovHeBlast.splashNearbyShips(sl, bomb, at, power, impulse);
        }
        ring(sl, bomb, type, at);
        EarthPenetratorOps.hurtLiving(sl, bomb, at, type.entityDamage(), type.entityRadius());
        bomb.discard();
        com.yourname.radaraddon.campaign.DispatchAir.detonated(sl, bomb, type, at);
    }

    /**
     * Child events with their own IDs (never position-deduped). No source: the impact snapshot would pull every child
     * back onto the hit face. Blocks are still checked per cell at commit (protection zones, Forge filtering).
     */
    private static void ring(ServerLevel sl, HeavyBombEntity bomb, HeavyBombType type, Vec3 at) {
        if (type.ringCount <= 0 || !com.yourname.radaraddon.radionet.MiluStrikeOps.mayBreak(bomb)) return;
        double d = type.ringDistance();
        UUID id = bomb.getUUID();
        double phase = (id.getLeastSignificantBits() & 0xffff) / 65536.0 * Math.PI * 2;
        for (int i = 0; i < type.ringCount; i++) {
            double a = phase + i * Math.PI * 2 / type.ringCount;
            Vec3 p = at.add(Math.cos(a) * d, 0, Math.sin(a) * d);
            UUID child = UUID.nameUUIDFromBytes((id + ":heavy-ring:" + i).getBytes(StandardCharsets.UTF_8));
            if (WeaponDestruction.submit(sl, null, p, Vec3.ZERO, WarheadDestructionProfile.he(type.ringPower), child))
                WeaponSpectacle.broadcast(sl, p.x, p.y, p.z, WeaponSpectacle.LARGE, type.ringPower);
        }
    }

    /** Called from EarthPenetratorOps.detonate so the shared pierce path ends here for heavy bombs. */
    public static boolean handles(Entity source) {
        return source instanceof HeavyBombEntity;
    }
}
