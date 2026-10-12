package com.yourname.radaraddon.ew;

import com.yourname.radaraddon.DeceptionRegistry;
import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.combat.RwrScan;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.radar.SensorIlluminateIndex;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class EwPodIndex {
    public static final double EA_RADIUS = 320.0;
    public static final double BEAM_LEN = 480.0;
    public static final double BEAM_HALF_DEG = 12.0;

    private static final Map<ResourceKey<Level>, Map<Long, EwShipState>> SHIPS = new ConcurrentHashMap<>();

    private EwPodIndex() {}

    public static long shipIdAt(Level level, BlockPos pos) {
        if (level == null || pos == null || !VS2ReflectionHelper.isVS2Present()) return 0;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return 0;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        return ship == null ? 0 : VS2ReflectionHelper.getShipId(ship);
    }

    public static void upsert(ServerLevel sl, long shipId, BlockPos podPos, EwMode mode,
                              int fe, int feCap, boolean hasDes, Vec3 designate, long designateShip) {
        upsert(sl, shipId, podPos, mode, fe, feCap, hasDes, designate, designateShip, false, 0f);
    }

    public static void upsert(ServerLevel sl, long shipId, BlockPos podPos, EwMode mode,
                              int fe, int feCap, boolean hasDes, Vec3 designate, long designateShip,
                              boolean hasCue, float cueDeg) {
        if (sl == null || shipId == 0 || podPos == null) return;
        Map<Long, EwShipState> map = SHIPS.computeIfAbsent(sl.dimension(), k -> new ConcurrentHashMap<>());
        EwShipState st = map.get(shipId);
        if (st == null) {
            st = new EwShipState();
            st.shipId = shipId;
            map.put(shipId, st);
        }
        long now = sl.getGameTime();
        if (st.updatedTick != now) {
            st.previousHasCue = st.hasCue;
            st.previousCueDeg = st.cueDeg;
            st.fe = 0;
            st.feCap = 0;
            st.bestPodFe = -1;
            st.mode = EwMode.OFF;
            st.hasDesignate = false;
            st.designate = Vec3.ZERO;
            st.designateShip = 0;
            st.hasCue = false;
            st.cueDeg = 0f;
        }
        st.fe += Math.max(0, fe);
        st.feCap += Math.max(1, feCap);
        if (hasCue) {
            boolean hadCue = st.hasCue || st.previousHasCue;
            float previousCue = st.hasCue ? st.cueDeg : st.previousCueDeg;
            if (hadCue && EwRwrSampler.absDeltaDeg(previousCue, cueDeg) > 8.0) {
                st.dfTicks = 0;
                st.dfNeed = 0;
                st.dfKind = 0;
                st.dfShip = 0;
                st.dfGuess = Vec3.ZERO;
                st.beamLive = false;
            }
            st.hasCue = true;
            st.cueDeg = cueDeg;
        }
        EwMode next = mode != null ? mode : EwMode.OFF;
        boolean live = next != EwMode.OFF && fe > 0;
        if (live && fe > st.bestPodFe) {
            st.bestPodFe = fe;
            st.mode = next;
            st.podPos = podPos.immutable();
            st.hasDesignate = hasDes && designate != null;
            st.designate = st.hasDesignate ? designate : Vec3.ZERO;
            st.designateShip = designateShip;
        } else if (st.podPos.equals(BlockPos.ZERO) || st.podPos.equals(podPos)) {
            st.podPos = podPos.immutable();
        }
        st.updatedTick = now;
    }

    /** 所有吊舱完成本 tick 聚合后，每舰只推进一次 DF/压制/诱饵状态。 */
    public static void finishTick(ServerLevel sl) {
        if (sl == null) return;
        Map<Long, EwShipState> map = SHIPS.get(sl.dimension());
        if (map == null || map.isEmpty()) return;
        long now = sl.getGameTime();
        for (EwShipState st : map.values()) {
            if (st == null || st.updatedTick != now || st.effectsTick == now) continue;
            st.effectsTick = now;
            tickEffects(sl, st);
        }
    }

    public static void removePod(ServerLevel sl, long shipId, BlockPos podPos) {
        if (sl == null || shipId == 0) return;
        Map<Long, EwShipState> map = SHIPS.get(sl.dimension());
        if (map == null) return;
        EwShipState st = map.get(shipId);
        if (st == null || (podPos != null && !st.podPos.equals(podPos))) return;
        clearEffects(sl, st);
        map.remove(shipId);
    }

    public static boolean hasPowered(ServerLevel sl, long shipId) {
        EwShipState st = get(sl, shipId);
        return st != null && st.powered();
    }

    public static boolean hasPod(ServerLevel sl, long shipId) {
        return get(sl, shipId) != null;
    }

    public static EwShipState get(ServerLevel sl, long shipId) {
        if (sl == null || shipId == 0) return null;
        Map<Long, EwShipState> map = SHIPS.get(sl.dimension());
        if (map == null) return null;
        EwShipState st = map.get(shipId);
        if (st == null) return null;
        long age = sl.getGameTime() - st.updatedTick;
        if (age < 0L || age > 40L) {
            clearEffects(sl, st);
            map.remove(shipId);
            return null;
        }
        return st;
    }

    public static EwPodSnap snap(ServerLevel sl, long shipId) {
        EwShipState st = get(sl, shipId);
        return st == null ? EwPodSnap.EMPTY : st.snap();
    }

    public static EwPodSnap snapAt(ServerLevel sl, BlockPos pos) {
        return snap(sl, shipIdAt(sl, pos));
    }

    public static Collection<EwShipState> all(ServerLevel sl) {
        if (sl == null) return List.of();
        Map<Long, EwShipState> map = SHIPS.get(sl.dimension());
        if (map == null || map.isEmpty()) return List.of();
        return new ArrayList<>(map.values());
    }

    public static Vec3 decoyAim(ServerLevel sl, long defendedShip, Vec3 observer, Vec3 truePos, Vec3 trueVel) {
        EwShipState st = get(sl, defendedShip);
        if (st == null || !st.powered()) return null;
        if (st.mode != EwMode.EP && st.mode != EwMode.GST) return null;
        if (st.effect < 0.20f) return null;
        if (!st.spoofLive) return null;
        if (st.decoyPos == null || st.decoyPos.lengthSqr() < 1e-4) {
            return EwEffectiveness.offsetPos(truePos, observer, defendedShip, st.effect);
        }
        return st.decoyPos;
    }

    public static float spoofMissileChance(ServerLevel sl, long defendedShip, double closing, double dist) {
        EwShipState st = get(sl, defendedShip);
        if (st == null || !st.powered() || !st.spoofLive) return 0f;
        if (st.mode != EwMode.EP && st.mode != EwMode.GST) return 0f;
        float closeFactor = (float) net.minecraft.util.Mth.clamp(
                1.0 - closing / (EwBurnThrough.FAST_CLOSING * 1.6), 0.08, 1.0);
        float near = dist < 48.0 ? 1.12f : 1f;
        return net.minecraft.util.Mth.clamp(0.38f + 0.52f * st.effect * closeFactor * near, 0.14f, 0.94f);
    }

    public static void cleanup(ServerLevel sl) {
        if (sl == null) return;
        Map<Long, EwShipState> map = SHIPS.get(sl.dimension());
        if (map == null) return;
        long now = sl.getGameTime();
        map.entrySet().removeIf(e -> {
            long age = now - e.getValue().updatedTick;
            if (age < 0L || age > 40L) {
                clearEffects(sl, e.getValue());
                return true;
            }
            return false;
        });
    }

    public static void clearDimension(ServerLevel sl) {
        if (sl == null) return;
        Map<Long, EwShipState> map = SHIPS.remove(sl.dimension());
        if (map == null) return;
        for (EwShipState st : map.values()) {
            if (st != null) clearEffects(sl, st);
        }
    }

    private static void tickEffects(ServerLevel sl, EwShipState st) {
        refreshEffect(sl, st);
        if (!st.powered()) {
            clearEffects(sl, st);
            return;
        }
        boolean solved = tickDf(sl, st);
        if (st.mode == EwMode.EA) {
            dropDecoy(sl, st);
            if (solved) {
                var ship = VsShipCache.get(sl, st.shipId);
                Vec3 origin = ship.isPresent() ? ship.get().pos() : VsShipCache.getRadarWorldPos(sl, st.podPos);
                Vec3 aim = st.hasDesignate ? st.designate : st.dfGuess;
                if (origin != null && aim != null && aim.lengthSqr() > 1.0) {
                    JammingRegistry.startVictimBeam(sl, st.shipId, origin, aim, BEAM_LEN, BEAM_HALF_DEG,
                            2.8f * st.effect, 30);
                    st.beamLive = true;
                    EwJamEval ev = EwJamEval.at(sl, aim, Vec3.ZERO);
                    st.hdnHold = ev.hdn;
                } else {
                    JammingRegistry.stopVictimJam(sl, st.shipId);
                    st.beamLive = false;
                }
            } else {
                JammingRegistry.stopVictimJam(sl, st.shipId);
                st.beamLive = false;
            }
            return;
        }
        JammingRegistry.stopVictimJam(sl, st.shipId);
        st.beamLive = false;
        if (st.mode == EwMode.EP || st.mode == EwMode.GST) {
            if (!solved) {
                dropDecoy(sl, st);
                return;
            }
            maintainGhosts(sl, st);
        }
    }

    private static boolean tickDf(ServerLevel sl, EwShipState st) {
        if (!st.hasCue && !st.hasDesignate) {
            st.dfTicks = 0;
            st.dfNeed = 0;
            return st.hasDesignate;
        }
        var ship = VsShipCache.get(sl, st.shipId);
        Vec3 own = ship.isPresent() ? ship.get().pos() : VsShipCache.getRadarWorldPos(sl, st.podPos);
        if (own == null) return false;
        float cue = st.hasCue ? st.cueDeg : (float) Math.toDegrees(Math.atan2(st.designate.z - own.z, st.designate.x - own.x));
        var hit = EwRwrSampler.nearestInCue(sl, st.shipId, own, cue, true);
        if (hit == null) {
            if (st.hasDesignate && st.designate.lengthSqr() > 1.0) {
                st.dfTicks = Math.max(st.dfTicks, st.dfNeed);
                return true;
            }
            st.dfTicks = Math.max(0, st.dfTicks - 2);
            return false;
        }
        boolean fcr = hit.kind() == com.yourname.radaraddon.guidance.RadiatingEmitterKind.TRACKING;
        int need = fcr ? EwRwrSampler.DF_FCR_TICKS : EwRwrSampler.DF_SEARCH_TICKS;
        if (st.dfShip != hit.shipId() || st.dfKind != (fcr ? 2 : 1)) {
            st.dfTicks = Math.max(0, st.dfTicks / 2);
            st.dfShip = hit.shipId();
            st.dfKind = (byte) (fcr ? 2 : 1);
        }
        st.dfNeed = need;
        st.dfTicks = Math.min(need, st.dfTicks + 1);
        Vec3 rp = com.yourname.radaraddon.guidance.RadiatingEmitterIndex.worldPos(sl, hit.pos());
        double fuzz = fcr ? 8.0 : 22.0;
        long h = st.shipId * 17L ^ sl.getGameTime() / 8L;
        double u = ((h & 255) / 255.0) * 2.0 - 1.0;
        double v = (((h >> 8) & 255) / 255.0) * 2.0 - 1.0;
        double shrink = st.dfTicks / (double) Math.max(1, need);
        st.dfGuess = rp.add(u * fuzz * (1.15 - shrink), v * 4.0 * (1.0 - shrink), v * fuzz * (1.15 - shrink));
        if (st.dfTicks < need) return false;
        st.hasDesignate = true;
        st.designate = st.dfGuess;
        st.designateShip = hit.shipId();
        return true;
    }

    private static void refreshEffect(ServerLevel sl, EwShipState st) {
        var ship = VsShipCache.get(sl, st.shipId);
        if (ship.isEmpty()) {
            st.effect = 1f;
            return;
        }
        Vec3 own = ship.get().pos();
        Vec3 ownVel = ship.get().vel();
        Vec3 other = st.hasDesignate ? st.designate : nearestThreatPos(sl, st.shipId, own);
        Vec3 otherVel = Vec3.ZERO;
        if (st.designateShip != 0) {
            var o = VsShipCache.get(sl, st.designateShip);
            if (o.isPresent()) {
                other = o.get().pos();
                otherVel = o.get().vel();
            }
        }
        double range = other.distanceTo(own);
        double cl = EwBurnThrough.closing(other, own, otherVel, ownVel);
        boolean m39 = EwBurnThrough.man39(ownVel);
        st.effect = st.mode == EwMode.EA
                ? EwBurnThrough.ea(range, cl, m39)
                : EwBurnThrough.epGst(range, cl, m39);
    }

    private static boolean isThreatened(ServerLevel sl, long shipId) {
        if (RadarRegistry.isShipIlluminated(sl, shipId)) return true;
        if (SensorIlluminateIndex.highest(sl, shipId) != null) return true;
        var opt = VsShipCache.get(sl, shipId);
        if (opt.isEmpty()) return false;
        var inbound = RwrScan.nearestInbound(sl, shipId, opt.get().pos(), 8000.0);
        if (inbound == null) return false;
        Entity e = inbound.entity();
        return e != null && AamKind.fromEntity(e) == AamKind.ARH_FOX3_FAR;
    }

    private static Vec3 nearestThreatPos(ServerLevel sl, long shipId, Vec3 fallback) {
        for (BlockPos p : RadarRegistry.getIlluminators(sl, shipId)) {
            return VsShipCache.getRadarWorldPos(sl, p);
        }
        return fallback;
    }

    private static void maintainGhosts(ServerLevel sl, EwShipState st) {
        var ship = VsShipCache.get(sl, st.shipId);
        if (ship.isEmpty()) return;
        Vec3 truePos = ship.get().pos();
        Vec3 vel = ship.get().vel() != null ? ship.get().vel() : Vec3.ZERO;
        Vec3 observer = st.hasDesignate ? st.designate : nearestThreatPos(sl, st.shipId, truePos.add(32, 0, 0));
        int n = st.mode == EwMode.GST ? EwShipState.GHOST_N : 6;
        java.util.ArrayList<Long> ids = new java.util.ArrayList<>(n);
        long seed = st.shipId * 31L + sl.getGameTime() / 10L;
        for (int i = 0; i < n; i++) {
            seed = seed * 6364136223846793005L + 1L;
            double spread = 28.0 + (i % 4) * 26.0 + ((seed & 31) - 16) * 0.8;
            double a = Math.toRadians(st.cueDeg + (i - (n - 1) / 2.0) * 11.0 + ((seed >> 8) & 15) - 7.0);
            double oy = ((i - n / 2.0) * 3.2) + (((seed >> 16) & 7) - 3);
            Vec3 ghost = truePos.add(Math.cos(a) * spread, oy, Math.sin(a) * spread);
            Vec3 gvel = vel.add(((seed >> 20) & 7) - 3, 0, ((seed >> 24) & 7) - 3).scale(0.12);
            long id = st.decoyIds[i];
            if (id == 0 || VirtualTargetRegistry.get(sl, id).isEmpty()) {
                id = VirtualTargetRegistry.createVirtualTarget(sl, st.podPos, ghost, gvel);
                st.decoyIds[i] = id;
            } else {
                VirtualTargetRegistry.updateKinematics(sl, id, ghost, gvel);
            }
            ids.add(id);
            if (i == 0) {
                st.decoyId = id;
                st.decoyPos = ghost;
                st.decoyVel = gvel;
            }
        }
        DeceptionRegistry.register(sl, st.shipId, ids, 80);
        st.spoofLive = true;
        if (st.decoyPos.lengthSqr() < 1e-4) {
            st.decoyPos = EwEffectiveness.offsetPos(truePos, observer, st.shipId, st.effect);
        }
    }

    private static void dropDecoy(ServerLevel sl, EwShipState st) {
        if (st.decoyId != 0 || st.spoofLive) {
            DeceptionRegistry.unregister(sl, st.shipId);
        }
        st.decoyId = 0;
        for (int i = 0; i < st.decoyIds.length; i++) st.decoyIds[i] = 0;
        st.decoyPos = Vec3.ZERO;
        st.decoyVel = Vec3.ZERO;
        st.spoofLive = false;
    }

    private static void clearEffects(ServerLevel sl, EwShipState st) {
        JammingRegistry.stopVictimJam(sl, st.shipId);
        dropDecoy(sl, st);
        st.beamLive = false;
        st.hdnHold = false;
    }
}
