package com.yourname.radaraddon.server;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.ShipLodOccupancyPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

/**
 * 服务端采样船坞占用并同步给远距玩家，使从未靠近的客户端也能看到真实船 LOD / 移动。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShipLodOccupancyServer {

    private static final Logger LOGGER = LogManager.getLogger("radaraddon/ShipLod");
    /** 单船采样上限。过大 AABB（新刷 AI 船常见）会把 world tick 卡死。 */
    private static final int MAX_CELLS = 24_000;
    private static final int MAX_STEP = 32;
    private static final int MAX_SPAN_XZ = 640;
    private static final int MAX_SPAN_Y = 320;
    private static final int MAX_CAPTURES_PER_PULSE = 1;
    private static final Map<Long, ShipLodOccupancySnap> CACHE = new HashMap<>();
    private static int tick;
    private static int capturesThisPulse;
    private static volatile boolean disabled;

    private ShipLodOccupancyServer() {}

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (disabled) return;
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        // 稍后一点再推，等 VS 船列表就绪
        sp.getServer().execute(() -> {
            try {
                syncToPlayer(sp, true);
            } catch (Throwable t) {
                disable("login sync", t);
            }
        });
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (disabled) return;
        if (event.phase != TickEvent.Phase.END) return;
        if (++tick % 40 != 0) return; // 2s
        MinecraftServer server = event.getServer();
        if (server == null) return;
        try {
            long now = System.currentTimeMillis();
            CACHE.values().removeIf(snap -> {
                long age = now - snap.builtAtMs;
                return age < 0 || age >= (snap.packet == null ? skipTtlMs(snap) : 8_000L);
            });
            capturesThisPulse = 0;
            for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
                syncToPlayer(sp, false);
            }
        } catch (Throwable t) {
            disable("server tick", t);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        CACHE.clear();
        capturesThisPulse = tick = 0;
        disabled = false;
    }

    private static void disable(String where, Throwable t) {
        disabled = true;
        LOGGER.error("Ship LOD occupancy sync failed at {}; disabled for this session", where, t);
    }

    public static void syncToPlayer(ServerPlayer player, boolean force) {
        if (player == null || player.serverLevel() == null) return;
        if (!VS2ReflectionHelper.isVS2Present()) return;

        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition(1f);
        double maxR = syncRangeBlocks();
        double maxR2 = maxR * maxR;
        long now = System.currentTimeMillis();

        int sent = 0;
        for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
            if (sent >= 20) break;
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id == 0L) continue;
            Vec3 center = VS2ReflectionHelper.getShipPos(ship);
            if (center == null) continue;
            double distSq = center.distanceToSqr(eye);
            if (distSq > maxR2) continue;
            // 很近时客户端自己能扫船坞，可少发
            double dist = Math.sqrt(distSq);
            if (!force && dist < 220.0) continue;

            AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
            if (yard == null) continue;
            long ySig = yardSig(yard);

            ShipLodOccupancySnap cached = CACHE.get(id);
            ShipLodOccupancyPacket pkt = null;
            if (cached != null && cached.yardSig == ySig) {
                if (cached.packet != null && (now - cached.builtAtMs) < 8000L && cached.solidCount >= 40) {
                    pkt = cached.packet;
                } else if (cached.packet == null && (now - cached.builtAtMs) < skipTtlMs(cached)) {
                    continue;
                }
            }
            if (pkt == null) {
                pkt = captureOrSkip(level, ship, id, yard, ySig, now);
                if (pkt == null) continue;
            }

            RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), pkt);
            sent++;
        }
    }

    private static double syncRangeBlocks() {
        double r = CombatRangeConfig.vsShipVisual();
        try {
            Class<?> cfgCl = Class.forName("org.valkyrienskies.core.impl.config.VSCoreConfig");
            Object server = cfgCl.getField("SERVER").get(null);
            if (server != null) {
                for (String name : new String[]{"getShipLoadDistance", "getShipLoad"}) {
                    try {
                        Object v = server.getClass().getMethod(name).invoke(server);
                        if (v instanceof Number n) {
                            r = Math.max(r, n.doubleValue());
                            break;
                        }
                    } catch (NoSuchMethodException ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        // DH 512 区块半径 ≈ 8192；专用服无客户端 DH 同步时也要覆盖远距进服
        return Math.max(r, 8192.0);
    }

    private static long yardSig(AABB yard) {
        return (Double.doubleToLongBits(yard.minX) * 31)
                ^ (Double.doubleToLongBits(yard.maxX) * 37)
                ^ (Double.doubleToLongBits(yard.minY) * 41)
                ^ (Double.doubleToLongBits(yard.maxY) * 43)
                ^ (Double.doubleToLongBits(yard.minZ) * 47)
                ^ (Double.doubleToLongBits(yard.maxZ) * 53);
    }

    private static long skipTtlMs(ShipLodOccupancySnap snap) {
        return snap != null && snap.solidCount < 0 ? 60_000L : 12_000L;
    }

    @Nullable
    private static ShipLodOccupancyPacket captureOrSkip(
            ServerLevel level, Object ship, long shipId, AABB yard, long ySig, long now) {
        int minX = (int) Math.floor(yard.minX);
        int minY = (int) Math.floor(yard.minY);
        int minZ = (int) Math.floor(yard.minZ);
        int maxX = (int) Math.ceil(yard.maxX);
        int maxY = (int) Math.ceil(yard.maxY);
        int maxZ = (int) Math.ceil(yard.maxZ);
        int spanX = Math.max(0, maxX - minX);
        int spanY = Math.max(0, maxY - minY);
        int spanZ = Math.max(0, maxZ - minZ);
        if (spanX > MAX_SPAN_XZ || spanZ > MAX_SPAN_XZ || spanY > MAX_SPAN_Y) {
            CACHE.put(shipId, new ShipLodOccupancySnap(ySig, -1, null, now));
            return null;
        }
        int step = 2;
        int nx = Math.max(1, (spanX + step - 1) / step);
        int ny = Math.max(1, (spanY + step - 1) / step);
        int nz = Math.max(1, (spanZ + step - 1) / step);
        while (nx * (long) ny * nz > MAX_CELLS && step < MAX_STEP) {
            step++;
            nx = Math.max(1, (spanX + step - 1) / step);
            ny = Math.max(1, (spanY + step - 1) / step);
            nz = Math.max(1, (spanZ + step - 1) / step);
        }
        if (nx * (long) ny * nz > MAX_CELLS) {
            CACHE.put(shipId, new ShipLodOccupancySnap(ySig, -1, null, now));
            return null;
        }
        if (capturesThisPulse >= MAX_CAPTURES_PER_PULSE) {
            return null;
        }
        capturesThisPulse++;
        ShipLodOccupancyPacket pkt = capture(level, ship, shipId, yard, ySig,
                minX, minY, minZ, step, nx, ny, nz);
        if (pkt == null || pkt.solidCount < 24) {
            CACHE.put(shipId, new ShipLodOccupancySnap(ySig, 0, null, now));
            return null;
        }
        CACHE.put(shipId, new ShipLodOccupancySnap(ySig, pkt.solidCount, pkt, now));
        return pkt;
    }

    private static ShipLodOccupancyPacket capture(
            ServerLevel level, Object ship, long shipId, AABB yard, long ySig,
            int minX, int minY, int minZ, int step, int nx, int ny, int nz) {

        int total = nx * ny * nz;
        BitSet solid = new BitSet(total);
        BitSet detail = new BitSet(total);
        int[] rgbFull = new int[total];
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int solidCount = 0;
        int detailCount = 0;
        double ySpan = Math.max(1.0, yard.maxY - yard.minY);

        // A Level read can still synchronously request FULL after isLoaded. Snapshot
        // each shipyard chunk (including missing ones) only once for this capture.
        int x0 = minX >> 4, z0 = minZ >> 4;
        int width = ((minX + (nx - 1) * step) >> 4) - x0 + 1;
        int depth = ((minZ + (nz - 1) * step) >> 4) - z0 + 1;
        LevelChunk[] ready = new LevelChunk[width * depth];
        for (int cx = 0; cx < width; cx++) {
            for (int cz = 0; cz < depth; cz++) {
                ready[cx * depth + cz] = level.getChunkSource().getChunkNow(cx + x0, cz + z0);
            }
        }
        for (int ix = 0; ix < nx; ix++) {
            int x = minX + ix * step;
            int row = ((x >> 4) - x0) * depth;
            for (int iz = 0; iz < nz; iz++) {
                int z = minZ + iz * step;
                LevelChunk chunk = ready[row + ((z >> 4) - z0)];
                if (chunk == null) continue;
                for (int iy = 0; iy < ny; iy++) {
                    int y = minY + iy * step;
                    if (level.isOutsideBuildHeight(y)) continue;
                    cursor.set(x, y, z);
                    BlockState st = chunk.getBlockState(cursor);
                    if (st.isAir()) continue;
                    Object owner = VS2ReflectionHelper.getShipManagingPos(level, cursor);
                    if (owner == null || VS2ReflectionHelper.getShipId(owner) != shipId) continue;
                    int idx = (ix * ny + iy) * nz + iz;
                    solid.set(idx);
                    double yRel = ((y + step * 0.5) - yard.minY) / ySpan;
                    int col = mapColor(st, level, cursor, yRel);
                    rgbFull[idx] = col;
                    if (looksDetail(st)) {
                        detail.set(idx);
                        detailCount++;
                    }
                    solidCount++;
                }
            }
        }
        if (solidCount < 24) return null;

        // 压缩：只传实心格颜色，按 set bit 顺序
        int[] rgbPacked = new int[solidCount];
        int pi = 0;
        for (int i = solid.nextSetBit(0); i >= 0; i = solid.nextSetBit(i + 1)) {
            rgbPacked[pi++] = rgbFull[i];
        }

        return new ShipLodOccupancyPacket(
                shipId, minX, minY, minZ, step, nx, ny, nz, ySig,
                solid.toByteArray(), detail.toByteArray(), rgbPacked,
                solidCount, detailCount);
    }

    private static boolean looksDetail(BlockState st) {
        var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock());
        if (id == null) return false;
        String ns = id.getNamespace();
        String path = id.getPath();
        return ns.contains("createbigcannons") || ns.startsWith("taov")
                || path.contains("cannon") || path.contains("turret") || path.contains("barrel");
    }

    private static int mapColor(BlockState st, ServerLevel level, BlockPos pos, double yRel) {
        try {
            var mc = st.getMapColor(level, pos);
            if (mc != null && mc != net.minecraft.world.level.material.MapColor.NONE && mc.col != 0) {
                int rgb = mc.col & 0xFFFFFF;
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                int lum = (r * 3 + g * 4 + b) / 8;
                if (lum < 40) return 0x5A626C;
                return rgb;
            }
        } catch (Throwable ignored) {
        }
        if (yRel < 0.38) return 0x8A4A42;
        if (yRel < 0.55) return 0x7A848E;
        return 0x8490A0;
    }
}
