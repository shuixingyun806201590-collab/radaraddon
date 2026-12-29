package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.sfx.hit.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import com.yourname.radaraddon.cannon.seat.CannonAudioPacket;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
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
public final class AutocannonShellEntity extends AbstractArrow implements IEntityAdditionalSpawnData {
    private CannonAmmo ammo = CannonAmmo.HEI;
    private AircraftCannonProfile profile = AircraftCannonProfile.SINGLE_20;
    private boolean tracer, wet;
    private long sourceShip, targetShip;
    private Vec3 fusePoint;
    private Entity victim;
    private boolean penetration;
    private CannonVtTargets vt;
    private boolean detonatedByProximity;
    public boolean detonatedByProximity() { return detonatedByProximity; }
    public boolean fuseArmed() { return fusePoint != null; }
    // The standard entity velocity packet saturates each component at 3.9 blocks/tick.
    private Vec3 flight = Vec3.ZERO;

    public AutocannonShellEntity(EntityType<? extends AutocannonShellEntity> type, Level world) {
        super(type, world);
        setNoGravity(true);
        setNoPhysics(true);
        pickup = Pickup.DISALLOWED;
    }

    void launch(Vec3 muzzle, Vec3 velocity, long ship, AircraftCannonProfile weapon, CannonAmmo type, boolean showTrail) {
        if (!weapon.accepts(type)) throw new IllegalArgumentException("Unsupported cannon payload");
        setPos(muzzle);
        xo = xOld = muzzle.x;
        yo = yOld = muzzle.y;
        zo = zOld = muzzle.z;
        setDeltaMovement(velocity);
        flight = velocity;
        sourceShip = ship;
        profile = weapon;
        ammo = type;
        setBaseDamage(weapon.direct(type, false));
        tracer = showTrail;
        if (type == CannonAmmo.VT && level() instanceof ServerLevel server)
            vt = new CannonVtTargets(server, ship, muzzle, weapon.proximityRadius());
    }

    public boolean tracer() { return tracer; }
    public boolean large() { return profile.large(); }
    public boolean isAP() { return ammo != CannonAmmo.HEI && ammo != CannonAmmo.VT; }
    public CannonAmmo ammoType() { return ammo; }
    // The profile and payload are immutable wire keys. Both sides derive identical scalar
    // parameters without per-tick synched fields or duplicated projectile classes.
    public int caliberMm() { return profile.caliberMm; }
    public double baseDamage() { return profile.direct(ammo, false); }
    public double armorMult() { return profile.penetration(ammo); }
    public double splashRadiusFull() { return profile.fullRadius(ammo); }
    public double splashRadiusOuter() { return profile.radius(ammo); }
    public double armingDistance() { return ammo == CannonAmmo.VT ? CannonVtFuse.MIN_DISTANCE : 0; }
    public int maxAge() { return profile.lifetime(); }

