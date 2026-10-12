package com.yourname.radaraddon.client.worldmap;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * 一个已组装结构一张本地柱顶贴图。块集合没换就不重烤。
 * 重烤写完才换上，换上之前继续贴旧图。每帧四个角，不跳柱。
 * 独立顶层类，禁止内部类型。
 */
public final class WorldMapContraptionSheet {

    private static final int MAX_TEX = 1024;
    private static final int MAX_SLOTS = 64;
    private static final Map<Integer, WorldMapContraptionSlot> SLOTS = new HashMap<>();
    private static int rebakesLeft;

    private WorldMapContraptionSheet() {}

    public static void beginPass() {
        rebakesLeft = 1;
    }

    public static void clear() {
        for (WorldMapContraptionSlot slot : SLOTS.values()) release(slot);
        SLOTS.clear();
    }

    public static void forget(int entityId) {
        release(SLOTS.remove(entityId));
    }

    public static void draw(GuiGraphics g, AbstractContraptionEntity ace, WorldMapView view,
                            int mapX, int mapY, int mapW, int mapH, float pt, double ox, double oz) {
        if (g == null || ace == null || view == null) return;
        Contraption contraption = ace.getContraption();
        if (contraption == null) return;
        Map<BlockPos, StructureBlockInfo> blocks = contraption.getBlocks();
        if (blocks == null || blocks.isEmpty()) return;
        int fp = fingerprint(contraption, blocks);
        int id = ace.getId();
        WorldMapContraptionSlot slot = SLOTS.get(id);
        boolean fresh = slot == null || slot.tex == null;
        if (fresh || slot.fp != fp) {
            boolean allow = fresh || rebakesLeft > 0;
            if (allow) {
                if (!fresh) rebakesLeft--;
                WorldMapContraptionSlot neo = bake(id, contraption, blocks, fp);
                if (neo != null) {
                    release(slot);
                    try {
                        Minecraft.getInstance().getTextureManager().register(neo.loc, neo.tex);
                        neo.registered = true;
                    } catch (Throwable t) {
                        release(neo);
                        neo = null;
                    }
                    if (neo != null) {
                        SLOTS.put(id, neo);
                        evict(id);
                        slot = neo;
                    }
                }
            }
        }
        if (slot == null || slot.tex == null || slot.loc == null || !slot.registered) return;
        slot.lastUse = System.nanoTime();
        double yb = slot.midY + 0.5;
        Vec3 a = ace.toGlobalVector(new Vec3(slot.minX, yb, slot.minZ), pt);
        Vec3 b = ace.toGlobalVector(new Vec3(slot.maxX + 1, yb, slot.minZ), pt);
        Vec3 c = ace.toGlobalVector(new Vec3(slot.maxX + 1, yb, slot.maxZ + 1), pt);
        Vec3 d = ace.toGlobalVector(new Vec3(slot.minX, yb, slot.maxZ + 1), pt);
        if (a == null || b == null || c == null || d == null) return;
        net.minecraft.world.level.Level level = ace.level();
        net.minecraft.core.BlockPos hint = ace.blockPosition();
        if (level instanceof net.minecraft.client.multiplayer.ClientLevel client) {
            a = WorldMapContraptions.worldOf(client, hint, a);
            b = WorldMapContraptions.worldOf(client, hint, b);
            c = WorldMapContraptions.worldOf(client, hint, c);
            d = WorldMapContraptions.worldOf(client, hint, d);
        }
        if (a == null || b == null || c == null || d == null) return;
        float[] sa = new float[2];
        float[] sb = new float[2];
        float[] sc = new float[2];
        float[] sd = new float[2];
        view.worldToScreenF(a.x, a.z, mapX, mapY, mapW, mapH, sa);
        view.worldToScreenF(b.x, b.z, mapX, mapY, mapW, mapH, sb);
        view.worldToScreenF(c.x, c.z, mapX, mapY, mapW, mapH, sc);
        view.worldToScreenF(d.x, d.z, mapX, mapY, mapW, mapH, sd);
        if (ox != 0.0 || oz != 0.0) {
            float[] sh = new float[2];
            view.worldToScreenF(a.x + ox, a.z + oz, mapX, mapY, mapW, mapH, sh);
            float dx = sh[0] - sa[0];
            float dy = sh[1] - sa[1];
            GuiShaderSafeMesh.blitQuad(g, slot.loc,
                    sa[0] + dx, sa[1] + dy, sb[0] + dx, sb[1] + dy,
                    sc[0] + dx, sc[1] + dy, sd[0] + dx, sd[1] + dy,
                    0.02f, 0.03f, 0.02f, 0.38f);
        }
        GuiShaderSafeMesh.blitQuad(g, slot.loc, sa[0], sa[1], sb[0], sb[1], sc[0], sc[1], sd[0], sd[1],
                1f, 1f, 1f, 1f);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    private static int fingerprint(Contraption contraption, Map<BlockPos, StructureBlockInfo> blocks) {
        int h = blocks.size() * 31 + System.identityHashCode(blocks);
        BlockPos anchor = contraption.anchor;
        if (anchor != null) h = h * 31 + anchor.hashCode();
        return h;
    }

    private static WorldMapContraptionSlot bake(int entityId, Contraption contraption,
                                                Map<BlockPos, StructureBlockInfo> blocks, int fp) {
        NativeImage img = null;
        DynamicTexture tex = null;
        try {
            int minX = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE;
            int minZ = Integer.MAX_VALUE;
            int maxZ = Integer.MIN_VALUE;
            boolean any = false;
            for (StructureBlockInfo info : blocks.values()) {
                if (info == null || info.state() == null || WorldMapAppearance.skippable(info.state())) continue;
                BlockPos p = info.pos();
                if (p == null) continue;
                any = true;
                if (p.getX() < minX) minX = p.getX();
                if (p.getX() > maxX) maxX = p.getX();
                if (p.getZ() < minZ) minZ = p.getZ();
                if (p.getZ() > maxZ) maxZ = p.getZ();
            }
            if (!any) return null;
            int spanX = maxX - minX + 1;
            int spanZ = maxZ - minZ + 1;
            if (spanX < 1 || spanZ < 1) return null;
            int tw = spanX;
            int th = spanZ;
            while ((tw > MAX_TEX || th > MAX_TEX) && tw > 1 && th > 1) {
                tw = Math.max(1, tw / 2);
                th = Math.max(1, th / 2);
            }
            if (tw > MAX_TEX) tw = MAX_TEX;
            if (th > MAX_TEX) th = MAX_TEX;
            img = new NativeImage(NativeImage.Format.RGBA, tw, th, true);
            int[] height = new int[tw * th];
            java.util.Arrays.fill(height, Integer.MIN_VALUE);
            Map<BlockPos, BlockEntity> bes = contraption.presentBlockEntities;
            long ySum = 0L;
            int yCount = 0;
            int painted = 0;
            for (StructureBlockInfo info : blocks.values()) {
                if (info == null || info.state() == null || WorldMapAppearance.skippable(info.state())) continue;
                BlockPos p = info.pos();
                if (p == null) continue;
                BlockState st = info.state();
                BlockEntity be = bes == null ? null : bes.get(p);
                int col = WorldMapAppearance.colorState(st, be);
                if (col == 0) continue;
                int px = (int) ((p.getX() - minX) * (tw / (double) spanX));
                int pz = (int) ((p.getZ() - minZ) * (th / (double) spanZ));
                if (px < 0) px = 0;
                if (pz < 0) pz = 0;
                if (px >= tw) px = tw - 1;
                if (pz >= th) pz = th - 1;
                int idx = pz * tw + px;
                if (p.getY() < height[idx]) continue;
                height[idx] = p.getY();
                int cr = (col >>> 16) & 0xFF;
                int cg = (col >>> 8) & 0xFF;
                int cb = col & 0xFF;
                img.setPixelRGBA(px, pz, (0xFF << 24) | (cb << 16) | (cg << 8) | cr);
                ySum += p.getY();
                yCount++;
                painted++;
            }
            if (painted <= 0 || yCount <= 0) {
                img.close();
                img = null;
                return null;
            }
            tex = new DynamicTexture(img);
            img = null;
            DynamicTexture uploading = tex;
            ShaderPipelineCompat.aroundTextureUpload(uploading::upload);
            WorldMapContraptionSlot slot = new WorldMapContraptionSlot();
            slot.tex = tex;
            tex = null;
            slot.loc = new ResourceLocation("radaraddon", "cmap/" + entityId);
            slot.fp = fp;
            slot.minX = minX;
            slot.maxX = maxX;
            slot.minZ = minZ;
            slot.maxZ = maxZ;
            slot.midY = (int) (ySum / yCount);
            slot.lastUse = System.nanoTime();
            return slot;
        } catch (Throwable t) {
            if (tex != null) tex.close();
            else if (img != null) img.close();
            return null;
        }
    }

    private static void evict(int keep) {
        while (SLOTS.size() > MAX_SLOTS) {
            int oldestId = keep;
            long oldest = Long.MAX_VALUE;
            boolean found = false;
            for (Map.Entry<Integer, WorldMapContraptionSlot> entry : SLOTS.entrySet()) {
                if (entry.getKey() == keep) continue;
                long use = entry.getValue().lastUse;
                if (use < oldest) {
                    oldest = use;
                    oldestId = entry.getKey();
                    found = true;
                }
            }
            if (!found) return;
            release(SLOTS.remove(oldestId));
        }
    }

    private static void release(WorldMapContraptionSlot slot) {
        if (slot == null) return;
        try {
            if (slot.registered && slot.loc != null) {
                Minecraft.getInstance().getTextureManager().release(slot.loc);
            }
        } catch (Throwable ignored) {
        }
        slot.registered = false;
        try {
            if (slot.tex != null) slot.tex.close();
        } catch (Throwable ignored) {
        }
        slot.tex = null;
    }
}

/** 一个已组装结构的烤图。顶层类，不嵌在事件里。 */
final class WorldMapContraptionSlot {
    DynamicTexture tex;
    ResourceLocation loc;
    boolean registered;
    int fp;
    int minX;
    int maxX;
    int minZ;
    int maxZ;
    int midY;
    long lastUse;
}
