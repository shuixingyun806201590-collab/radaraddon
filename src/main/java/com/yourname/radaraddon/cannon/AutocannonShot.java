package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.combat.HitMarkerServer;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.sfx.hit.*;
import com.yourname.radaraddon.farshell.FarTargets;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import com.yourname.radaraddon.cannon.seat.CannonAudioPacket;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.List;
import java.util.UUID;
import rbasamoyai.createbigcannons.block_armor_properties.BlockArmorPropertiesHandler;

/** Transient server state. Profiles and ammo are immutable, shared by every round. */
public final class AutocannonShot {
    private final int id;
    private final CannonAmmo ammo;
    private final AircraftCannonProfile profile;
    private final long sourceShip;
    private final UUID owner;
    private UUID sourceMount;
    private final boolean tracer;
    private final CannonVtTargets vt;
    private boolean extended;
    private int bounces, pierced;
    private double penEnergy = -1;
    private BlockPos openedPlate;
    private HitSfxMaterial farFuse;
    private long targetShip;
    private long markedHull;
    private long firstAircraft, secondAircraft;
    private UUID victimId;
    private Vec3 previous, pos, flight, fusePoint, pendingEnd;
    private boolean waiting;
    private int initialLayers;
    private boolean removed, detonatedByProximity, wet;
    public int tickCount;

    AutocannonShot(int id, ServerLevel server, Vec3 muzzle, Vec3 velocity, long ship, UUID owner,
                    AircraftCannonProfile weapon, CannonAmmo type, boolean showTrail) {
        this.id=id;
        this.owner=owner;
        this.previous=pos=muzzle;
        flight=velocity;
        extended=velocity.y<-.5;
        sourceShip=ship;
        profile=weapon;
        ammo=type;
        tracer=showTrail;
        vt=type==CannonAmmo.VT && server!=null ? new CannonVtTargets(server,ship,muzzle,weapon.proximityRadius()) : null;
    }
    public int getId() { return id; }
    public Vec3 previous() { return previous; }
    public Vec3 position() { return pos; }
    public Vec3 getDeltaMovement() { return flight; }
    public boolean isRemoved() { return removed; }
    public boolean detonatedByProximity() { return detonatedByProximity; }
    public boolean fuseArmed() { return fusePoint != null; }
    public AircraftCannonProfile profile() { return profile; }
    public boolean tracer() { return tracer; }
    public CannonAmmo ammoType() { return ammo; }
    public int caliberMm() { return profile.caliberMm; }
    public double baseDamage() { return profile.direct(ammo, false); }
    public double armorMult() { return profile.penetration(ammo); }
    public double splashRadiusFull() { return profile.fullRadius(ammo); }
    public double splashRadiusOuter() { return profile.radius(ammo); }
    public double armingDistance() { return ammo == CannonAmmo.VT ? CannonVtFuse.MIN_DISTANCE : 0; }
    public int maxAge() { return extended ? CannonFlight.farTicks(profile) : profile.lifetime(); }

    void armAt(Vec3 relativePoint) { fusePoint=relativePoint; }

    void advance(CannonFlight.Space space,ServerLevel server,int bottom) {
        // maxAge bounds flight. A last-step hit still owes one delayed effect, never another sweep.
        if (fuseArmed()) {
            detonate(server);
            removed=true;
            return;
        }
        Vec3 next=pendingEnd;
        if (next==null) {
            previous=pos;
            ++tickCount;
            next=pos.add(flight);
            initialLayers=pierced;
        } else pendingEnd=null;
        int initialBounces = bounces;
        while (true) {
            int layers = pierced;
            if (!CannonFlight.walk(space,this,pos,next)) break;
            if (waiting) {
                pendingEnd=next;
                waiting=false;
                return;
            }
            if (pierced==layers) {
                removed = initialBounces == bounces && !fuseArmed();
                return;
            }
            // The storage cell is already open. Re-clip the unspent world segment from
            // the entry point, including oblique neighbours, entities and column boundaries.
            targetShip=0;
            if (pos.distanceToSqr(next)<1.e-12) break;
        }
        pos=next;
        flight=CannonFlight.velocity(profile,flight);
        removed=tickCount>=maxAge() || pos.y<bottom;
        if (!removed && tracer && pierced!=initialLayers && server!=null) {
            // The client may already have clipped at the first plate. One continuation
            // covers every opening this tick, using the same id and remaining lifetime.
            new CannonTracePacket(server.dimension().location(),profile,List.of(afterPlate()),
                    server.getGameTime()).broadcast(server);
        }
    }

