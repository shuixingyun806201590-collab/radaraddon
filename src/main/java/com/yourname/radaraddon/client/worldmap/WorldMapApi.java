package com.yourname.radaraddon.client.worldmap;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.LongPredicate;

/**
 * 世界图对外入口。全屏、FCR GPS、以后墙屏都走这里。
 */
public final class WorldMapApi {

    private WorldMapApi() {}

    public static WorldMapEngine engine() {
        return WorldMapEngine.INSTANCE;
    }

    public static void open(@Nullable Screen parent) {
        open(parent, null, false);
    }

    public static void openGps(@Nullable Screen parent, BlockPos fcrPos) {
        open(parent, fcrPos, true, false);
    }

    public static void openMissionGps(@Nullable Screen parent, BlockPos fcrPos) {
        open(parent, fcrPos, false, true);
    }

    public static void openOps(@Nullable Screen parent) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.screen instanceof com.yourname.radaraddon.client.screen.WorldMapScreen map && map.isOpsMap()) {
            return;
        }
        mc.setScreen(new com.yourname.radaraddon.client.screen.WorldMapScreen(parent, null, false, false, true));
    }

    public static void openDesignator(@Nullable Screen parent, BlockPos designatorPos) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        mc.setScreen(new com.yourname.radaraddon.client.screen.WorldMapScreen(
                parent, designatorPos, false, false, false, true));
    }

    public static void open(@Nullable Screen parent, @Nullable BlockPos fcrPos, boolean pickGps) {
        open(parent, fcrPos, pickGps, false);
    }

    public static void open(@Nullable Screen parent, @Nullable BlockPos fcrPos, boolean pickGps, boolean missionGps) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        mc.setScreen(new com.yourname.radaraddon.client.screen.WorldMapScreen(parent, fcrPos, pickGps, missionGps));
    }

    public static void paint(GuiGraphics g, int x, int y, int w, int h, WorldMapView view) {
        paint(g, x, y, w, h, view, -1, -1);
    }

    public static void paint(GuiGraphics g, int x, int y, int w, int h, WorldMapView view, int mx, int my) {
        paint(g, x, y, w, h, view, mx, my, null);
    }

    public static void paint(GuiGraphics g, int x, int y, int w, int h, WorldMapView view, int mx, int my,
                             @Nullable LongPredicate vsShips) {
        paint(g,x,y,w,h,view,mx,my,vsShips,null);
    }

    public static void paint(GuiGraphics g,int x,int y,int w,int h,WorldMapView view,int mx,int my,
                             @Nullable LongPredicate vsShips,@Nullable RadioTerrain style) {
        if (w <= 0 || h <= 0 || view == null || !view.valid()) return;
        RenderSystem.disableDepthTest();
        com.yourname.radaraddon.client.ShaderPipelineCompat.pushPipeline();
        try {
            WorldMapEngine.INSTANCE.noteView(view, w, h);
            WorldMapPainter.draw(g, x, y, w, h, view,style);
            WorldMapShips.draw(g, x, y, w, h, view, mx, my, vsShips);
            WorldMapSaClient.draw(g, x, y, w, h, view);
            WorldMapContraptions.draw(g, x, y, w, h, view);
            WorldMapWingmen.draw(g, x, y, w, h, view);
            WorldMapStrikeOverlay.draw(g, x, y, w, h, view);
        } finally {
            restoreGuiAfterBlit();
            com.yourname.radaraddon.client.ShaderPipelineCompat.popPipeline();
        }
    }

    /**
     * 船体即时网格会改 shader / blend / depth；不复位的话 FCR 后续 PPI、按钮会被裁掉或画不出来。
     * 不碰 scissor 栈，避免拆掉调用方已经 push 的裁剪。
     */
    public static void restoreGuiAfterBlit() {
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableCull();
        com.yourname.radaraddon.client.ShaderPipelineCompat.restoreGuiDrawState();
    }

    @Nullable
    public static Vec3 hit(WorldMapView view, int x, int y, int w, int h, double mx, double my) {
        return view.screenToWorld(mx, my, x, y, w, h);
    }

    public static int colorAt(int wx, int wz) {
        return WorldMapEngine.INSTANCE.colorAt(wx, wz);
    }

    public static int heightAt(int wx, int wz) {
        return WorldMapEngine.INSTANCE.heightAt(wx, wz);
    }

    /** heightAt retains the legacy fallback; new altitude labels must consult this first. */
    public static boolean heightKnownAt(int wx, int wz) {
        return WorldMapEngine.INSTANCE.heightKnownAt(wx, wz);
    }

    public static int qualityAt(int wx, int wz) {
        return WorldMapEngine.INSTANCE.qualityAt(wx, wz);
    }

    public static String elevationAt(int wx, int wz) {
        WorldMapEngine engine = WorldMapEngine.INSTANCE;
        return WorldMapPresentation.elevation(engine.heightAt(wx, wz), engine.heightKnownAt(wx, wz),
                engine.qualityAt(wx, wz));
    }
}
