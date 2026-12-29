package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.sfx.hit.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.registries.ForgeRegistries;
import static com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes.*;

/** Server-authoritative, transient swept projectile. Never keeps a chunk open. */
public final class AircraftCannonShell extends Entity implements IEntityAdditionalSpawnData {
    private CannonAmmo ammo = CannonAmmo.HEI;
    private AircraftCannonProfile profile = AircraftCannonProfile.SINGLE_20;
    private boolean passed;
    private long sourceShip;
    // The standard entity velocity packet saturates each component at 3.9 blocks/tick.
    private Vec3 flight = Vec3.ZERO;

    public AircraftCannonShell(EntityType<? extends AircraftCannonShell> type, Level world) {
        super(type, world);
        noPhysics = true;
    }

    void launch(Vec3 muzzle, Vec3 velocity, long ship, AircraftCannonProfile weapon, CannonAmmo type) {
        setPos(muzzle);
        xo = xOld = muzzle.x;
        yo = yOld = muzzle.y;
        zo = zOld = muzzle.z;
        setDeltaMovement(velocity);
        flight = velocity;
        sourceShip = ship;
        profile = weapon;
        ammo = type;
    }

    public boolean isAP() { return ammo != CannonAmmo.HEI; }
    public CannonAmmo ammoType() { return ammo; }
    @Override protected void defineSynchedData() {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    @Override public void writeSpawnData(FriendlyByteBuf out) {
        out.writeDouble(flight.x).writeDouble(flight.y).writeDouble(flight.z).writeLong(sourceShip);
        out.writeEnum(profile);
        out.writeByte(ammo.code);
    }
    @Override public void readSpawnData(FriendlyByteBuf in) {
        launch(position(), new Vec3(in.readDouble(), in.readDouble(), in.readDouble()), in.readLong(), in.readEnum(AircraftCannonProfile.class), CannonAmmo.decode(in.readUnsignedByte()));
    }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 160 * 160; }

    @Override public void tick() {
        super.tick();
        Vec3 start = position(), end = start.add(flight);
        if (tickCount > AircraftCannonRules.LIFETIME || !VsPhysics.isLiveLevel(level())
                || !WorldShipRayClip.loadedColumns(level(), start, end)) {
            discard();
            return;
        }
        if (level() instanceof ServerLevel server) {
            WorldShipRayHit hit = WorldShipRayClip.clip(server, start, end, sourceShip);
            Vec3 stop = hit.location();
            var contact = ProjectileUtil.getEntityHitResult(server, this, start, stop, new AABB(start, stop).inflate(.5),
                    this::target, .06f);
            // This ProjectileUtil overload returns the entity origin. Recover the entry point
            // on the very same inflated bounds without extending the shot beyond the wall.
            if (contact != null) {
                AABB box = contact.getEntity().getBoundingBox().inflate((double).06f);
                stop = box.contains(start) ? start : box.clip(start, stop).orElse(stop);
            }
            flyBy(server, start, stop);
            setPos(stop);
            if (contact != null || !hit.miss()) {
                impact(server, contact == null ? hit.blockPos() : null, contact == null ? null : contact.getEntity());
                discard();
                return;
            }
        } else {
            setPos(end);
        }
        flight = flight.scale(.998).add(0, -.003, 0);
        setDeltaMovement(flight);
        if (tickCount >= AircraftCannonRules.LIFETIME) discard();
    }

    private boolean target(Entity e) {
        if (!e.isPickable() || !e.isAlive() || e.isSpectator()) return false;
        return sourceShip == 0 || !e.isPassenger() || VsPhysics.shipId(VsPhysics.seatedShip(e)) != sourceShip;
    }

    private void flyBy(ServerLevel level, Vec3 start, Vec3 end) {
        if (passed || tickCount < 2) return;
        Vec3 segment = end.subtract(start);
        double len2 = segment.lengthSqr();
        if (len2 < 1e-8) return;
        for (var p : level.players()) {
            if (p.isSpectator() || p.distanceToSqr(start) > 1024) continue;
            Vec3 ear = p.getEyePosition();
            double t = Math.max(0, Math.min(1, ear.subtract(start).dot(segment) / len2));
            Vec3 near = start.add(segment.scale(t));
            if (ear.distanceToSqr(near) > 16) continue;
            sound(level, near, HitSfxRules.flybyKind(flight.length()), HitSfxMaterial.STEEL);
            passed = true;
            break;
        }
    }

    private static void sound(ServerLevel level, Vec3 p, HitSfxKind kind, HitSfxMaterial m) {
        SoundEvent s = HitSfxSounds.get(HitSfxRules.eventName(kind, HitSfxCaliber.MEDIUM, m, HitSfxLayer.NEAR));
        if (s != null) level.playSound(null, p.x, p.y, p.z, s, SoundSource.BLOCKS, .85f, 1);
    }

    private void impact(ServerLevel level, BlockPos pos, Entity direct) {
        Vec3 at = position();
        HitSfxMaterial material = direct instanceof LivingEntity victim && victim.getArmorValue() > 0
                ? HitSfxMaterial.STEEL : HitSfxMaterial.EARTH;
        boolean debris = false;
        if (pos != null && level.hasChunkAt(pos)) {
            var state = level.getBlockState(pos);
            material = HitSfxProbe.material(state);
            var key = ForgeRegistries.BLOCKS.getKey(state.getBlock());
            boolean armored = material == HitSfxMaterial.STEEL || (key != null && key.getPath().endsWith("_core"));
            debris = WeaponDestructionService.damageCell(level, pos, profile.direct(ammo, armored), true);
        }
        sound(level, at, material == HitSfxMaterial.STEEL ? HitSfxKind.PENETRATE : HitSfxKind.SURFACE, material);
        if (direct != null) hurtTarget(direct, profile.direct(ammo, material == HitSfxMaterial.STEEL)
                + profile.splash(ammo, 0));
        double radius = profile.radius(ammo);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius))) {
            if (victim == direct || !target(victim)) continue;
            var bounds = victim.getBoundingBox();
            float amount = profile.splash(ammo, Math.sqrt(bounds.distanceToSqr(at)));
            if (amount <= 0) continue;
            Vec3 from = at.subtract(flight.normalize().scale(.015));
            if (WorldShipRayClip.clip(level, from, bounds.getCenter(), sourceShip).miss()) hurtTarget(victim, amount);
        }
        boolean ap = isAP();
        level.sendParticles(ap ? SPARK.get() : EXPLOSIONBLAST.get(), at.x, at.y, at.z, ap ? 6 : 1, .08, .08, .08, .08);
        level.sendParticles(ap ? SHELLRACKEXPLODEPRACTICLEBLACKSMALL.get() : SHELLRACKEXPLODEPRACTICLEORANGESMALL.get(),
                at.x, at.y, at.z, 2, .10, .10, .10, .04);
        if (debris) level.sendParticles(SHELLRACKEXPLODEPRACTICLEGRAY.get(), at.x, at.y, at.z, 3, .12, .12, .12, .06);
    }

    private void hurtTarget(Entity target, float amount) {
        if (target.hurt(damageSources().thrown(this, null), amount) && ammo != CannonAmmo.APDS)
            target.setSecondsOnFire(ammo == CannonAmmo.API ? 1 : 2);
    }
}