    @Override protected ItemStack getPickupItem() { return ItemStack.EMPTY; }
    @Override public void playerTouch(net.minecraft.world.entity.player.Player player) {}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    @Override public void writeSpawnData(FriendlyByteBuf out) {
        out.writeDouble(flight.x).writeDouble(flight.y).writeDouble(flight.z).writeLong(sourceShip);
        out.writeEnum(profile);
        out.writeByte(ammo.code);
        out.writeBoolean(tracer);
        out.writeVarInt(tickCount);
    }
    @Override public void readSpawnData(FriendlyByteBuf in) {
        launch(position(), new Vec3(in.readDouble(), in.readDouble(), in.readDouble()), in.readLong(), in.readEnum(AircraftCannonProfile.class), CannonAmmo.decode(in.readUnsignedByte()), in.readBoolean());
        tickCount = Math.max(0, Math.min(maxAge(), in.readVarInt()));
    }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 160 * 160; }

    boolean retireExpired() {
        if (tickCount < maxAge()) return false;
        discard();
        return true;
    }

    @Override public void tick() {
        // Only one integration and collision pass. AbstractArrow.tick would also march a
        // vanilla arrow and embed it in the carrier before the VS-aware sweep below.
        if (tickCount > maxAge() || !VsPhysics.isLiveLevel(level())) { discard(); return; }
        baseTick();
        if (isRemoved()) return;
        if (fuseArmed() && level() instanceof ServerLevel server) {
            detonate(server);
            discard();
            return;
        }
        Vec3 start = position(), end = start.add(flight);
        if (!WorldShipRayClip.loadedColumns(level(), start, end)) {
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
            Vec3 burst = vt == null ? null : vt.first(server, this, start, stop);
            if (burst != null) {
                detonatedByProximity = true;
                setPos(burst);
                flyBy(server, start, burst);
                splash(server, burst, null, false);
                discard();
                return;
            }
            water(server,start,stop);
            flyBy(server, start, stop);
            if (profile.large() && !profile.rapid() && tracer && (tickCount & 3) == 0)
                server.sendParticles(ROCKETMISSILETRAIL_3.get(), stop.x, stop.y, stop.z, 1, 0, 0, 0, .005);
            setPos(stop);
            if (contact != null || !hit.miss()) {
                impact(server, hit, contact == null ? null : contact.getEntity());
                if (!fuseArmed()) discard();
                else if (tickCount >= maxAge()) { detonate(server); discard(); }
                return;
            }
        } else {
            if (tracer) {
                var clip = level().clip(new net.minecraft.world.level.ClipContext(start, end,
                        net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, this));
                if (clip.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                    setPos(clip.getLocation());
                    flight = Vec3.ZERO;
                    discard();
                    return;
                }
            }
            setPos(end);
        }
        flight = flight.scale(profile.sliding() ? .9992 : profile == AircraftCannonProfile.SINGLE_30 ? .9988 : .998).add(0, -.003, 0);
        setDeltaMovement(flight);
        retireExpired();
    }

    private boolean target(Entity e) {
        if (!e.isPickable() || !e.isAlive() || e.isSpectator()) return false;
        if (vt != null) return !vt.protectedTarget(e);
        return sourceShip == 0 || !e.isPassenger() || VsPhysics.shipId(VsPhysics.seatedShip(e)) != sourceShip;
    }

    private void flyBy(ServerLevel level, Vec3 start, Vec3 end) {
        if (tickCount <= 0) return;
        Vec3 segment = end.subtract(start);
        double len2 = segment.lengthSqr();
        if (len2 < 1e-8) return;
        for (var p : level.players()) {
            if (p.isSpectator() || sourceShip != 0 && VsPhysics.shipId(VsPhysics.seatedShip(p)) == sourceShip) continue;
            Vec3 ear = VsPhysics.viewerPosition(p).add(0, p.getEyeHeight(), 0);
            if (ear.distanceToSqr(start) > 4096) continue;
            double distance = HitSfxRules.passDistance(ear.x, ear.y, ear.z, start.x, start.y, start.z, end.x, end.y, end.z);
            if (distance < 0 || distance > HitSfxRules.maxRange(HitSfxKind.FLYBY_SUPER,CannonImpact.caliber(caliberMm()))) continue;
            Vec3 near = start.add(segment.scale(ear.subtract(start).dot(segment) / len2));
            int cue = HitSfxRules.flybyKind(flight.length()) == HitSfxKind.FLYBY_SUPER
                    ? CannonAudioPacket.PASS_SUPER : CannonAudioPacket.PASS_SUB;
            new CannonAudioPacket(level.dimension().location(), getId(), profile, cue,
                    ShipAnchorPoint.world(near.x, near.y, near.z)).sendTo(p);
        }
    }

    private void report(ServerLevel level, Vec3 p, int cue) {
        var source = ShipAnchorPoint.world(p.x,p.y,p.z);
        if (targetShip != 0) {
            Object ship = VsPhysics.loadedShipById(level, targetShip);
            Vec3 local = ship == null ? null : VsPhysics.pointToLocal(ship,p,false);
            if (local != null) source = new ShipAnchorPoint(targetShip,local.x,local.y,local.z,p.x,p.y,p.z);
        }
        new CannonAudioPacket(level.dimension().location(), getId(), profile, cue, source).broadcast(level);
    }

    private void water(ServerLevel level, Vec3 start, Vec3 end) {
        if (wet || ammo != CannonAmmo.APDS && ammo != CannonAmmo.API) return;
        var hit = WorldShipRayClip.clipFluid(level,start,end);
        if (hit == null || !level.getFluidState(hit.getBlockPos()).is(net.minecraft.tags.FluidTags.WATER)) return;
        wet = true;
        Vec3 at = hit.getLocation();
        report(level,at,CannonImpact.cue(HitSfxKind.SURFACE,HitSfxMaterial.WATER));
        CannonImpactFx.contact(level,at,flight,new Vec3(0,1,0),ammo,HitSfxMaterial.WATER,HitSfxKind.SURFACE,false);
    }

    private void impact(ServerLevel level, WorldShipRayHit hit, Entity direct) {
        BlockPos pos = direct == null ? hit.blockPos() : null;
        targetShip = pos == null ? 0 : hit.shipId();
        Object ship = targetShip == 0 ? null : VsPhysics.loadedShipById(level, targetShip);
        if (targetShip != 0 && ship == null) return;
        Vec3 at = position();
        HitSfxMaterial material = direct instanceof LivingEntity victim && victim.getArmorValue() > 0
                ? HitSfxMaterial.STEEL : HitSfxMaterial.EARTH;
        boolean debris = false;
        Vec3 normal = flight.normalize().scale(-1);
        if (pos != null) {
            if (!(VsPhysics.shipLevel(level, ship) instanceof ServerLevel storage)
                    || !VsPhysics.isLiveLevel(storage) || !storage.hasChunkAt(pos)
                    || VsPhysics.shipId(VsPhysics.shipAt(storage, pos)) != targetShip) return;
            var state = storage.getBlockState(pos);
            material = HitSfxProbe.material(state);
            var key = ForgeRegistries.BLOCKS.getKey(state.getBlock());
            boolean armored = material == HitSfxMaterial.STEEL || (key != null &&
                    AircraftCannonRules.armoredCore(key.getNamespace(), key.getPath()));
            if (armored) material = HitSfxMaterial.STEEL;
            Vec3 local = ship == null ? at : VsPhysics.pointToLocal(ship,at,false);
            Vec3 face = local == null ? null : HitSfxService.faceNormal(storage,local,pos,flight);
            if (face != null) normal = ship == null ? face : VsPhysics.directionToWorld(ship,face,false);
            if (normal == null) normal = flight.normalize().scale(-1);
            debris = WeaponDestructionService.damageCell(storage, pos, profile.direct(ammo, armored), true);
        }
        var kind = CannonImpact.contact(ammo, material, debris || direct != null && ammo == CannonAmmo.APHE,
                flight.normalize().dot(normal));
        report(level, at, CannonImpact.cue(kind,material));
        CannonImpactFx.contact(level,at,flight,normal,ammo,material,kind,profile.rapid() && !tracer);
        if (ammo == CannonAmmo.API && kind != HitSfxKind.RICOCHET &&
                (material == HitSfxMaterial.WOOD || material == HitSfxMaterial.STEEL || direct != null))
            report(level,at,CannonAudioPacket.IGNITE);
        if (ammo == CannonAmmo.APHE) {
            // An intact or protected plate stops the shell. Only a confirmed opening admits it.
            penetration = debris || direct != null;
            victim = direct;
            if (direct != null) hurtTarget(direct, profile.direct(ammo, material == HitSfxMaterial.STEEL));
            Vec3 inside = at.add(flight.normalize().scale(penetration ? 1.08 : -.04));
            if (direct != null) {
                Vec3 c = direct.getBoundingBox().getCenter();
                inside = at.lerp(c, Math.min(1, 1.08 / Math.max(.01, c.distanceTo(at))));
                fusePoint = inside.subtract(direct.position());
            } else {
                fusePoint = ship == null ? inside : VsPhysics.pointToLocal(ship, inside, false);
            }
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (direct != null) hurtTarget(direct, profile.direct(ammo, material == HitSfxMaterial.STEEL)
                + profile.splash(ammo, 0));
        splash(level, at, direct, debris);
    }

    /** Executed on the *next* server tick, in the original target's moving frame. */
    private void detonate(ServerLevel level) {
        if (!VsPhysics.isLiveLevel(level)) return;
        Vec3 at = fusePoint;
        Object ship = null;
        if (victim != null) {
            if (victim.level() != level) return;
            at = victim.position().add(fusePoint);
        } else if (targetShip != 0) {
            ship = VsPhysics.loadedShipById(level, targetShip);
            if (ship == null) return;
            at = VsPhysics.pointToWorld(ship, fusePoint, false);
        }
        if (at == null || !level.hasChunkAt(BlockPos.containing(at))) return;
        setPos(at);
        boolean debris = false;
        if (penetration && victim == null) {
            // The far side of the perforated plate is a storage cell, not a world-coordinate guess.
            BlockPos cell = BlockPos.containing(fusePoint);
            if (VsPhysics.shipLevel(level, ship) instanceof ServerLevel storage
                    && VsPhysics.isLiveLevel(storage) && storage.hasChunkAt(cell)
                    && !storage.getBlockState(cell).isAir()
                    && VsPhysics.shipId(VsPhysics.shipAt(storage, cell)) == targetShip)
                debris = WeaponDestructionService.damageCell(storage, cell, profile.direct(ammo, true), true);
        }
        splash(level, at, null, debris);
    }

    private void splash(ServerLevel level, Vec3 at, Entity direct, boolean debris) {
        // Contact keeps the conventional HE envelope. A VT burst uses its own two splash radii.
        CannonAmmo payload = ammo == CannonAmmo.VT && !detonatedByProximity ? CannonAmmo.HEI : ammo;
        double radius = profile.radius(payload);
        if (radius > 0) for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(detonatedByProximity ? radius + 1e-6 : radius))) {
            if (victim == direct || !target(victim)) continue;
            var bounds = victim.getBoundingBox();
            double distance = Math.sqrt(bounds.distanceToSqr(at));
            // World-coordinate rounding at a tangential hit must not drop the triggering target.
            if (detonatedByProximity && distance <= radius + 1e-6) distance = Math.min(distance, radius);
            float amount = profile.splash(payload, distance);
            if (ammo == CannonAmmo.VT && payload != ammo) amount *= (float)CannonAmmo.VT.damage;
            if (amount <= 0) continue;
            Vec3 from = at.subtract(flight.normalize().scale(.015));
            if (WorldShipRayClip.clip(level, from, bounds.getCenter(), sourceShip).miss()) hurtTarget(victim, amount);
        }
        if (profile.rapid() && !tracer && !debris) return;
        var burst = CannonImpact.burst(ammo, fuseArmed(), detonatedByProximity);
        if (burst == CannonImpact.Burst.NONE) return;
        if (burst == CannonImpact.Burst.INTERNAL) {
            report(level, at, CannonAudioPacket.INTERNAL);
            CannonImpactFx.internal(level,at);
            return;
        }
        if (burst == CannonImpact.Burst.AIR) {
            report(level, at, CannonAudioPacket.AIRBURST);
            Vec3 axis = flight.normalize();
            Vec3 right = axis.cross(Math.abs(axis.y) < .98 ? new Vec3(0,1,0) : new Vec3(1,0,0)).normalize();
            new CannonFxPacket(profile, true, ShipAnchorPoint.world(at.x,at.y,at.z), axis, right, Vec3.ZERO, sourceShip).broadcast(level);
            level.sendParticles(NEWSMOKE_2.get(), at.x, at.y, at.z, 2, .18, .14, .16, .04);
            level.sendParticles(SHELLRACKEXPLODEPRACTICLEBLACKSMALL.get(),at.x,at.y,at.z,2,.08,.12,.08,.05);
            level.sendParticles(SHELLRACKEXPLODEPRACTICLEORANGESMALL.get(),at.x+.13,at.y+.08,at.z-.14,1,.04,.06,.05,.03);
            return;
        }
        report(level, at, CannonAudioPacket.BLAST);
        level.sendParticles(EXPLOSIONBLAST.get(),at.x,at.y,at.z,1,.08,.08,.08,.08);
        level.sendParticles(SHELLRACKEXPLODEPRACTICLEORANGESMALL.get(),at.x,at.y,at.z,2,.10,.10,.10,.04);
        if (debris) level.sendParticles(SHELLRACKEXPLODEPRACTICLEGRAY.get(), at.x, at.y, at.z, 3, .12, .12, .12, .06);
    }

    private void hurtTarget(Entity target, float amount) {
        if (target.hurt(damageSources().thrown(this, null), amount) && (ammo == CannonAmmo.HEI || ammo == CannonAmmo.API))
            target.setSecondsOnFire(ammo == CannonAmmo.API ? 1 : 2);
    }
}
