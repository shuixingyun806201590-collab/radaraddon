package com.yourname.radaraddon;

import com.yourname.radaraddon.munition.MissileBurnout;
import com.yourname.radaraddon.network.FcrStrikeStatusPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 火控发射后跟真实弹药实体：PPI 弹位、尾迹、HIT/MISS。
 * 实体还在就不按 TOI 时钟结算；爆炸走 {@link #notifyImpact}。
 */
public final class FcrStrikeTracker {

    private static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();

    private static final double HIT_SURFACE_M = 32.0;
    private static final double AABB_INFLATE = 16.0;
    private static final double DETONATE_NEAR_M = 48.0;
    private static final int PROGRESS_SYNC_TICKS = 4;
    private static final int GONE_GRACE_TICKS = 12;
    private static final int NEVER_SAW_TICKS = 80;
    private static final int FAR_KEEP_TICKS = 24000;

    private FcrStrikeTracker() {}

    public static void schedule(ServerLevel sl, ServerPlayer player, BlockPos fcrPos, long targetId,
                                String weaponLabel, int delayTicks, int munitionEntityId,
                                double fireRange, float maxRange, float minRange) {
        schedule(sl, player, fcrPos, targetId, weaponLabel, delayTicks, munitionEntityId,
                fireRange, maxRange, minRange, 65f, null, null);
    }

    public static void schedule(ServerLevel sl, ServerPlayer player, BlockPos fcrPos, long targetId,
                                String weaponLabel, int delayTicks, int munitionEntityId,
                                double fireRange, float maxRange, float minRange, float cruiseSpeedMps) {
        schedule(sl, player, fcrPos, targetId, weaponLabel, delayTicks, munitionEntityId,
                fireRange, maxRange, minRange, cruiseSpeedMps, null, null);
    }

    public static void schedule(ServerLevel sl, ServerPlayer player, BlockPos fcrPos, long targetId,
                                String weaponLabel, int delayTicks, int munitionEntityId,
                                double fireRange, float maxRange, float minRange, float cruiseSpeedMps,
                                BlockPos rackPos, UUID munitionUuid) {
        if (player == null || sl == null) return;
        Pending p = new Pending();
        p.level = sl;
        p.player = player;
        p.fcrPos = fcrPos.immutable();
        p.rackPos = rackPos != null ? rackPos.immutable() : fcrPos.immutable();
        p.targetId = targetId;
        p.weaponLabel = weaponLabel != null ? weaponLabel : "";
        p.ticksLeft = Math.max(40, delayTicks);
        p.ticksTotal = p.ticksLeft;
        p.munitionId = munitionEntityId;
        p.munitionUuid = munitionUuid;
        p.fireRange = Math.max(1.0, fireRange);
        p.maxRange = maxRange;
        p.minRange = minRange;
        p.cruiseSpeedMps = Math.max(8f, cruiseSpeedMps);
        p.closestSurfaceM = Double.POSITIVE_INFINITY;
        p.everIntersect = false;
        p.sawMunition = munitionEntityId > 0 || munitionUuid != null;
        p.lastProgressSyncTick = -999;
        PENDING.put(UUID.randomUUID(), p);
    }

    /** 延迟找到刚出膛的弹时绑到同一条 TOI。 */
    public static void attach(ServerLevel sl, ServerPlayer player, BlockPos fcrPos, Entity munition) {
        if (sl == null || player == null || munition == null || !munition.isAlive()) return;
        Pending best = null;
        int bestAge = Integer.MAX_VALUE;
        long tid = munition.getPersistentData().getLong("target_ship");
        if (tid == 0L) tid = munition.getPersistentData().getLong("ai_target_ship");
        for (Pending p : PENDING.values()) {
            if (p == null || p.level != sl || p.player != player) continue;
            if (p.fcrPos == null || !p.fcrPos.equals(fcrPos)) continue;
            if (p.sawMunition && p.munitionId > 0 && sl.getEntity(p.munitionId) != null) continue;
            if (tid != 0L && p.targetId != 0L && tid != p.targetId) continue;
            int flown = p.ticksTotal - p.ticksLeft;
            if (flown < bestAge) {
                bestAge = flown;
                best = p;
            }
        }
        if (best == null) return;
        best.munitionId = munition.getId();
        best.munitionUuid = munition.getUUID();
        best.sawMunition = true;
        best.munitionGone = false;
        best.goneTicks = 0;
        best.lastMunitionPos = munition.position();
        try {
            WeaponFlightChunkSupport.pulse(sl, munition);
        } catch (Throwable ignored) {
        }
    }

    /** 战斗部起爆：用爆点结算，避免实体消失后被当成 MISS。 */
    public static void notifyImpact(Entity munition, Vec3 pos) {
        if (munition == null) return;
        Vec3 at = pos != null ? pos : munition.position();
        int id = munition.getId();
        UUID uuid = munition.getUUID();
        for (Pending p : PENDING.values()) {
            if (p == null) continue;
            boolean match = (p.munitionId > 0 && p.munitionId == id)
                    || (p.munitionUuid != null && p.munitionUuid.equals(uuid));
            if (!match && p.targetId != 0L) {
                long tid = munition.getPersistentData().getLong("target_ship");
                if (tid == 0L) tid = munition.getPersistentData().getLong("ai_target_ship");
                match = tid == p.targetId && p.sawMunition;
            }
            if (!match) continue;
            p.lastMunitionPos = at;
            p.lastSeenPos = at;
            p.munitionGone = true;
            p.forceSettle = true;
            p.sawMunition = true;
            boolean splash = MissileBurnout.spentInWater(munition) || MissileBurnout.drowned(munition);
            if (splash) {
                p.waterSpent = true;
                continue;
            }
            if (p.level != null) {
                Object ship = VS2ReflectionHelper.getShipById(p.level, p.targetId);
                AABB aabb = ship != null ? VS2ReflectionHelper.getShipAABB(ship) : null;
                if (aabb != null) {
                    double surface = distanceToAabbSurface(at, aabb);
                    if (surface < p.closestSurfaceM) p.closestSurfaceM = surface;
                    if (aabb.inflate(hitInflate(aabb)).contains(at)) p.everIntersect = true;
                }
            }
        }
    }

    public static void tick() {
        if (PENDING.isEmpty()) return;
        java.util.ArrayList<UUID> keys = new java.util.ArrayList<>(PENDING.keySet());
        int settled = 0;
        for (UUID id : keys) {
            Pending p = PENDING.get(id);
            if (p == null) continue;
            p.ticksLeft--;

            try {
                updateApproach(p);
            } catch (Throwable ignored) {
            }

            Entity live = resolveMunition(p);
            boolean wetDead = p.waterSpent || (live != null && MissileBurnout.spentInWater(live));
            if (wetDead) {
                p.waterSpent = true;
                p.forceSettle = true;
                p.munitionGone = true;
            }
            if (live != null && live.isAlive() && !wetDead) {
                try {
                    maybeSyncProgress(p);
                } catch (Throwable ignored) {
                }
                continue;
            }

            boolean early = shouldSettleEarly(p);
            if (!p.forceSettle && !early) {
                boolean keepFar = p.sawMunition
                        && p.closestSurfaceM > detonateNear(p)
                        && p.ticksLeft > -FAR_KEEP_TICKS;
                boolean keepClock = p.ticksLeft > 0;
                boolean keepNever = !p.sawMunition && p.ticksLeft > -NEVER_SAW_TICKS;
                boolean keepGrace = p.sawMunition && p.goneTicks < GONE_GRACE_TICKS;
                if (keepFar || keepClock || keepNever || keepGrace) {
                    try {
                        maybeSyncProgress(p);
                    } catch (Throwable ignored) {
                    }
                    continue;
                }
            }

            boolean hit = false;
            float along = -1f, elev = -1f, beam = -1f;
            try {
                hit = evaluateHit(p);
                if (hit) {
                    float[] uv = impactUv(p);
                    along = uv[0];
                    elev = uv[1];
                    beam = uv[2];
                }
            } catch (Throwable ignored) {
            }
            try {
                if (p.player != null && p.player.isAlive()) {
                    sendStatus(p, 0f, hit ? 1f : -1f, hit ? (byte) 1 : (byte) 0, along, elev, beam);
                }
            } catch (Throwable ignored) {
            }
            note(p, 0f, hit ? 1 : 0);
            PENDING.remove(id);
            if (++settled >= 8) break;
        }
    }

    private static void maybeSyncProgress(Pending p) {
        if (p.player == null || !p.player.isAlive()) return;
        int flown = p.ticksTotal - p.ticksLeft;
        if (flown - p.lastProgressSyncTick < PROGRESS_SYNC_TICKS) return;
        p.lastProgressSyncTick = flown;

        double surface = currentHorizM(p);
        if (!Double.isFinite(surface) || surface < 0) {
            surface = Double.isFinite(p.closestSurfaceM) ? p.closestSurfaceM : p.fireRange;
        }

        float progress;
        float remain;
        if (p.sawMunition) {
            progress = (float) Math.max(0.0, Math.min(0.98,
                    1.0 - surface / Math.max(p.fireRange, 1.0)));
            float closing = closingSpeedMps(p);
            remain = (float) Math.max(0.2, surface / Math.max(8f, closing));
            if (p.lastRemainSec > 0f) {
                remain = Math.min(p.lastRemainSec, remain);
            }
            p.lastRemainSec = remain;
        } else {
            float elapsed = flown / 20f;
            float totalEta = Math.max(1.2f, (float) (p.fireRange / p.cruiseSpeedMps));
            progress = Math.max(0f, Math.min(0.85f, elapsed / totalEta));
            remain = Math.max(0.2f, totalEta - elapsed);
        }

        note(p, remain, -1);
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> p.player),
                pack(p, remain, true, (byte) -1, -1f, -1f, -1f, progress));
    }

    // ---------------------------------------------------------------- 操作台火控席（PL-008 FC-2）只读

    /** 某台火控最近一发的状态：{@code result} −1 在飞 / 1 命中 / 0 未命中；{@code ttg} 秒（在飞时）；{@code tick} 记录时的 gameTime。 */
    public record Latest(float ttg, int result, long tick) {}

    private static final Map<String, Latest> LATEST = new java.util.concurrent.ConcurrentHashMap<>();

    private static void note(Pending p, float ttg, int result) {
        try {
            if (p.level == null || p.fcrPos == null) return;
            LATEST.put(p.level.dimension().location() + "|" + p.fcrPos.asLong(), new Latest(ttg, result, p.level.getGameTime()));
        } catch (Throwable ignored) {
        }
    }

    /** 操作台读：这台火控最近一发（没有 → null）。只读，不影响打击结算。 */
    @org.jetbrains.annotations.Nullable
    public static Latest latest(ServerLevel sl, BlockPos fcrPos) {
        if (sl == null || fcrPos == null || LATEST.isEmpty()) return null;
        return LATEST.get(sl.dimension().location() + "|" + fcrPos.asLong());
    }

    /** Rounds from this rack the FCR still follows (not yet settled hit / miss): the heavy-SAM panel's "在飞" count. */
    public static int inFlight(ServerLevel sl, BlockPos rackPos) {
        if (PENDING.isEmpty() || sl == null || rackPos == null) return 0;
        int n = 0;
        for (Pending p : PENDING.values()) {
            if (p != null && p.level == sl && rackPos.equals(p.rackPos)) n++;
        }
        return n;
    }

    public static Set<Integer> activeMunitionIds() {
        if (PENDING.isEmpty()) return Set.of();
        Set<Integer> ids = new HashSet<>();
        for (Pending p : PENDING.values()) {
            if (p != null && p.munitionId > 0) ids.add(p.munitionId);
        }
        return ids;
    }

    private static void sendStatus(Pending p, float etaSec, float progress01, byte result,
                                   float along, float elev, float beam) {
        RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> p.player),
                pack(p, etaSec, result < 0, result, along, elev, beam, progress01));
    }

    private static FcrStrikeStatusPacket pack(Pending p, float etaSec, boolean launched, byte result,
                                              float along, float elev, float beam, float progress01) {
        float rx = Float.NaN, ry = Float.NaN, rz = Float.NaN, vx = 0f, vz = 0f;
        if (p.level != null && p.fcrPos != null) {
            Vec3 origin = VsShipCache.getRadarWorldPos(p.level, p.fcrPos);
            Entity m = resolveMunition(p);
            Vec3 world = (m != null && m.isAlive()) ? m.position()
                    : (p.lastMunitionPos != null ? p.lastMunitionPos : p.lastSeenPos);
            if (world != null && origin != null) {
                Vec3 r = world.subtract(origin);
                rx = (float) r.x;
                ry = (float) r.y;
                rz = (float) r.z;
            }
            if (m != null && m.isAlive()) {
                Vec3 v = m.getDeltaMovement().scale(20.0);
                vx = (float) v.x;
                vz = (float) v.z;
            }
        }
        return new FcrStrikeStatusPacket(p.fcrPos, p.targetId, p.weaponLabel, etaSec, launched, result,
                along, elev, beam, progress01, p.munitionId, rx, ry, rz, vx, vz);
    }

    private static Entity resolveMunition(Pending p) {
        if (p == null || p.level == null) return null;
        Entity m = p.munitionId > 0 ? p.level.getEntity(p.munitionId) : null;
        if (m != null && m.isAlive()) {
            p.munitionUuid = m.getUUID();
            return m;
        }
        if (p.munitionUuid != null) {
            m = p.level.getEntity(p.munitionUuid);
            if (m != null && m.isAlive()) {
                p.munitionId = m.getId();
                return m;
            }
        }
        int flown = p.ticksTotal - p.ticksLeft;
        if (flown % 5 != 0 && p.sawMunition) return null;
        Entity found = findOwnedMunition(p);
        if (found != null) {
            p.munitionId = found.getId();
            p.munitionUuid = found.getUUID();
            p.sawMunition = true;
            p.munitionGone = false;
            p.goneTicks = 0;
            try {
                WeaponFlightChunkSupport.pulse(p.level, found);
            } catch (Throwable ignored) {
            }
        }
        return found;
    }

    private static void updateApproach(Pending p) {
        if (p.level == null) return;
        Object ship = VS2ReflectionHelper.getShipById(p.level, p.targetId);
        AABB aabb = ship != null ? VS2ReflectionHelper.getShipAABB(ship) : null;

        Entity m = resolveMunition(p);
        if (m == null || !m.isAlive()) {
            if (p.sawMunition) {
                p.munitionGone = true;
                p.goneTicks++;
                p.lastSeenPos = p.lastMunitionPos;
            }
            return;
        }

        p.sawMunition = true;
        p.munitionGone = false;
        p.goneTicks = 0;
        p.lastMunitionPos = m.position();
        try {
            WeaponFlightChunkSupport.pulse(p.level, m);
        } catch (Throwable ignored) {
        }
        if (MissileBurnout.airLit(m) && !MissileBurnout.inWetAscent(m)
                && (m.isInWater() || m.isUnderWater() || m.isInWaterOrBubble())) {
            if (MissileBurnout.spentInWater(m) || MissileBurnout.drowned(m)) {
                p.waterSpent = true;
            }
            return;
        }
        if (aabb == null) return;

        double surface = distanceToAabbSurface(m.position(), aabb);
        if (surface < p.closestSurfaceM) p.closestSurfaceM = surface;
        if (aabb.inflate(hitInflate(aabb)).contains(m.position())) {
            p.everIntersect = true;
        }
    }

    private static boolean shouldSettleEarly(Pending p) {
        if (p.forceSettle) return true;
        if (p.waterSpent) return true;
        if (p.closestSurfaceM <= HIT_SURFACE_M) return true;
        if (p.everIntersect) return true;
        if (p.munitionGone && p.closestSurfaceM <= detonateNear(p)) return true;
        return false;
    }

    private static boolean evaluateHit(Pending p) {
        Object ship = VS2ReflectionHelper.getShipById(p.level, p.targetId);
        if (ship == null) {
            return true;
        }

        AABB aabb = VS2ReflectionHelper.getShipAABB(ship);
        double near = detonateNear(p);

        boolean rangeBad = p.fireRange > p.maxRange * 1.05
                || (p.minRange > 0 && p.fireRange < p.minRange * 0.5);
        if (rangeBad && !p.everIntersect && p.closestSurfaceM > near) {
            return false;
        }

        if (p.waterSpent && !p.everIntersect && p.closestSurfaceM > HIT_SURFACE_M) {
            return false;
        }

        if (p.everIntersect) return true;
        if (p.munitionGone && p.closestSurfaceM <= near) return true;

        Vec3 blast = p.lastMunitionPos != null ? p.lastMunitionPos : p.lastSeenPos;
        if (p.forceSettle && blast != null && aabb != null) {
            double d = distanceToAabbSurface(blast, aabb);
            if (d <= Math.max(near, 64.0)) return true;
            if (aabb.inflate(hitInflate(aabb) + 10.0).contains(blast)) return true;
        }
        if (p.closestSurfaceM <= HIT_SURFACE_M) return true;

        Entity m = resolveMunition(p);
        if (m != null && m.isAlive() && aabb != null) {
            double d = distanceToAabbSurface(m.position(), aabb);
            if (d <= HIT_SURFACE_M) return true;
            if (aabb.inflate(hitInflate(aabb)).contains(m.position())) return true;
        }
        if (p.lastSeenPos != null && aabb != null) {
            double d = distanceToAabbSurface(p.lastSeenPos, aabb);
            if (d <= near) return true;
        }
        if (p.lastMunitionPos != null && aabb != null) {
            double d = distanceToAabbSurface(p.lastMunitionPos, aabb);
            if (d <= near) return true;
        }
        return false;
    }

    private static double detonateNear(Pending p) {
        if (p.level == null) return DETONATE_NEAR_M;
        Object ship = VS2ReflectionHelper.getShipById(p.level, p.targetId);
        AABB aabb = ship != null ? VS2ReflectionHelper.getShipAABB(ship) : null;
        if (aabb == null) return DETONATE_NEAR_M;
        double span = Math.max(aabb.getXsize(), Math.max(aabb.getYsize(), aabb.getZsize()));
        return Math.max(DETONATE_NEAR_M, Math.min(96.0, span * 0.22 + 18.0));
    }

    private static double hitInflate(AABB aabb) {
        if (aabb == null) return AABB_INFLATE;
        double span = Math.max(aabb.getXsize(), aabb.getZsize());
        return Math.max(AABB_INFLATE, Math.min(48.0, span * 0.08 + 8.0));
    }

    private static float[] impactUv(Pending p) {
        float[] fail = new float[]{-1f, -1f, -1f};
        if (p.level == null) return fail;
        Object ship = VS2ReflectionHelper.getShipById(p.level, p.targetId);
        if (ship == null) return fail;
        Vec3 impact = p.lastSeenPos != null ? p.lastSeenPos
                : (p.lastMunitionPos != null ? p.lastMunitionPos : null);
        if (impact == null) {
            AABB wa = VS2ReflectionHelper.getShipAABB(ship);
            if (wa != null) impact = wa.getCenter();
            else return fail;
        }
        Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, impact.x, impact.y, impact.z);
        AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard == null || box == null) {
            box = VS2ReflectionHelper.getShipAABB(ship);
            yard = impact;
        }
        if (box == null || yard == null) return fail;
        double sx = Math.max(1e-3, box.getXsize());
        double sy = Math.max(1e-3, box.getYsize());
        double sz = Math.max(1e-3, box.getZsize());
        boolean lengthAlongX = sx >= sz;
        double along = lengthAlongX
                ? (yard.x - box.minX) / sx
                : (yard.z - box.minZ) / sz;
        double elev = (yard.y - box.minY) / sy;
        double beam = lengthAlongX
                ? (yard.z - box.minZ) / sz
                : (yard.x - box.minX) / sx;
        along = clamp01(along);
        elev = clamp01(elev);
        beam = clamp01(beam);
        return new float[]{(float) along, (float) elev, (float) beam};
    }

    private static double clamp01(double v) {
        if (v < 0) return 0;
        if (v > 1) return 1;
        return v;
    }

    private static double distanceToAabbSurface(Vec3 p, AABB box) {
        if (box == null || p == null) return Double.POSITIVE_INFINITY;
        if (box.contains(p)) return 0;
        double cx = Math.max(box.minX, Math.min(p.x, box.maxX));
        double cy = Math.max(box.minY, Math.min(p.y, box.maxY));
        double cz = Math.max(box.minZ, Math.min(p.z, box.maxZ));
        return p.distanceTo(new Vec3(cx, cy, cz));
    }

    /** 水平距目标中心，不用 VS 世界 AABB（入水贴海时 AABB 会把 3D 距离打成 0）。 */
    private static double currentHorizM(Pending p) {
        if (p == null || p.level == null) return Double.NaN;
        Entity m = resolveMunition(p);
        Vec3 pos = (m != null && m.isAlive()) ? m.position()
                : (p.lastMunitionPos != null ? p.lastMunitionPos : p.lastSeenPos);
        if (pos == null) return Double.NaN;
        Object ship = VS2ReflectionHelper.getShipById(p.level, p.targetId);
        AABB aabb = ship != null ? VS2ReflectionHelper.getShipAABB(ship) : null;
        if (aabb == null) return Double.NaN;
        Vec3 c = aabb.getCenter();
        return Math.hypot(pos.x - c.x, pos.z - c.z);
    }

    private static float closingSpeedMps(Pending p) {
        float fallback = Math.max(8f, p.cruiseSpeedMps);
        Entity m = resolveMunition(p);
        if (m == null || !m.isAlive() || p.level == null) return fallback;
        Object ship = VS2ReflectionHelper.getShipById(p.level, p.targetId);
        AABB aabb = ship != null ? VS2ReflectionHelper.getShipAABB(ship) : null;
        if (aabb == null) return fallback;
        Vec3 pos = m.position();
        Vec3 c = aabb.getCenter();
        double hx = c.x - pos.x;
        double hz = c.z - pos.z;
        double hn = Math.hypot(hx, hz);
        if (hn < 1.0) return fallback;
        Vec3 v = m.getDeltaMovement().scale(20.0);
        double closing = (v.x * hx + v.z * hz) / hn;
        if (closing > 8.0) return (float) closing;
        return fallback;
    }

    private static Entity findOwnedMunition(Pending p) {
        Set<Integer> taken = new HashSet<>();
        for (Pending o : PENDING.values()) {
            if (o != null && o != p && o.munitionId > 0) taken.add(o.munitionId);
        }
        Entity[] found = {null};
        double[] best = {Double.MAX_VALUE};
        Vec3 hint = p.lastMunitionPos;
        if (hint == null && p.rackPos != null) {
            hint = com.yourname.radaraddon.bread.procedures.RackVsLaunch.rackWorldCenter(p.level, p.rackPos);
        }
        if (hint == null && p.fcrPos != null) {
            hint = VsShipCache.getRadarWorldPos(p.level, p.fcrPos);
        }
        Vec3 from = hint;
        try {
            WeaponFlightChunkSupport.forEachAlive(p.level, e -> {
                if (e == null || !e.isAlive() || taken.contains(e.getId())) return;
                if (!looksLikeMunition(e)) return;
                if (p.targetId != 0L) {
                    long tid = e.getPersistentData().getLong("target_ship");
                    if (tid == 0L) tid = e.getPersistentData().getLong("ai_target_ship");
                    if (tid != 0L && tid != p.targetId) return;
                }
                double d = from != null ? e.distanceToSqr(from) : 0;
                if (d < best[0]) {
                    best[0] = d;
                    found[0] = e;
                }
            });
        } catch (Throwable ignored) {
        }
        if (found[0] != null) return found[0];
        BlockPos near = p.rackPos != null ? p.rackPos : p.fcrPos;
        if (near != null) {
            Entity local = findMunitionNear(p.level, near, 32.0);
            if (local != null && !taken.contains(local.getId())) return local;
        }
        if (p.targetId != 0L) {
            Object ship = VS2ReflectionHelper.getShipById(p.level, p.targetId);
            AABB aabb = ship != null ? VS2ReflectionHelper.getShipAABB(ship) : null;
            if (aabb != null) {
                Entity nearTgt = findMunitionNearBox(p.level, aabb.inflate(96), p.targetId);
                if (nearTgt != null && !taken.contains(nearTgt.getId())) return nearTgt;
            }
        }
        return null;
    }

    private static Entity findMunitionNear(ServerLevel sl, BlockPos near, double inflate) {
        Vec3 w = com.yourname.radaraddon.bread.procedures.RackVsLaunch.rackWorldCenter(sl, near);
        AABB box = new AABB(w, w).inflate(inflate);
        return pickMunition(sl, box, 0L);
    }

    private static Entity findMunitionNearBox(ServerLevel sl, AABB box, long preferTargetShip) {
        return pickMunition(sl, box, preferTargetShip);
    }

    private static Entity pickMunition(ServerLevel sl, AABB box, long preferTargetShip) {
        Entity best = null;
        double bestD = Double.MAX_VALUE;
        Vec3 c = box.getCenter();
        for (Entity e : sl.getEntities((Entity) null, box, ent -> ent != null && ent.isAlive())) {
            if (!looksLikeMunition(e)) continue;
            if (preferTargetShip != 0) {
                long tid = e.getPersistentData().getLong("target_ship");
                if (tid == 0) tid = e.getPersistentData().getLong("ai_target_ship");
                if (tid != 0 && tid != preferTargetShip) continue;
            }
            double d = e.distanceToSqr(c);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    private static boolean looksLikeMunition(Entity e) {
        String n = e.getType().toShortString().toLowerCase();
        String cn = e.getClass().getSimpleName().toLowerCase();
        String s = n + " " + cn;
        if (s.contains("shrapnel") || s.contains("portableantimissile")) return false;
        return s.contains("missile") || s.contains("tanshe") || s.contains("jdam")
                || s.contains("cruise") || s.contains("agm") || s.contains("bomb")
                || s.contains("ground") || s.contains("torpedo") || s.contains("armmissile");
    }

    private static final class Pending {
        ServerLevel level;
        ServerPlayer player;
        BlockPos fcrPos;
        BlockPos rackPos;
        long targetId;
        String weaponLabel;
        int ticksLeft;
        int ticksTotal;
        int munitionId;
        UUID munitionUuid;
        double fireRange;
        float maxRange;
        float minRange;
        float cruiseSpeedMps;
        double closestSurfaceM;
        boolean everIntersect;
        boolean sawMunition;
        boolean munitionGone;
        boolean forceSettle;
        int goneTicks;
        Vec3 lastMunitionPos;
        Vec3 lastSeenPos;
        boolean waterSpent;
        float lastRemainSec;
        int lastProgressSyncTick;
    }
}
