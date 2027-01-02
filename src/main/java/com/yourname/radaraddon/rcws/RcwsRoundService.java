package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.network.RcwsImpactPacket;
import com.yourname.radaraddon.cannon.DualCannonFx;
import com.yourname.radaraddon.sfx.hit.HitSfxMaterial;
import com.yourname.radaraddon.destruction.LegacyBlastShield;
import com.yourname.radaraddon.sfx.hit.HitSfxEvent;
import com.yourname.radaraddon.sfx.hit.HitSfxCaliber;
import com.yourname.radaraddon.network.RcwsNetwork;
import com.yourname.radaraddon.network.RcwsShotPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.vs2.WorldShipRayKind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import com.yourname.radaraddon.RadarAddonMod;

/**
 * Per-dimension in-flight rounds. Cap 512 refuses a new shot; it never deletes a flying round.
 * Machine guns and short grenade rounds: the pod / heavy cannon fires real CBC rounds ({@link GunPodCbc}).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class RcwsRoundService {

    public static final int CAP = RcwsRoundBook.CAP;
    private static final AtomicInteger NEXT_ID = new AtomicInteger(1);

    private RcwsRoundService() {}

    public static int count(String dim) {
        return RcwsRoundBook.count(dim);
    }

    public static boolean canAccept(String dim) {
        return RcwsRoundBook.canAccept(dim);
    }

    public static boolean canAccept(ServerLevel level) {
        return level != null && canAccept(dimOf(level));
    }

    public static boolean occupy(String dim, RcwsRound round) {
        return RcwsRoundBook.occupy(dim, round);
    }

    public static void unload(String dim) {
        RcwsRoundBook.unload(dim);
    }

    public static void clearAll() {
        RcwsRoundBook.clearAll();
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) unload(dimOf(level));
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        clearAll();
    }

    public static boolean launch(ServerLevel level, Vec3 from, Vec3 look, boolean mg, boolean prox,
                                 long ownShip, UUID owner) {
        return launch(level, from, look, mg, prox, ownShip, owner, 0L);
    }

    public static boolean launch(ServerLevel level, Vec3 from, Vec3 look, boolean mg, boolean prox,
                                 long ownShip, UUID owner, long stationKey) {
        return launch(level,from,look,mg,prox,ownShip,owner,new RcwsStationKey(null,stationKey));
    }

    public static boolean launch(ServerLevel level, Vec3 from, Vec3 look, boolean mg, boolean prox,
                                 long ownShip, UUID owner, RcwsStationKey stationKey) {
        if(stationKey==null)return false;
        if (level == null || from == null || look == null || look.lengthSqr() < 1.0E-8) return false;
        if (Math.abs(from.x) > 8.0E6 || Math.abs(from.z) > 8.0E6) return false;
        String dim = dimOf(level);
        if (!canAccept(dim)) return false;
        RcwsBallistics.Spec spec = mg ? RcwsBallistics.MG : RcwsBallistics.CANNON;
        Vec3 dir = look.normalize();
        RcwsBallistics.Vec3d pos = v(from.add(dir.scale(0.45)));
        RcwsBallistics.Vec3d vel = v(dir.scale(spec.speedMps()));
        int id = NEXT_ID.getAndIncrement();
        RcwsRound round = new RcwsRound(id, mg ? RcwsRound.MG : RcwsRound.CANNON, dim, pos, vel,
                prox && !mg, ownShip, owner, stationKey);
        if (!occupy(dim, round)) return false;
        round.learnShot = com.yourname.radaraddon.deadlystrike.DsShotReceipts.admitted(
                level, ownShip, 0, round.receiptId, mg ? "rcws-mg" : "rcws-cannon");
        try {
        if (mg) {
            level.playSound(null, from.x, from.y, from.z,
                    com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds.NEW_MACHINEGUN_FIRE.get(),
                    SoundSource.BLOCKS, 1.4F, 1.0F);
        } else {
            RcwsFireFx.cannonMuzzle(level, from, dir);
            level.playSound(null, from.x, from.y, from.z,
                    com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds.NEW_AUTOCANNON_FIRE.get(),
                    SoundSource.BLOCKS, 2.0F, 1.0F);
        }
        sendShot(level, round, from, dir);
        } catch (RuntimeException effectFailure) {
            RadarAddonMod.LOGGER.warn("RCWS admitted round {} presentation failed: {}", round.id, effectFailure.toString());
        }
        return true;
    }

    public static boolean launchDual(ServerLevel level, BlockPos source, Vec3 localTip, Vec3 tip, Vec3 dir, Vec3 right,
                                     Vec3 inherited, long ship, boolean grenade) {
        return launchTurret(level, source, localTip, tip, dir, right, inherited, ship,
                grenade ? RcwsRound.DUAL_GL : RcwsRound.DUAL_MG);
    }

    static boolean launchTurret(ServerLevel level, BlockPos source, Vec3 localTip, Vec3 tip, Vec3 dir, Vec3 right,
                                Vec3 inherited, long ship, byte weapon) {
        if (!Double.isFinite(tip.lengthSqr()) || Math.abs(tip.x) > 8e6 || Math.abs(tip.z) > 8e6) return false;
        boolean grenade = RcwsRound.grenade(weapon);
        Vec3 velocity = dir.scale(RcwsRound.spec(weapon).speedMps()).add(inherited == null ? Vec3.ZERO : inherited);
        if (!Double.isFinite(velocity.lengthSqr())) return false;
        String dim = dimOf(level);
        RcwsRound round = new RcwsRound(NEXT_ID.getAndIncrement(), weapon, dim, v(tip), v(velocity),
                false, ship, null, source.asLong());
        if (!occupy(dim, round)) return false;
        try {
            near(level, tip, new RcwsShotPacket(round.id, weapon, tip, (float)velocity.x, (float)velocity.y,
                    (float)velocity.z, level.getGameTime(), source.asLong()));
            DualCannonFx.fire(level, round.id, grenade, localTip, tip, dir, right, velocity, inherited, ship);
        } catch (RuntimeException ex) {
            RadarAddonMod.LOGGER.warn("Round {} presentation failed", round.id, ex);
        }
        return true;
    }

    private static void dualImpact(ServerLevel level, RcwsRound round, Vec3 at, WorldShipRayHit hit, HitSfxMaterial material) {
        boolean gl = RcwsRound.grenade(round.weapon);
        sendImpact(level, round, at, gl ? RcwsImpactPacket.DUAL_GL : RcwsImpactPacket.DUAL_MG);
        DualCannonFx.impact(level, round.id, gl, round.ownShip, at, mc(round.velMps), hit, material);
        if (!gl) return;
        double radius = 3.5;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
                e -> e.isAlive() && !e.isSpectator())) {
            double d = target.getBoundingBox().getCenter().distanceTo(at);
            if (d >= radius) continue;
            float damage = (float) LegacyBlastShield.scale(12 * (1 - d / radius), LegacyBlastShield.seen(level, at, target));
            if (damage > 0) target.hurt(level.damageSources().explosion(null, null), damage);
        }
    }

    public static void tick(MinecraftServer server) {
        if (server == null) return;
        long t0 = System.nanoTime();
        int live = 0;
        for (ServerLevel level : server.getAllLevels()) {
            live += RcwsRoundBook.count(dimOf(level));
            tickDim(level);
        }
        if (live > 0) RcwsPerf.sample("server.roundTick", System.nanoTime() - t0, System.nanoTime(), RadarAddonMod.LOGGER::info);
    }

    private static void tickDim(ServerLevel level) {
        String dim = dimOf(level);
        List<RcwsRound> all = RcwsRoundBook.list(dim);
        if (all.isEmpty()) return;
        if (all.size() > RcwsRoundBook.TICK && (level.getGameTime() % 100L) == 0L) {
            RadarAddonMod.LOGGER.info("[radaraddon] rcws deferred {} rounds in {}",
                    all.size() - RcwsRoundBook.TICK, dim);
        }
        List<RcwsRound> batch = RcwsRoundBook.take(dim, RcwsRoundBook.TICK);
        List<RcwsRoundSim.Seg> segs = new ArrayList<>(batch.size());
        for (RcwsRound round : batch) {
            RcwsRoundSim.Seg seg = prepare(level, round);
            if (seg == null) {
                RcwsRoundBook.remove(dim, round);
                continue;
            }
            segs.add(seg);
        }
        Map<RcwsStationKey, List<LivingEntity>> living = new HashMap<>();
        for (var e : RcwsRoundSim.stationBoxes(segs, 1.0).entrySet()) {
            RcwsBallistics.Aabb b = e.getValue();
            AABB box = new AABB(b.min().x(), b.min().y(), b.min().z(), b.max().x(), b.max().y(), b.max().z());
            living.put(e.getKey(), level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive));
        }
        for (RcwsRoundSim.Seg seg : segs) {
            List<LivingEntity> bodies = living.getOrDefault(seg.round().sourceKey, List.of());
            if (!finish(level, seg, bodies)) {
                RcwsRoundBook.remove(dim, seg.round());
            }
        }
    }

    private static RcwsRoundSim.Seg prepare(ServerLevel level, RcwsRound round) {
        RcwsBallistics.Spec spec = round.spec();
        round.age++;
        if (round.age > spec.lifeTicks()) {
            sendImpact(level, round, mc(round.pos), RcwsImpactPacket.EXPIRE);
            return null;
        }
        if (Math.abs(round.pos.x()) > 8.0E6 || Math.abs(round.pos.z()) > 8.0E6) {
            sendImpact(level, round, mc(round.pos), RcwsImpactPacket.EXPIRE);
            return null;
        }
        RcwsBallistics.Step st = RcwsBallistics.advance(round.pos, round.velMps, spec, round.traveled);
        RcwsBallistics.Vec3d p0 = round.pos;
        RcwsBallistics.Vec3d p1 = st.pos();
        RcwsRoundSim.Chunks chunks = (x, z) -> level.hasChunkAt(new BlockPos(x, 0, z));
        if (!RcwsRoundSim.chunksReady(p0, p1, chunks)) {
            sendImpact(level, round, mc(p0), RcwsImpactPacket.EXPIRE);
            return null;
        }
        return new RcwsRoundSim.Seg(round, p0, p1, st);
    }

    private static boolean finish(ServerLevel level, RcwsRoundSim.Seg seg, List<LivingEntity> bodies) {
        RcwsRound round = seg.round();
        Vec3 p0 = mc(seg.p0());
        Vec3 p1 = mc(seg.p1());
        WorldShipRayHit hit = null;
        boolean block = false;
        if (round.age > 2 || RcwsRound.dual(round.weapon)) {
            hit = WorldShipRayClip.clip(level, p0, p1, round.ownShip);
            block = hit != null && !hit.miss() && hit.location() != null
                    && hit.location().distanceToSqr(p0) <= p0.distanceToSqr(p1) + 0.2;
            if (!block) {
                WorldShipRayHit swept = sweptShip(level, round, p0, p1);
                if (swept != null) {
                    hit = swept;
                    block = true;
                }
            }
        }
        Vec3 end = block ? hit.location() : p1;
        float dmg = round.weapon == RcwsRound.MG ? 4.0F : RcwsRound.grenade(round.weapon) ? 12.0F : 8.0F;
        Vec3 body = RcwsGuns.strikeLiving(level, p0, end, null, round.owner, dmg, bodies, round.learnShot);
        if (body != null) {
            if (RcwsRound.dual(round.weapon)) {
                dualImpact(level, round, body, null, null);
                return false;
            }
            if (round.weapon == RcwsRound.CANNON) {
                level.playSound(null, body.x, body.y, body.z, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 0.45F, 1.5F);
                RcwsFireFx.cannonHit(level, body, false);
            } else {
                RcwsFireFx.cannonHit(level, body, false);
            }
            sendImpact(level, round, body, RcwsImpactPacket.BODY);
            return false;
        }
        if (block) {
            if (hit.shipId()>0 && com.yourname.radaraddon.eventplatform.EventPlatform.protectedHull(
                    level, hit.shipId(), round.ownShip, round.owner)) return false;
            // Read the struck face before a successful shot leaves air at that address.
            var material = com.yourname.radaraddon.sfx.hit.HitSfxProbe.material(level, hit.blockPos(), null);
            if (RcwsRound.dual(round.weapon)) {
                if (round.weapon == RcwsRound.DUAL_MG) RcwsGuns.chipSoft(level, p0, hit);
                if (round.weapon != RcwsRound.DUAL_MG) hitSfx(level, round, hit, material);
                dualImpact(level, round, hit.location(), hit, material);
                return false;
            }
            if (round.weapon == RcwsRound.MG) {
                RcwsGuns.chipSoft(level, p0, hit);
            } else {
                RcwsShellFlight.impact(level, round, hit);
            }
            byte kind = hit.kind() == WorldShipRayKind.SHIP ? RcwsImpactPacket.SHIP : RcwsImpactPacket.BLOCK;
            hitSfx(level, round, hit, material);
            sendImpact(level, round, hit.location(), kind);
            return false;
        }
        if (round.weapon == RcwsRound.CANNON && round.prox && round.age > 2 && RcwsShellFlight.prox(level, round, p1)) {
            sendImpact(level, round, p1, RcwsImpactPacket.PROX);
            return false;
        }
        RcwsBallistics.Step st = seg.step();
        round.pos = st.pos();
        round.velMps = st.vel();
        round.traveled = st.traveled();
        if (st.expired()) {
            sendImpact(level, round, p1, RcwsImpactPacket.EXPIRE);
            return false;
        }
        return true;
    }

    /** SFX-HIT-1 card 3.2-8: MG = SMALL, logical cannon = MEDIUM (its GENERIC_EXPLODE stays on top, L8); steel = NONPEN, else SURFACE. */
    private static void hitSfx(ServerLevel level, RcwsRound round, WorldShipRayHit hit,
                               com.yourname.radaraddon.sfx.hit.HitSfxMaterial m) {
        if (m == null) return;   // not loaded / no block: nothing
        // VFX-HIT-1 review 8.1-1: the ray hit is a world point; on a ship send its shipyard point so the hit carries the ship anchor
        net.minecraft.world.phys.Vec3 at = com.yourname.radaraddon.vs2.ShipAnchor.storagePoint(level, hit.shipId(), hit.location());
        net.minecraft.world.phys.Vec3 dir = round.velMps == null ? null : new net.minecraft.world.phys.Vec3(round.velMps.x(), round.velMps.y(), round.velMps.z());
        int domain = com.yourname.radaraddon.sfx.hit.HitSfxService.vehicleDomain(level, hit.shipId(), m);
        // Non-flyby contacts on this wire path draw material FX only. The round packet owns the sound.
        int origin = RcwsRound.dual(round.weapon) ? HitSfxEvent.ORIGIN_SOLDIER : HitSfxEvent.ORIGIN_GENERIC;
        boolean small = round.weapon == RcwsRound.MG || round.weapon == RcwsRound.DUAL_MG;
        boolean opened = domain != 0 && level.isLoaded(hit.blockPos()) && level.getBlockState(hit.blockPos()).isAir();
        com.yourname.radaraddon.sfx.hit.HitSfxService.report(level, at,
                opened ? com.yourname.radaraddon.sfx.hit.HitSfxKind.PENETRATE :
                m == com.yourname.radaraddon.sfx.hit.HitSfxMaterial.STEEL ? com.yourname.radaraddon.sfx.hit.HitSfxKind.NONPEN
                        : com.yourname.radaraddon.sfx.hit.HitSfxKind.SURFACE, m,
                small ? HitSfxCaliber.SMALL : HitSfxCaliber.MEDIUM,
                HitSfxEvent.tag(origin, domain), speedBpt(round), null,
                dir, com.yourname.radaraddon.sfx.hit.HitSfxService.faceNormal(level, at, hit.blockPos(), dir));   // VFX-HIT-2 review 8.1-2: the struck face
    }

    private static double speedBpt(RcwsRound round) {
        return round.velMps == null ? 0.0 : round.velMps.length() / 20.0;   // m/s -> blocks/tick
    }

    private static WorldShipRayHit sweptShip(ServerLevel level, RcwsRound round, Vec3 p0, Vec3 p1) {
        double reach = p0.distanceTo(p1) + 8.0;
        WorldShipRayHit best = null;
        double bestT = 2.0;
        for (VsShipCache.CachedShip ship : VsShipCache.queryAround(level, p0, reach, Double.NEGATIVE_INFINITY)) {
            if (ship == null || ship.id() == round.ownShip) continue;
            WorldShipRayHit hit = sweptOne(level, round, p0, p1, ship.id());
            if (hit == null || hit.location() == null) continue;
            double t = p0.distanceTo(hit.location()) / Math.max(1.0E-6, p0.distanceTo(p1));
            if (t < bestT) {
                bestT = t;
                best = hit;
            }
        }
        return best;
    }

    private static WorldShipRayHit sweptOne(ServerLevel level, RcwsRound round, Vec3 p0, Vec3 p1, long shipId) {
        Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
        if (ship == null) ship = VS2ReflectionHelper.getShipById(level, shipId);
        if (ship == null) return null;
        Vec3 center = VS2ReflectionHelper.getShipPos(ship);
        if (center == null) return null;
        Vec3 omegaVel = VS2ReflectionHelper.getPointWorldVelocity(ship, center);
        RcwsBallistics.Vec3d u = v(omegaVel == null ? Vec3.ZERO : omegaVel.scale(1.0 / 20.0));
        AABB box = VS2ReflectionHelper.getShipAABB(ship);
        if (box == null) return null;
        RcwsBallistics.Aabb local = new RcwsBallistics.Aabb(
                new RcwsBallistics.Vec3d(box.minX - center.x, box.minY - center.y, box.minZ - center.z),
                new RcwsBallistics.Vec3d(box.maxX - center.x, box.maxY - center.y, box.maxZ - center.z));
        RcwsBallistics.WorldToLocal toLocal = world -> new RcwsBallistics.Vec3d(
                world.x() - center.x, world.y() - center.y, world.z() - center.z);
        double t = RcwsBallistics.sweptHit(v(p0), v(p1), u, local, toLocal);
        if (t < 0.0) return null;
        Vec3 from = p0.add(u.x(), u.y(), u.z());
        WorldShipRayHit voxel = WorldShipRayClip.clipShip(level, shipId, from, p1);
        if (voxel == null || voxel.miss() || voxel.location() == null) return null;
        return voxel;
    }

    private static void sendShot(ServerLevel level, RcwsRound round, Vec3 from, Vec3 dir) {
        RcwsShotPacket pkt = new RcwsShotPacket(round.id, round.weapon, from,
                (float) dir.x, (float) dir.y, (float) dir.z, level.getGameTime());
        near(level, from, pkt);
    }

    private static void sendImpact(ServerLevel level, RcwsRound round, Vec3 at, byte kind) {
        if (at == null) at = mc(round.pos);
        RcwsImpactPacket pkt = new RcwsImpactPacket(round.id, at, kind);
        near(level, at, pkt);
    }

    private static void near(ServerLevel level, Vec3 at, Object pkt) {
        if (level == null || at == null || pkt == null) return;
        RcwsNetwork.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                at.x, at.y, at.z, 256.0, level.dimension())), pkt);
    }

    private static String dimOf(ServerLevel level) {
        return level.dimension().location().toString();
    }

    private static RcwsBallistics.Vec3d v(Vec3 p) {
        return p == null ? RcwsBallistics.Vec3d.ZERO : new RcwsBallistics.Vec3d(p.x, p.y, p.z);
    }

    private static Vec3 mc(RcwsBallistics.Vec3d p) {
        return p == null ? Vec3.ZERO : new Vec3(p.x(), p.y(), p.z());
    }
}