    CannonTracePacket.Trace afterPlate() {
        return new CannonTracePacket.Trace(id,pos,flight,ammo,tracer,maxAge()-tickCount);
    }

    // Once the last allowed cell is open, an entity can still be hit across air.
    boolean canDamageCell() { return pierced<CannonImpact.MAX_PENETRATIONS && penEnergy!=0; }

    double blockBudget(double ironHealth) {
        return blockBudget(ironHealth,true);
    }

    double blockBudget(double ironHealth, boolean armored) {
        // Soft skins retain their old dose. Crossing into armour cannot refill a partly spent shot.
        if (penEnergy>=0 && profile!=AircraftCannonProfile.HMG_127) return penEnergy;
        double dose=profile==AircraftCannonProfile.HMG_127 && !armored ?
                Math.floor(profile.direct(ammo,false)) : profile.blockDamage(ammo,ironHealth);
        if (ammo!=CannonAmmo.APDS) return dose;
        penEnergy=penEnergy<0 ? dose : Math.min(penEnergy,dose);
        return penEnergy;
    }

    /** A negative cost means that the cell survived (or was protected). No retries. */
    boolean settled(Vec3 point, double cost) {
        boolean opened=cost>=0 && Double.isFinite(cost);
        if (ammo==CannonAmmo.APDS) {
            penEnergy=opened ? Math.max(0,penEnergy-cost) : 0;
            if (opened) {
                pos=point;
                pierced++;
            }
        }
        return opened;
    }

    boolean far(ServerLevel server, CannonFarSurface terrain, Vec3 start, Vec3 end) {
        if (bounces == 0) extended=true;
        var target=FarTargets.get(server,FarTargets.pick(server,start,end));
        double entry=target==null ? 1 : target.entry(start,end);
        var ground=terrain.first(start,end,entry);
        if (ground!=null && ground.pending()) {
            // Keep the untouched suffix. Never resweep a plate or advance gravity while stalled.
            pos=ground.fraction()==0 ? start : CannonFlight.boundary(start,end,ground.fraction(),4);
            waiting=true;
            return true;
        }
        HitSfxMaterial material;
        Vec3 normal;
        if (ground!=null) {
            pos=ground.point();
            material=ground.water() ? HitSfxMaterial.WATER : HitSfxMaterial.EARTH;
            normal=new Vec3(0,1,0);
        } else if (target!=null) {
            pos=start.lerp(end,entry);
            material=HitSfxMaterial.STEEL;
            normal=flight.normalize().scale(-1);
            FarTargets.hit(server,start,end,profile.direct(ammo,true));
        } else return false;

        // No block, explosion or entity queries for an estimated surface. Water ejecta
        // also mark this entry as terminal, unlike a loaded kinetic fluid crossing.
        feedback(server,pos,material==HitSfxMaterial.STEEL ? HitSfxKind.PENETRATE : HitSfxKind.SURFACE,
                material,normal,CannonImpact.burst(ammo,false,false),material==HitSfxMaterial.WATER);
        if (ammo==CannonAmmo.APHE) {
            farFuse=material;
            armAt(pos);
        }
        return true;
    }

    boolean sweep(ServerLevel server,Vec3 start,Vec3 end) {
        var result=CannonContact.first(server,start,end,sourceShip,this::target);
        WorldShipRayHit hit=result.block();
        Vec3 stop=result.point();
        Entity contact=result.entity();
        Vec3 burst=vt==null ? null : vt.first(server,this,start,stop);
        if (burst!=null) {
            pos=burst;
            detonatedByProximity=true;
            flyBy(server,start,burst);
            splash(server,burst,null,false);
            return true;
        }
        water(server,start,stop);
        flyBy(server,start,stop);
        if (contact==null && hit.miss()) return false;
        pos=stop;
        impact(server,hit,contact);
        return true;
    }

