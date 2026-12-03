package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * 方块 GUI 复用墙屏 {@code *PpiPainter}：同一套 CRT / 符号 / 扫束。
 * 画布随目标显示尺寸升高，减少近距放大后的发糊。
 */
public final class GuiPpiBlit {

    private static final ResourceLocation TEX_ID =
            new ResourceLocation("radaraddon", "textures/gui/ppi_blit");

    @Nullable private static PixelCanvas canvas;
    private static boolean registered;
    private static int canvasSize = 256;

    private GuiPpiBlit() {}

    private static int chooseCanvas(int displaySize) {
        // 尽量 ≥ 显示边长，上限 384，避免 GUI 每帧过大上传
        return Mth.clamp(((displaySize + 31) / 32) * 32, 192, 384);
    }

    /** Pick/lead geometry must match the rounded texture size used by blitAirborne. */
    public static int[] airborneOrigin(int displaySize, @Nullable SensorFeedCache.AirborneFeed feed) {
        int pixels = chooseCanvas(displaySize);
        int[] origin = AirbornePpiGeom.ppiOrigin(pixels, AirbornePpiGeom.isAesa(feed));
        float scale = displaySize / (float) pixels;
        return new int[]{Math.round(origin[0] * scale), Math.round(origin[1] * scale), Math.round(origin[2] * scale)};
    }

    private static PixelCanvas canvas(int displaySize) {
        int want = chooseCanvas(displaySize);
        if (canvas == null || canvas.size != want) {
            if (canvas != null) canvas.close();
            canvas = new PixelCanvas(want);
            canvasSize = want;
            registered = false;
        }
        if (!registered) {
            Minecraft.getInstance().getTextureManager().register(TEX_ID, canvas.texture());
            registered = true;
        }
        return canvas;
    }

    public static boolean blitSearch(GuiGraphics g, int x, int y, int size, @Nullable BlockPos src) {
        if (src == null) return false;
        SensorFeedCache.SearchFeed f = SensorFeedCache.getSearch(src);
        if (f == null) return false;
        PixelCanvas c = canvas(size);
        PpiDetail.pushGui();
        try {
            SearchPpiPainter.paint(c, f, src);
        } finally {
            PpiDetail.pop();
        }
        c.upload();
        draw(g, x, y, size);
        return true;
    }

    public static boolean blitSonar(GuiGraphics g, int x, int y, int size, @Nullable BlockPos src) {
        if (src == null) return false;
        SensorFeedCache.SonarFeed f = SensorFeedCache.getSonar(src);
        if (f == null) return false;
        PixelCanvas c = canvas(size);
        PpiDetail.pushGui();
        try {
            SonarPpiPainter.paint(c, f, src);
        } finally {
            PpiDetail.pop();
        }
        c.upload();
        draw(g, x, y, size);
        return true;
    }

    public static boolean blitAirborne(GuiGraphics g, int x, int y, int size, @Nullable BlockPos src) {
        if (src == null) return false;
        SensorFeedCache.AirborneFeed f = SensorFeedCache.getAirborne(src);
        if (f == null) return false;
        PixelCanvas c = canvas(size);
        PpiDetail.pushGui();
        try {
            AirbornePpiPainter.paint(c, f);
        } finally {
            PpiDetail.pop();
        }
        c.upload();
        draw(g, x, y, size);
        return true;
    }

    private static void draw(GuiGraphics g, int x, int y, int size) {
        RenderSystem.enableBlend();
        g.blit(TEX_ID, x, y, size, size, 0f, 0f, canvasSize, canvasSize, canvasSize, canvasSize);
        com.yourname.radaraddon.client.ShaderPipelineCompat.restoreGuiDrawState();
    }
}
