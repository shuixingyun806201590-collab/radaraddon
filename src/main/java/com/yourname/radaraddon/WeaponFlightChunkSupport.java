package com.yourname.radaraddon;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.bread.BombFallAudio;
import com.yourname.radaraddon.network.LaserPodMunitionSpawnPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Comparator;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 面包导弹/航弹/火箭/鱼雷等在未加载区块继续飞行（对齐 CBC+RPL 思路）。
 * <ul>
 *   <li>不再排 RitchiesProjectileLib.queueForceLoad：它在 CBC 的世界 tick 里同步加载/生成区块（10-24 hitch：CBCCommonForgeEvents.onServerWorldTick
 *       占服务端 26%，单 tick 1.1-1.4 s，栈底 beforeAwaitChunk + 流体生成）。只用下面的 TicketType 票（含前瞻格），区块异步加载</li>
 *   <li>TicketType 半径 4 → 中心 9×9 能 entity-tick，高速弹跨块不会被卸掉</li>
 *   <li>出生立刻挂票，不按 tick / 离开发射船再等</li>
 *   <li>卸到区块（UNLOADED_TO_CHUNK）时保留票，等 C2ME/票把块拉回来。已经超包线的导弹摘票，不再拉回来跳</li>
 *   <li>不处理 CBC / CBCMS Dual / TAOV 炮弹：它们走 RPL+VS 默认拖船坞。2026-09-03 Spark
 *       Dual 被当成 chunkload 后每 tick {@code getChunk} 把专用服区块 2.7 万拉到 6.5 万、单 tick 4s</li>
 *   <li>半径内任何船坞体素格都不挂/摘票，只查中心会卸掉旁边船体</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WeaponFlightChunkSupport {

    public static final TagKey<EntityType<?>> CHUNKLOAD_WEAPONS = TagKey.create(
            Registries.ENTITY_TYPE, new ResourceLocation(RadarAddonMod.MOD_ID, "chunkload_weapons"));

    private static final TicketType<ChunkPos> TICKET = TicketType.create(
            "radaraddon_wpnfly",
            Comparator.comparingLong(ChunkPos::toLong),
            40
    );
    /** 4 → ticket level 29；dist≤2 仍是 31，高速弹跨 2 格仍能 entity-tick。 */
    private static final int RADIUS = 4;
    /**
     * 下落航弹：半径 2 → ticket level 31，中心格仍 entity-tick；5×5 加载而不是导弹的 9×9。
     * 禁止改成 1（level 32 只 block-tick，弹会冻在空中）。
     */
    private static final int BOMB_RADIUS = 2;
    /** 实体暂时不在（C2ME 异步/跨块）时继续挂票，不立刻当死。 */
    private static final int MISSING_GRACE = 200;

    // The same UUID may rejoin another dimension before the original level drains its tickets.
    private static final Map<ServerLevel, Map<UUID, WeaponFlightTrack>> TRACKS =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static Map<UUID, WeaponFlightTrack> tracks(ServerLevel level) {
        return TRACKS.computeIfAbsent(level, k -> new ConcurrentHashMap<>());
    }

    /** per dimKey: [addsThisTick, dropsThisTick] */
    private static final Map<Integer, int[]> TICK_IO = new ConcurrentHashMap<>();


    private WeaponFlightChunkSupport() {}

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        Entity e = event.getEntity();
        if (e.getPersistentData().getBoolean("radaraddonLogicalMunition")) return;
        if (!isChunkloadWeapon(e)) return;
        BreadMissileVsSafety.snapOldTransform(e);
        e.yRotO = e.getYRot();
        e.xRotO = e.getXRot();
        if (event.getLevel().isClientSide) return;
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        if (spentBorderMissile(e)) {
            WeaponFlightTrack old = tracks(sl).remove(e.getUUID());
            if (old != null) dropTicket(sl, old);
            e.discard();
            return;
        }
        pulse(sl, e);
        notifyOwnerRoster(e, true);
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        Entity e = event.getEntity();
        UUID id = e.getUUID();
        WeaponFlightTrack t = tracks(sl).get(id);
        // Section callbacks run inside visibility updates. Only record intent until level tick end.
        if (e.getPersistentData().getBoolean("radaraddonRepresentationTransfer")
                || e instanceof com.yourname.radaraddon.grapple.GrappleHookProjectile hook && hook.anchored()) {
            deferDrop(t);
            return;
        }
        if (t == null && !isChunkloadWeapon(e)) return;
        Entity.RemovalReason reason = e.getRemovalReason();
        if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK
                || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER) {
            if (spentBorderMissile(e) || e.getPersistentData().getBoolean("radaraddonLogicalMunition")
                    || com.yourname.radaraddon.world.ChunkFreeWeapons.skipTickets(e)) {
                deferDrop(t);
                return;
            }
            if (t == null) t = tracks(sl).computeIfAbsent(id, k -> new WeaponFlightTrack());
            if (t.pendingDrop) return;
            t.dimKey = System.identityHashCode(sl.dimension());
            Vec3 motion = e.getDeltaMovement();
            t.x = e.getX();
            t.y = e.getY();
            t.z = e.getZ();
            t.vx = motion.x;
            t.vz = motion.z;
            t.bombLike = bombLike(e);
            t.fallingBomb = BombFallAudio.isBombClass(e);
            t.missing = 0;
            t.pendingPulse = true;
            return;
        }
        deferDrop(t);
        if (reason == Entity.RemovalReason.DISCARDED || reason == Entity.RemovalReason.KILLED) {
            MissileChaseChunkSupport.notifyDestroyed(sl, e.getId(), true);
            notifyOwnerRoster(e, false);
        }
    }

    private static void deferDrop(WeaponFlightTrack t) {
        if (t == null) return;
        t.pendingPulse = false;
        t.pendingDrop = true;
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel sl)) return;
        tickLevel(sl);
    }

    public static String report(ServerLevel level) {
        if (level == null) return "AGM票=0";
        int dimKey = System.identityHashCode(level.dimension());
        int tickets = 0, bomb = 0, missile = 0, pending = 0, cells = 0;
        for (WeaponFlightTrack t : tracks(level).values()) {
            if (t.dimKey != dimKey) continue;
            if (t.ticket != null) {
                tickets++;
                if (t.bombLike) bomb++;
                else missile++;
                int d = 2 * t.radius + 1;
                cells += d * d;
            }
            if (t.delayDrop != null) pending++;
        }
        int[] io = TICK_IO.get(dimKey);
        int adds = io == null ? 0 : io[0];
        int drops = io == null ? 0 : io[1];
        return "AGM票=" + tickets + "/弹" + missile + "/航弹" + bomb
                + "/覆盖格" + cells + "/本tick加" + adds + "/放" + drops + "/延迟" + pending;
    }

    public static void tickLevel(ServerLevel level) {
        if (level == null) return;
        int dimKey = System.identityHashCode(level.dimension());
        TICK_IO.put(dimKey, new int[]{0, 0});
        long now = level.getGameTime();
        var active = tracks(level);
        Map<ChunkPos, Integer> claims = null;
        Iterator<Map.Entry<UUID, WeaponFlightTrack>> it = active.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, WeaponFlightTrack> en = it.next();
            WeaponFlightTrack t = en.getValue();
            if (t.dimKey != dimKey) continue;
            if (t.pendingDrop) {
                if (active.size() > 1 && (t.ticket != null || t.delayDrop != null)) {
                    if (claims == null) claims = WeaponFlightTrack.claims(active.values());
                    t.detachShared(claims);
                }
                dropTicket(level, t);
                it.remove();
                continue;
            }
            boolean resume = t.pendingPulse;
            t.pendingPulse = false;
            flushDelay(level, t, false, now);
            Entity e = level.getEntity(en.getKey());
            if (e != null && !isChunkloadWeapon(e)) {
                dropTicket(level, t);
                it.remove();
                continue;
            }
            if (e != null && e.isAlive() && !isStuck(e)) {
                t.missing = 0;
                if (hoverExpired(e, t)) {
                    it.remove();
                    dropTicket(level, t);
                    e.discard();
                    continue;
                }
                pulse(level, e);
                continue;
            }
            if (e != null && isStuck(e)) {
                dropTicket(level, t);
                it.remove();
                continue;
            }
            t.missing++;
            if (resume || (t.held && t.ticket != null)) {
                holdAt(level, t, null, t.x, t.y, t.z, t.vx, t.vz);
            }
            Entity again = level.getEntity(en.getKey());
            if (again != null && again.isAlive() && !isStuck(again)) {
                t.missing = 0;
                if (hoverExpired(again, t)) {
                    it.remove();
                    dropTicket(level, t);
                    again.discard();
                    continue;
                }
                pulse(level, again);
                continue;
            }
            if (t.missing >= MISSING_GRACE) {
                dropTicket(level, t);
                it.remove();
            }
        }
    }

    public static boolean isChunkloadWeapon(Entity e) {
        if (e == null) return false;
        if (e instanceof com.yourname.radaraddon.bread.entity.MortartansheEntity m && m.isSiegeRound()) return false;
        if (BreadMissileVsSafety.isFlameProjectile(e) || BreadMissileVsSafety.isDecoyProjectile(e)) return false;
        // Dual 有 RPL，绝不能再进本模组票/getChunk（AI 船开火后会把世界 tick 卡死）。
        if (isCbcmsDualCannon(e)) return false;
        if (!isRadaraddonEntity(e)) return false;
        if (e.getType().is(CHUNKLOAD_WEAPONS)) return true;
        String n = e.getType().toShortString().toLowerCase();
        if (n.contains("shell") || n.contains("cannon") || n.contains("autocannon")) return false;
        return n.contains("missile") || n.contains("bomb") || n.contains("torpedo")
                || n.contains("rocket") || n.contains("jdam") || n.contains("agm")
                || n.contains("cruise") || n.contains("shrapnel")
                || n.contains("countermeasure") || n.contains("tv_guided") || n.contains("tanshe")
                || n.contains("landing_pod");
    }

    /**
     * 钉世界开关。2026-09-02 用户点名全部回滚：CBC / TAOV / 本模组弹都走 VS 默认拖进船坞。
     * 方法保留以免对方会话符号对不上；不要再改回 true。
     */
    public static boolean shouldPinWorldFlight(Entity e) {
        return false;
    }

    private static boolean isRadaraddonEntity(Entity e) {
        if (e == null) return false;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return id != null && RadarAddonMod.MOD_ID.equals(id.getNamespace());
    }

    private static boolean isCbcmsDualCannon(Entity e) {
        return e != null && e.getClass().getName().contains("cbcmoreshells.munitions.dual_cannon");
    }

    /** 给发射者客户端维护 MITL 在途花名册；鱼雷/诱饵不进。 */
    private static boolean looksMitlable(Entity e) {
        if (e == null) return false;
        String n = (e.getType().toShortString() + " " + e.getClass().getSimpleName()).toLowerCase();
        if (BreadMissileVsSafety.isFlameProjectile(e) || BreadMissileVsSafety.isDecoyProjectile(e)) return false;
        if (n.contains("torpedo") || n.contains("countermeasure") || n.contains("shrapnel")
                || n.contains("decoy") || n.contains("flare") || n.contains("chaff")) {
            return false;
        }
        if (e instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity om) {
            byte g = om.getPersistentData().getByte(
                    com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.NBT_GUIDE);
            if (g != (byte) com.yourname.radaraddon.ordnance.OrdinanceKind.GUIDE_LASER.ordinal()) {
                return false;
            }
        }
        return n.contains("missile") || n.contains("rocket") || n.contains("guided")
                || n.contains("jdam") || n.contains("bomb") || n.contains("tanshe")
                || n.contains("cruise") || n.contains("agm") || n.contains("arm")
                || n.contains("penetrat") || n.contains("antitank") || n.contains("tv_guided");
    }

    private static void notifyOwnerRoster(Entity e, boolean alive) {
        if (e == null || !looksMitlable(e)) return;
        if (!alive && e.level() instanceof ServerLevel sl) {
            // Owner, pod operator or both: rack launches have no projectile owner.
            com.yourname.radaraddon.network.MitlRosterNotice.gone(sl, e.getUUID(), e, null);
            return;
        }
        if (!(e instanceof Projectile p)) return;
        if (!(p.getOwner() instanceof ServerPlayer sp)) return;
        int id = alive ? e.getId() : -1;
        try {
            RadarAddonNetwork.sendToClient(sp, new LaserPodMunitionSpawnPacket(id, e.getUUID()));
        } catch (Throwable ignored) {
        }
    }

    /** 超包线的导弹被卸进区块后不再续票。位置弹回内侧时 NBT 仍算超距。 */
    private static boolean spentBorderMissile(Entity e) {
        if (!borderMissile(e)) return false;
        if (e.getPersistentData().getBoolean(
                com.yourname.radaraddon.munition.MissileBurnout.NBT_ENV_SPENT)) {
            return true;
        }
        if (!e.getPersistentData().contains(com.yourname.radaraddon.combat.MunitionFlightBudget.NBT_LX)) {
            return false;
        }
        return com.yourname.radaraddon.munition.MissileBurnout.overRange(e, 0);
    }

    /**
     * 还在世界上、但两秒内几乎没挪窝。水平或垂直净位移超过 4 格都算在飞，
     * 垂发先直着爬不会被拆。炸弹、巡航、鱼雷、水雷不看。
     * 弹道导弹点火坐架再三次方离架，两秒挪不到 4 格，这段不拆。
     */
    private static boolean hoverExpired(Entity e, WeaponFlightTrack t) {
        // A parked wingman shares the flight ticket tag, but holding station is not a stuck missile.
        if (e instanceof com.yourname.radaraddon.wingman.LoyalWingmanEntity
                || !borderMissile(e) || AamDropSafe.inFreefall(e) || AamDropSafe.isDud(e) || ordinanceCrawling(e)) {
            t.anchorSet = false;
            t.stillTicks = 0;
            return false;
        }
        if (!t.anchorSet) {
            stampHover(t, e);
            return false;
        }
        double dx = e.getX() - t.anchorX;
        double dy = e.getY() - t.anchorY;
        double dz = e.getZ() - t.anchorZ;
        if (dx * dx + dz * dz >= 16.0 || dy * dy >= 16.0) {
            stampHover(t, e);
            return false;
        }
        t.stillTicks++;
        return t.stillTicks >= 40;
    }

    /** 弹道导弹离架爬行还没结束。计时从离架安全窗之后再开始。 */
    private static boolean ordinanceCrawling(Entity e) {
        if (!(e instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity)) return false;
        return e.tickCount < com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight.airborneSafeTicks(e);
    }

    private static void stampHover(WeaponFlightTrack t, Entity e) {
        t.anchorX = e.getX();
        t.anchorY = e.getY();
        t.anchorZ = e.getZ();
        t.stillTicks = 0;
        t.anchorSet = true;
    }

    /** 本模组会跟着飞的导弹。巡航、炸弹、鱼雷、水雷、火箭巢仍走原来的票。 */
    private static boolean borderMissile(Entity e) {
        if (e == null || !isChunkloadWeapon(e) || exemptBorderKill(e)) return false;
        String n = e.getType().toShortString().toLowerCase();
        if (n.contains("rocket") && !n.contains("missile")) return false;
        return true;
    }

    private static boolean exemptBorderKill(Entity e) {
        String n = (e.getType().toShortString() + " " + e.getClass().getSimpleName()).toLowerCase();
        return n.contains("bomb") || n.contains("jdam") || n.contains("nuclear") || n.contains("nuke")
                || n.contains("cruise") || n.contains("torpedo") || n.contains("mine")
                || n.contains("shrapnel") || n.contains("countermeasure") || n.contains("decoy")
                || n.contains("flare") || n.contains("chaff") || n.contains("landing_pod");
    }

    private static boolean isStuck(Entity e) {
        if (e == null) return true;
        if (e instanceof com.yourname.radaraddon.grapple.GrappleHookProjectile hook) return hook.anchored();   // GRP-1: anchored = done flying
        if (BombDropSafe.blockDetonation(e) || BombDropSafe.shouldBlockDiscard(e)) return false;
        String n = e.getClass().getName().toLowerCase();
        if (n.contains("nuclear") || n.contains("nuke")
                || n.contains("bomb") || n.contains("jdam")
                || n.contains("cruise")) {
            return false;
        }
        if (e instanceof AbstractArrow) {
            return e.onGround() && e.getDeltaMovement().lengthSqr() < 1.0E-4;
        }
        return false;
    }

    /** 当前维度仍在跟踪的飞行弹药。 */
    public static void forEachAlive(ServerLevel level, java.util.function.Consumer<Entity> consumer) {
        if (level == null || consumer == null) return;
        int dimKey = System.identityHashCode(level.dimension());
        for (Map.Entry<UUID, WeaponFlightTrack> en : tracks(level).entrySet()) {
            if (en.getValue().dimKey != dimKey) continue;
            Entity e = level.getEntity(en.getKey());
            if (e != null && e.isAlive()) consumer.accept(e);
        }
    }

    public static void pulse(ServerLevel level, Entity entity) {
        if (level == null || entity == null) return;
        if (entity.getPersistentData().getBoolean("radaraddonLogicalMunition")) {
            forget(level, entity.getUUID());
            return;
        }
        if (!isChunkloadWeapon(entity)) return;
        WeaponFlightTrack t = tracks(level).computeIfAbsent(entity.getUUID(), k -> new WeaponFlightTrack());
        t.dimKey = System.identityHashCode(level.dimension());
        t.pendingDrop = false;
        t.pendingPulse = false;
        t.missing = 0;
        if (com.yourname.radaraddon.world.ChunkFreeWeapons.skipTickets(entity)) {
            dropTicket(level, t);
            t.held = false;
            return;
        }
        holdAt(level, t, entity, entity.getX(), entity.getY(), entity.getZ(),
                entity.getDeltaMovement().x, entity.getDeltaMovement().z);
    }

    /** 航弹落点离所有玩家都太远时不要 force-load，否则坏坐标会在主线程生成区块把世界 tick 卡死。 */
    private static boolean playerNear(ServerLevel level, double x, double y, double z, double blocks) {
        if (level == null) return false;
        double r2 = blocks * blocks;
        for (ServerPlayer p : level.players()) {
            if (p != null && p.distanceToSqr(x, y, z) <= r2) return true;
        }
        return false;
    }

    private static boolean bombLike(Entity e) {
        if (e == null) return false;
        if (BombFallAudio.isBombClass(e)) return true;
        if (e instanceof com.yourname.radaraddon.wingman.LoyalWingmanEntity) return false;
        String n = (e.getType().toShortString() + " " + e.getClass().getSimpleName()).toLowerCase();
        return n.contains("airmine") || n.contains("minedispenser") || n.contains("glide");
    }

    private static int trackRadius(WeaponFlightTrack t) {
        return t != null && t.radius > 0 ? t.radius : RADIUS;
    }

    private static void holdAt(ServerLevel level, WeaponFlightTrack t, Entity entity,
                               double x, double y, double z, double vx, double vz) {
        if (!Double.isFinite(x) || !Double.isFinite(z)) return;
        if (Math.abs(x) > 3.0e7 || Math.abs(z) > 3.0e7) return;
        if (entity != null) {
            t.bombLike = bombLike(entity);
            t.fallingBomb = BombFallAudio.isBombClass(entity);
        }
        if (t.fallingBomb) {
            if (!playerNear(level, x, y, z, 1536.0)) return;
            double h2 = vx * vx + vz * vz;
            if (h2 > 16.0 * 16.0) {
                double s = 16.0 / Math.sqrt(h2);
                vx *= s;
                vz *= s;
            }
        }
        int r = WeaponFlightTicketMath.radius(vx, vz, t.bombLike);
        var src = level.getChunkSource();
        int rawCx = Mth.floor(x) >> 4;
        int rawCz = Mth.floor(z) >> 4;
        // VS #1563：船坞块上 addRegionTicket 会卸掉一格碰撞。字段保留，不再 skip。
        t.skipShipyardReject = false;
        boolean worldLike = Math.abs(x) <= 8.0e6 && Math.abs(z) <= 8.0e6;
        int probeCx = worldLike ? rawCx : (t.ticket != null ? t.ticket.x : rawCx);
        int probeCz = worldLike ? rawCz : (t.ticket != null ? t.ticket.z : rawCz);
        long now = level.getGameTime();
        // 同 chunk：票 timeout=40，20 tick 刷一次；船坞坐标不要每 tick worldPosForFlightTicket。
        if (t.ticket != null && t.ticket.x == probeCx && t.ticket.z == probeCz && t.radius == r
                && now - t.lastHoldGameTime < 20L) {
            if (worldLike) {
                t.x = x;
                t.y = y;
                t.z = z;
            }
            t.vx = vx;
            t.vz = vz;
            t.held = true;
            return;
        }
        Vec3 world = VS2ReflectionHelper.worldPosForFlightTicket(level, x, y, z);
        if (world == null) {
            return;
        } else {
            x = world.x;
            y = world.y;
            z = world.z;
        }
        if (Math.abs(x) > 8.0e6 || Math.abs(z) > 8.0e6) return;
        int cx = Mth.floor(x) >> 4;
        int cz = Mth.floor(z) >> 4;
        t.x = x;
        t.y = y;
        t.z = z;
        t.vx = vx;
        t.vz = vz;

        ChunkPos center = new ChunkPos(cx, cz);
        if (t.ticket != null && t.ticket.x == center.x && t.ticket.z == center.z && t.radius == r) {
            t.held = true;
            if (now - t.lastHoldGameTime < 20L) {
                return;
            }
            t.lastHoldGameTime = now;
            src.addRegionTicket(TICKET, center, r, center, true);
            return;
        }
        boolean touchYard = VS2ReflectionHelper.chunkRegionTouchesShipyard(level, cx, cz, r);
        if (!t.skipShipyardReject && touchYard) return;

        double look = (t.skipShipyardReject || r > BOMB_RADIUS) ? 16.0 : 4.0;
        double lx = x + vx * look;
        double lz = z + vz * look;
        if (Double.isFinite(lx) && Double.isFinite(lz)) {
            Vec3 ahead = VS2ReflectionHelper.worldPosForFlightTicket(level, lx, y, lz);
            if (ahead != null) {
                int ncx = Mth.floor(ahead.x) >> 4;
                int ncz = Mth.floor(ahead.z) >> 4;
                if ((ncx != cx || ncz != cz)
                        && (t.skipShipyardReject
                        || !VS2ReflectionHelper.chunkRegionTouchesShipyard(level, ncx, ncz, 0))) {
                    // look-ahead: the next chunk gets its own async ticket instead of an RPL synchronous load
                    level.getChunkSource().addRegionTicket(TICKET, new ChunkPos(ncx, ncz), 1, new ChunkPos(ncx, ncz), true);
                }
            }
        }

        if (t.ticket != null && (t.ticket.x != center.x || t.ticket.z != center.z || t.radius != r)) {
            scheduleDelay(level, t, t.ticket, trackRadius(t), t.skipShipyardReject, now);
        }
        src.addRegionTicket(TICKET, center, r, center, true);
        noteAdd(level);
        t.ticket = center;
        t.radius = r;
        t.held = true;
        t.lastHoldGameTime = level.getGameTime();
    }

    /** Logical ammunition owns its own leases; transferring representation is not destruction. */
    public static void forget(ServerLevel level, UUID id) {
        if (level == null || id == null) return;
        var active = tracks(level);
        WeaponFlightTrack track = active.get(id);
        if (track != null && !track.pendingDrop && active.remove(id, track)) dropTicket(level, track);
    }

    private static void dropTicket(ServerLevel level, WeaponFlightTrack t) {
        if (level == null || t == null) return;
        flushDelay(level, t, true, level.getGameTime());
        if (t.ticket == null) return;
        dropTicketAt(level, t.ticket, trackRadius(t), t.skipShipyardReject);
        noteDrop(level);
        t.ticket = null;
    }

    private static void scheduleDelay(ServerLevel level, WeaponFlightTrack t, ChunkPos pos, int radius,
                                      boolean ignoreShipyard, long now) {
        flushDelay(level, t, true, now);
        t.delayDrop = pos;
        t.delayDropRadius = radius;
        t.delayDropIgnoreYard = ignoreShipyard;
        t.delayDropAt = now + 1L;
    }

    private static void flushDelay(ServerLevel level, WeaponFlightTrack t, boolean force, long now) {
        if (t == null || t.delayDrop == null) return;
        if (!force && t.delayDropAt > now) return;
        dropTicketAt(level, t.delayDrop, t.delayDropRadius, t.delayDropIgnoreYard);
        noteDrop(level);
        t.delayDrop = null;
    }

    private static void noteAdd(ServerLevel level) {
        int[] io = TICK_IO.get(System.identityHashCode(level.dimension()));
        if (io != null) io[0]++;
    }

    private static void noteDrop(ServerLevel level) {
        int[] io = TICK_IO.get(System.identityHashCode(level.dimension()));
        if (io != null) io[1]++;
    }

    private static void dropTicketAt(ServerLevel level, ChunkPos pos, int radius, boolean ignoreShipyard) {
        if (level == null || pos == null) return;
        int r = radius > 0 ? radius : RADIUS;
        if (!ignoreShipyard && VS2ReflectionHelper.chunkRegionTouchesShipyard(level, pos.x, pos.z, r)) return;
        level.getChunkSource().removeRegionTicket(TICKET, pos, r, pos, true);
    }

}
