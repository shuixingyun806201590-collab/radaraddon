package com.yourname.radaraddon.weaponecho;

import com.yourname.radaraddon.bread.BombFallAudio;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.munition.MissileBurnout;
import net.minecraft.core.registries.BuiltInRegistries;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.lang.ref.WeakReference;
import java.util.UUID;

/** One weak entry per join. Only transformed shipyard positions need recalculation. */
final class WeaponEchoCandidate extends WeakReference<Entity> implements WeaponEchoPose {
    final UUID id;
    private int chunkX, chunkZ;
    private boolean located, shipyard;
    private long positionTick = Long.MIN_VALUE;
    private Vec3 position;
    long sampleTick = Long.MIN_VALUE;
    private Vec3 velocity;
    private float yaw, pitch;
    private int typeId;
    private byte flags, whistleTier;
    final boolean nativeProjectile;
    private Vec3 previousNativePosition;
    private boolean wasMoving;
    private NativeFlightSample nativeSample;
    private long nativeSampleTick = Long.MIN_VALUE;

    WeaponEchoCandidate(Entity entity) {
        super(entity);
        id = entity.getUUID();
        nativeProjectile = entity instanceof net.minecraft.world.entity.projectile.Projectile
                && WeaponEchoTags.firstParty(entity.getType());
        previousNativePosition = entity.position();
    }

    /** A stationary model sends its final rest position once, then costs no packets. */
    boolean nativeMotionChanged(Entity entity) {
        if (!nativeProjectile) return false;
        Vec3 p = entity.position();
        boolean moving = p.x != previousNativePosition.x || p.y != previousNativePosition.y || p.z != previousNativePosition.z;
        previousNativePosition = p;
        boolean changed = wasMoving || moving;
        wasMoving = moving;
        return changed;
    }

    NativeFlightSample nativeSample(Entity entity, long tick) {
        if (nativeSampleTick != tick) {
            Vec3 p = worldPosition(entity, tick);
            Vec3 v = shipyard ? MunitionKinematics.worldDelta(entity) : entity.getDeltaMovement();
            nativeSample = new NativeFlightSample(entity.getId(), id, p.x, p.y, p.z, (float)v.x, (float)v.y, (float)v.z);
            nativeSampleTick = tick;
        }
        return nativeSample;
    }

    Vec3 worldPosition(Entity entity, long tick) {
        if (positionTick != tick) {
            int x = entity.getBlockX() >> 4, z = entity.getBlockZ() >> 4;
            if (!located || x != chunkX || z != chunkZ) {
                shipyard = VS2ReflectionHelper.isOfficialShipyardChunk(entity.level(), x, z);
                located = true;
                chunkX = x;
                chunkZ = z;
            }
            position = shipyard ? MunitionKinematics.worldPos(entity) : entity.position();
            positionTick = tick;
        }
        return position;
    }

    void sample(Entity entity, long tick) {
        if (sampleTick == tick) return;
        worldPosition(entity, tick);
        velocity = shipyard ? MunitionKinematics.worldDelta(entity) : entity.getDeltaMovement();
        yaw = entity.getYRot();
        pitch = entity.getXRot();
        if (shipyard) {
            double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
            Vec3 dir = MunitionKinematics.toWorldDir(entity, new Vec3(Math.sin(y)*Math.cos(p), Math.sin(p), Math.cos(y)*Math.cos(p)));
            yaw = (float)Math.toDegrees(Math.atan2(dir.x, dir.z));
            pitch = (float)Math.toDegrees(Math.atan2(dir.y, Math.hypot(dir.x, dir.z)));
        }
        typeId = BuiltInRegistries.ENTITY_TYPE.getId(entity.getType());
        whistleTier = BombFallAudio.whistleCode(entity);
        flags = (byte)((MissileBurnout.applies(entity) || MissileBurnout.waterApplies(entity))
                && MissileBurnout.exhaustVisible(entity) ? 1 : 0);
        sampleTick = tick;
    }

    public UUID id() { return id; }
    public int typeId() { return typeId; }
    public double x() { return position.x; }
    public double y() { return position.y; }
    public double z() { return position.z; }
    public float vx() { return (float)velocity.x; }
    public float vy() { return (float)velocity.y; }
    public float vz() { return (float)velocity.z; }
    public float yRot() { return yaw; }
    public float xRot() { return pitch; }
    public byte flags() { return flags; }
    public byte whistleTier() { return whistleTier; }
}
