package com.yourname.radaraddon.ai.ground.gun;

import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.common.MinecraftForge;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/** CBC can consume the cartridge without ever adding the round to the level. */
public final class GroundGunLaunch {
    private static final ThreadLocal<GroundGunLaunch> ACTIVE = new ThreadLocal<>();
    private static final ThreadLocal<net.minecraft.world.phys.Vec3> ARC = new ThreadLocal<>();
    public static boolean fireArc(net.minecraft.world.phys.Vec3 velocity, java.util.function.BooleanSupplier fire) {
        ARC.set(velocity);
        try { return fire.getAsBoolean(); }
        finally { ARC.remove(); }
    }
    private final PitchOrientedContraptionEntity mount;
    private final boolean giant;
    private AbstractBigCannonProjectile round;

    private GroundGunLaunch(PitchOrientedContraptionEntity mount, boolean giant) {
        this.mount = mount;
        this.giant = giant;
    }
    public static boolean giantMount(PitchOrientedContraptionEntity entity) {
        GroundGunLaunch call = ACTIVE.get();
        return call != null && call.giant && call.mount == entity;
    }
    // Load only together with the optional CBC integration.
    static {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false,
                EntityJoinLevelEvent.class, GroundGunLaunch::joined);
    }
    private static void joined(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof AbstractBigCannonProjectile shot)) return;
        GroundGunLaunch call = ACTIVE.get();
        if (call == null || event.getLevel() != call.mount.level() || event.loadedFromDisk()) return;
        call.round = shot;
        if (call.giant && ARC.get() != null) shot.setDeltaMovement(ARC.get());
    }
    static boolean fire(ServerLevel level, PitchOrientedContraptionEntity entity,
                        MountedBigCannonContraption cannon, boolean giant) {
        if (ACTIVE.get() != null) return false;
        var call = new GroundGunLaunch(entity, giant);
        ACTIVE.set(call);
        try {
            cannon.fireShot(level, entity);
            return call.round != null && level.getEntity(call.round.getUUID()) == call.round;
        } finally {
            ACTIVE.remove();
        }
    }
}