    void ignoreMount(UUID source) { sourceMount = source; }

    private boolean target(Entity e) {
        return (sourceMount == null || !sourceMount.equals(e.getUUID()))
                && CannonContact.target(e,owner,sourceShip,vt);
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

    private void feedback(ServerLevel level, Vec3 p, HitSfxKind kind, HitSfxMaterial material, Vec3 normal,
                          CannonImpact.Burst burst, boolean debris) {
        var source=ShipAnchorPoint.world(p.x,p.y,p.z);
        if (targetShip!=0) {
            Object ship=VsPhysics.loadedShipById(level,targetShip);
            Vec3 local=ship==null ? null : VsPhysics.pointToLocal(ship,p,false);
            if (local!=null) source=new ShipAnchorPoint(targetShip,local.x,local.y,local.z,p.x,p.y,p.z);
        }
        int domain = burst == CannonImpact.Burst.AIR || burst == CannonImpact.Burst.INTERNAL
                ? HitSfxRules.NONE : HitSfxService.vehicleDomain(level, targetShip, material);
        if (HitSfxRules.armor(domain) && kind == HitSfxKind.SURFACE)
            kind = debris ? HitSfxKind.PENETRATE : HitSfxKind.NONPEN;
        new CannonHitPacket(level.dimension().location(),id,profile,ammo,sourceShip,source,kind,material,
                flight.normalize(),normal,burst,tracer,debris,domain).broadcast(level);
    }

    private static LevelChunk loaded(ServerLevel level, BlockPos cell) {
        return level.getChunkSource().getChunkNow(cell.getX() >> 4, cell.getZ() >> 4);
    }

    private void water(ServerLevel level, Vec3 start, Vec3 end) {
        if (wet || ammo != CannonAmmo.APDS && ammo != CannonAmmo.API) return;
        var hit = WorldShipRayClip.clipFluid(level,start,end);
        if (hit == null) return;
        LevelChunk chunk = loaded(level, hit.getBlockPos());
        if (chunk == null || !chunk.getFluidState(hit.getBlockPos()).is(net.minecraft.tags.FluidTags.WATER)) return;
        wet = true;
        Vec3 at = hit.getLocation();
        feedback(level,at,HitSfxKind.SURFACE,HitSfxMaterial.WATER,new Vec3(0,1,0),CannonImpact.Burst.NONE,false);
    }

    private void impact(ServerLevel level, WorldShipRayHit hit, Entity direct) {
        BlockPos pos = direct == null ? hit.blockPos() : null;
        targetShip = pos == null ? 0 : hit.shipId();
        if (targetShip > 0 && com.yourname.radaraddon.eventplatform.EventPlatform.protectedHull(level,targetShip,sourceShip,owner)) return;
        Object ship = targetShip == 0 ? null : VsPhysics.loadedShipById(level, targetShip);
        if (targetShip != 0 && ship == null) return;
        Vec3 at = position();
        boolean metal=direct instanceof LivingEntity victim ? victim.getArmorValue()>0
                : direct!=null && direct.isVehicle();
        HitSfxMaterial material=metal ? HitSfxMaterial.STEEL : HitSfxMaterial.EARTH;
        boolean debris = false;
        Vec3 normal = flight.normalize().scale(-1);
        if (pos != null) {
            if (!(VsPhysics.shipLevel(level, ship) instanceof ServerLevel storage)
                    || !VsPhysics.isLiveLevel(storage)) return;
            LevelChunk chunk = loaded(storage, pos);
            if (chunk == null || VsPhysics.shipId(VsPhysics.shipAt(storage, pos)) != targetShip) return;
            var state = chunk.getBlockState(pos);
            // Immediate contact does not post the queued hull damage event.
            if (targetShip>0 && targetShip!=sourceShip && markedHull!=targetShip && !state.isAir()
                    && owner!=null && level.getServer().getPlayerList().getPlayer(owner)!=null) {
                markedHull=targetShip;
                HitMarkerServer.vehicle(level,owner,sourceShip,targetShip,false);
            }
            material = HitSfxProbe.material(state);
            var key = ForgeRegistries.BLOCKS.getKey(state.getBlock());
            boolean armored = material == HitSfxMaterial.STEEL || (key != null &&
                    AircraftCannonRules.armoredCore(key.getNamespace(), key.getPath()));
            if (armored) material = HitSfxMaterial.STEEL;
            Vec3 local = ship == null ? at : VsPhysics.pointToLocal(ship,at,false);
            Vec3 face = local == null ? null : HitSfxService.faceNormal(storage,local,pos,ship==null ? flight : VsPhysics.directionToLocal(ship,flight,false));
            if (face != null) normal = ship == null ? face : VsPhysics.directionToWorld(ship,face,false);
            if (normal == null || normal.lengthSqr() < 1e-12) normal = flight.normalize().scale(-1);
            else normal = normal.normalize();
            if (flight.dot(normal) > 0) normal = normal.scale(-1);
            boolean airborneTarget = targetShip > 0 && targetShip != sourceShip && !state.isAir()
                    && CraftSessions.tracksDamage(level, targetShip);
            // One round can cross three plates. Only the first contact with each hull debits its structure.
            if (airborneTarget && targetShip != firstAircraft && targetShip != secondAircraft) {
                if (firstAircraft == 0) firstAircraft = targetShip;
                else secondAircraft = targetShip;
                CraftSessions.cannonDamage(level, targetShip, sourceShip, owner, profile.id, profile.airframeDamage(ammo));
            }
            if (canDamageCell()) {
                if (!airborneTarget && ricochet(level, storage, state, pos, material, normal)) return;
                double budget=blockBudget(WeaponDestructionService.cannonIronHealth(storage,pos),armored);
                debris=settled(at,WeaponDestructionService.cannonPenetrate(storage,pos,budget,
                        profile==AircraftCannonProfile.SINGLE_57 && ammo==CannonAmmo.APDS,sourceShip,owner));
            }
        }
        var kind = CannonImpact.contact(ammo, material, debris || direct != null && ammo == CannonAmmo.APHE,
                flight.normalize().dot(normal));
        feedback(level,at,kind,material,normal,CannonImpact.burst(ammo,false,false),debris);
        if (ammo == CannonAmmo.APHE) {
            // An intact or protected plate stops the shell. Only a confirmed opening admits it.
            boolean penetration = debris || direct != null;
            if (debris) openedPlate=pos.immutable();
            victimId = direct == null ? null : direct.getUUID();
            if (direct != null) hurtTarget(direct, profile.direct(ammo, material == HitSfxMaterial.STEEL), at);
            Vec3 inside = at.add(flight.normalize().scale(penetration ? 1.08 : -.04));
            if (direct != null) {
                Vec3 c = direct.getBoundingBox().getCenter();
                inside = at.lerp(c, Math.min(1, 1.08 / Math.max(.01, c.distanceTo(at))));
                armAt(inside.subtract(direct.position()));
            } else {
                armAt(ship == null ? inside : VsPhysics.pointToLocal(ship, inside, false));
            }
            return;
        }
        if (direct != null) hurtTarget(direct, profile.direct(ammo, material == HitSfxMaterial.STEEL)
                + profile.splash(ammo, 0), at);
        splash(level, at, direct, debris);
    }

    // Decide against the intact storage cell before any destruction, damage or delayed fuse.
    private boolean ricochet(ServerLevel level, ServerLevel storage, BlockState state, BlockPos cell,
                             HitSfxMaterial material, Vec3 normal) {
        if (!canBounce() || material == HitSfxMaterial.WATER || state.isAir()) return false;
        double speed = flight.length(), incidence = -flight.dot(normal) / speed;
        if (incidence > CannonImpact.deflection(ammo)) return false;
        var armor = BlockArmorPropertiesHandler.getProperties(state);
        double chance = CannonImpact.bounceChance(profile, ammo, speed, incidence,
                armor.hardness(storage,state,cell,true), armor.toughness(storage,state,cell,true));
        if (chance <= 0) return false;
        var random = level.random;
        Vec3 reflected = CannonImpact.rebound(flight, normal, chance, random.nextDouble(),
                .45 + .20 * random.nextDouble(), 2 * random.nextDouble() - 1);
        if (reflected == null) return false;
        feedback(level,pos,HitSfxKind.RICOCHET,material,normal,CannonImpact.Burst.NONE,false);
        var trace = continueAfterBounce(pos, normal, reflected);
        new CannonTracePacket(level.dimension().location(), profile, List.of(trace),
                level.getGameTime()).broadcast(level);
        return true;
    }

    boolean canBounce() {
        return bounces < CannonImpact.MAX_BOUNCES && tickCount < maxAge() && CannonImpact.deflection(ammo) > 0;
    }

    CannonTracePacket.Trace continueAfterBounce(Vec3 at, Vec3 normal, Vec3 reflected) {
        bounces++;
        targetShip = 0;
        previous = pos = at.add(normal.scale(.05));
        flight = reflected;
        return new CannonTracePacket.Trace(id, pos, flight, ammo, tracer, maxAge() - tickCount);
    }

    /** Executed on the *next* server tick, in the original target's moving frame. */
    private void detonate(ServerLevel level) {
        if (!VsPhysics.isLiveLevel(level)) return;
        if (farFuse!=null) {
            feedback(level,pos,HitSfxKind.SURFACE,farFuse,Vec3.ZERO,CannonImpact.Burst.INTERNAL,false);
            return;
        }
        Vec3 at = fusePoint;
        Object ship = null;
        if (victimId != null) {
            Entity victim = level.getEntity(victimId);
            if (victim == null || victim.level() != level) return;
            at = victim.position().add(fusePoint);
        } else if (targetShip != 0) {
            if (com.yourname.radaraddon.eventplatform.EventPlatform.protectedHull(level,targetShip,sourceShip,owner)) return;
            ship = VsPhysics.loadedShipById(level, targetShip);
            if (ship == null) return;
            at = VsPhysics.pointToWorld(ship, fusePoint, false);
        }
        if (at == null || loaded(level, BlockPos.containing(at)) == null) return;
        pos=at;
        boolean debris = false;
        if (openedPlate != null) {
            // The far side of the perforated plate is a storage cell, not a world-coordinate guess.
            BlockPos cell = BlockPos.containing(fusePoint);
            if (VsPhysics.shipLevel(level, ship) instanceof ServerLevel storage && VsPhysics.isLiveLevel(storage)) {
                LevelChunk chunk = loaded(storage, cell);
                if (chunk != null && !cell.equals(openedPlate) && !chunk.getBlockState(cell).isAir()
                        && VsPhysics.shipId(VsPhysics.shipAt(storage, cell)) == targetShip) {
                    var back=chunk.getBlockState(cell);
                    var key=ForgeRegistries.BLOCKS.getKey(back.getBlock());
                    boolean armored=HitSfxProbe.material(back)==HitSfxMaterial.STEEL || key!=null &&
                            AircraftCannonRules.armoredCore(key.getNamespace(),key.getPath());
                    double budget=blockBudget(WeaponDestructionService.cannonIronHealth(storage,cell),armored);
                    debris=WeaponDestructionService.cannonPenetrate(storage,cell,budget,false,sourceShip,owner)>=0;
                }
            }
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
            Vec3 center = bounds.getCenter();
            if (WorldShipRayClip.loadedColumns(level, from, center)
                    && WorldShipRayClip.clip(level, from, center, sourceShip).miss()) hurtTarget(victim, amount, null);
        }
        if (detonatedByProximity || fuseArmed())
            feedback(level,at,HitSfxKind.SURFACE,HitSfxMaterial.STEEL,Vec3.ZERO,
                    CannonImpact.burst(ammo,fuseArmed(),detonatedByProximity),debris);
    }

    private void hurtTarget(Entity target, float amount, Vec3 contact) {
        Entity shooter = owner == null || !(target.level() instanceof ServerLevel level) ? null : level.getEntity(owner);
        var damage = target.damageSources().thrown(null,shooter);
        if (contact != null) HitMarkerServer.directImpact(target, damage, contact);
        if (target.hurt(damage, amount) && (ammo == CannonAmmo.HEI || ammo == CannonAmmo.API))
            target.setSecondsOnFire(ammo == CannonAmmo.API ? 1 : 2);
    }
}
