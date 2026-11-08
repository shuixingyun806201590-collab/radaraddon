package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.AesaArrayBlock;
import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.client.screen.AirborneRadarScreen;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 机载 AESA 前向扇区线框：对准阵面 / 手持 / 开机 GUI / 刚放下时作示意，
 * 飞行中不常驻。自有 BufferBuilder，不碰全局 Tesselator / FAR_MESH。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class AesaBeamRenderer {

    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("aesa", 8192);
    private static final double NEAR_DIST = 96.0;
    private static final double FAN_LEN = 18.0;
    private static final int SEGMENTS = 14;
    private static final int MAX_FANS = 6;
    private static final int YARD_CHUNK_SPAN = 24;
    private static final long PLACE_GUIDE_MS = 8000L;
    private static final Map<BlockPos, Long> PLACE_GUIDE_UNTIL = new ConcurrentHashMap<>();

    private AesaBeamRenderer() {}

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        List<AesaArrayBlockEntity> arrays = collectNearby(mc);
        if (arrays.isEmpty()) return;
        if (!MESH.tryEnter()) return;

        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(-cam.x, -cam.y, -cam.z);
            Matrix4f mat = pose.last().pose();

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.lineWidth(2.0f);

            BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            for (AesaArrayBlockEntity be : arrays) {
                drawFan(buf, mat, be.worldCenter(), (float) be.headingDeg());
            }
            MESH.drawIfBuilding();
        } catch (Throwable t) {
            MESH.discardQuiet();
        } finally {
            try {
                RenderSystem.lineWidth(1.0f);
                RenderSystem.depthMask(true);
                RenderSystem.enableDepthTest();
                RenderSystem.enableCull();
                RenderSystem.disableBlend();
                pose.popPose();
            } catch (Throwable ignored) {
            }
            MESH.exit();
        }
    }

    private static List<AesaArrayBlockEntity> HUNT_CACHE = List.of();
    private static int huntCacheTick = Integer.MIN_VALUE;
    /** HUNT_CACHE 所属 level；换维/换档后旧 BE 立即作废，不等 5 tick */
    private static Level huntCacheLevel;

    /** 断线/退档：丢掉旧 ClientLevel 的 BE 引用。 */
    public static void forgetAll() {
        HUNT_CACHE = List.of();
        huntCacheTick = Integer.MIN_VALUE;
        huntCacheLevel = null;
        PLACE_GUIDE_UNTIL.clear();
    }

    /**
     * 没拿 AESA、没打开机载 GUI、没刚放下、没准星对着阵面时不要扫。
     * 旧逻辑每帧 getAllShips + 船坞 chunk 的全部 BE，港里不装雷达也会打 LOW。
     */
    private static List<AesaArrayBlockEntity> collectNearby(Minecraft mc) {
        pruneGuides();
        List<AesaArrayBlockEntity> out = new ArrayList<>(MAX_FANS);
        Set<BlockPos> seen = new HashSet<>();
        Level level = mc.level;
        if (level == null) return out;

        if (!PLACE_GUIDE_UNTIL.isEmpty()) {
            for (BlockPos p : PLACE_GUIDE_UNTIL.keySet()) {
                addAesa(level.getExistingBlockEntity(p), seen, out);
                if (out.size() >= MAX_FANS) return out;
            }
        }

        if (mc.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            addAesa(level.getExistingBlockEntity(bhr.getBlockPos()), seen, out);
            if (out.size() >= MAX_FANS) return out;
        }

        boolean hunt = mc.screen instanceof AirborneRadarScreen || holdingAesa(mc);
        if (!hunt) return out;

        int gt = (int) level.getGameTime();
        if (level != huntCacheLevel || Math.abs(gt - huntCacheTick) >= 5) {
            huntCacheLevel = level;
            huntCacheTick = gt;
            HUNT_CACHE = scanHunt(mc);
        }
        for (AesaArrayBlockEntity aesa : HUNT_CACHE) {
            addAesa(aesa, seen, out);
            if (out.size() >= MAX_FANS) break;
        }
        return out;
    }

    private static boolean holdingAesa(Minecraft mc) {
        if (mc.player == null) return false;
        ItemStack main = mc.player.getMainHandItem();
        ItemStack off = mc.player.getOffhandItem();
        return main.getItem() == RadarAddonMod.AESA_ARRAY_ITEM.get()
                || off.getItem() == RadarAddonMod.AESA_ARRAY_ITEM.get();
    }

    private static void addAesa(BlockEntity be, Set<BlockPos> seen, List<AesaArrayBlockEntity> out) {
        if (!(be instanceof AesaArrayBlockEntity aesa) || aesa.isRemoved()) return;
        // Folded or disabled fixed arrays are withdrawn from the directory; do not draw a scan fan for them.
        if (!aesa.isAntennaAvailable()) return;
        BlockPos key = aesa.getBlockPos();
        if (!seen.add(key)) return;
        out.add(aesa);
    }

    private static List<AesaArrayBlockEntity> scanHunt(Minecraft mc) {
        List<AesaArrayBlockEntity> out = new ArrayList<>(MAX_FANS);
        Set<BlockPos> seen = new HashSet<>();
        Level level = mc.level;
        Vec3 eye = mc.player.position();
        double range = mc.screen instanceof AirborneRadarScreen ? NEAR_DIST : 24.0;
        double maxSq = range * range;
        scanWorldBox(mc, level, eye.x - range, eye.z - range,
                eye.x + range, eye.z + range, eye, maxSq, seen, out);
        if (out.size() >= MAX_FANS) return out;
        if (!VS2ReflectionHelper.isVS2Present()) return out;
        for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
            if (out.size() >= MAX_FANS) break;
            if (!shipNearPlayer(ship, eye, maxSq)) continue;
            AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
            if (yard == null) continue;
            scanWorldBox(mc, level, yard.minX, yard.minZ, yard.maxX, yard.maxZ, eye, maxSq, seen, out);
        }
        return List.copyOf(out);
    }

    private static boolean shipNearPlayer(Object ship, Vec3 eye, double maxSq) {
        AABB world = VS2ReflectionHelper.getShipAABB(ship);
        if (world != null) {
            double cx = Math.max(world.minX, Math.min(eye.x, world.maxX));
            double cy = Math.max(world.minY, Math.min(eye.y, world.maxY));
            double cz = Math.max(world.minZ, Math.min(eye.z, world.maxZ));
            double dx = eye.x - cx, dy = eye.y - cy, dz = eye.z - cz;
            return dx * dx + dy * dy + dz * dz <= maxSq;
        }
        Vec3 sp = VS2ReflectionHelper.getShipPos(ship);
        return sp != null && sp.distanceToSqr(eye) <= maxSq;
    }

    private static void scanWorldBox(Minecraft mc, Level level, double minX, double minZ, double maxX, double maxZ,
                                     Vec3 eye, double maxSq, Set<BlockPos> seen,
                                     List<AesaArrayBlockEntity> out) {
        int minCx = ((int) Math.floor(minX) - 1) >> 4;
        int maxCx = ((int) Math.floor(maxX) + 1) >> 4;
        int minCz = ((int) Math.floor(minZ) - 1) >> 4;
        int maxCz = ((int) Math.floor(maxZ) + 1) >> 4;
        if (maxCx - minCx > YARD_CHUNK_SPAN) {
            int mid = (minCx + maxCx) >> 1;
            minCx = mid - (YARD_CHUNK_SPAN >> 1);
            maxCx = minCx + YARD_CHUNK_SPAN;
        }
        if (maxCz - minCz > YARD_CHUNK_SPAN) {
            int mid = (minCz + maxCz) >> 1;
            minCz = mid - (YARD_CHUNK_SPAN >> 1);
            maxCz = minCz + YARD_CHUNK_SPAN;
        }
        for (int cx = minCx; cx <= maxCx && out.size() < MAX_FANS; cx++) {
            for (int cz = minCz; cz <= maxCz && out.size() < MAX_FANS; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof AesaArrayBlockEntity aesa) || aesa.isRemoved()) continue;
                    BlockPos key = aesa.getBlockPos();
                    if (!seen.add(key)) continue;
                    Vec3 o = aesa.worldCenter();
                    if (o == null || o.distanceToSqr(eye) > maxSq) continue;
                    out.add(aesa);
                    if (out.size() >= MAX_FANS) return;
                }
            }
        }
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof Level level) || !level.isClientSide()) return;
        if (!(event.getPlacedBlock().getBlock() instanceof AesaArrayBlock)) return;
        PLACE_GUIDE_UNTIL.put(event.getPos().immutable(), System.currentTimeMillis() + PLACE_GUIDE_MS);
    }

    private static void pruneGuides() {
        if (PLACE_GUIDE_UNTIL.isEmpty()) return;
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<BlockPos, Long>> it = PLACE_GUIDE_UNTIL.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Long> e = it.next();
            if (e.getValue() == null || now >= e.getValue()) it.remove();
        }
    }

    private static void drawFan(BufferBuilder buf, Matrix4f mat, Vec3 o, float hdg) {
        if (o == null) return;
        float half = AesaArrayBlockEntity.FOV_HALF;
        float a0 = hdg - half;
        float a1 = hdg + half;
        Vec3 left = o.add(ScanContext.headingToDir(a0).scale(FAN_LEN));
        Vec3 right = o.add(ScanContext.headingToDir(a1).scale(FAN_LEN));
        float pulse = 0.42f + 0.16f * (float) Math.sin(System.currentTimeMillis() / 320.0);
        line(buf, mat, o, left, 0.2f, 0.85f, 1f, pulse);
        line(buf, mat, o, right, 0.2f, 0.85f, 1f, pulse);
        Vec3 prev = left;
        for (int i = 1; i <= SEGMENTS; i++) {
            float a = a0 + (a1 - a0) * (i / (float) SEGMENTS);
            Vec3 p = o.add(ScanContext.headingToDir(a).scale(FAN_LEN));
            line(buf, mat, prev, p, 0.15f, 0.7f, 1f, pulse * 0.8f);
            prev = p;
        }
        for (int i = 0; i < 5; i++) {
            float a = a0 + (a1 - a0) * (i / 4f);
            Vec3 p = o.add(ScanContext.headingToDir(a).scale(FAN_LEN * 0.7));
            line(buf, mat, o, p, 0.18f, 0.55f, 0.9f, pulse * 0.45f);
        }
    }

    private static void line(BufferBuilder buf, Matrix4f mat, Vec3 a, Vec3 b,
                             float r, float g, float bl, float alpha) {
        buf.vertex(mat, (float) a.x, (float) a.y, (float) a.z).color(r, g, bl, alpha).endVertex();
        buf.vertex(mat, (float) b.x, (float) b.y, (float) b.z).color(r, g, bl, alpha).endVertex();
    }
}
