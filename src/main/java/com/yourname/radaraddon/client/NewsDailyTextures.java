package com.yourname.radaraddon.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.network.NewsImagePacket;
import com.yourname.radaraddon.newspaper.NewsPaperCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * TAOV 日报自定义插图：动态贴图 + 本机 png/jpg 编码。
 * 顶层类，禁止塞进 Screen。
 */
public final class NewsDailyTextures {

    public static final ResourceLocation CUSTOM_ID = new ResourceLocation("radaraddon", "dynamic/taov_daily_figure");

    private static DynamicTexture texture;
    private static NativeImage image;
    private static String figure = "";
    private static boolean hasCustom;

    private NewsDailyTextures() {}

    public static void apply(NewsImagePacket pkt) {
        if (pkt == null) return;
        figure = NewsPaperCatalog.sanitizeFigure(pkt.figure);
        if (pkt.clear || pkt.png == null || pkt.png.length < 8) {
            releaseCustom();
            return;
        }
        try (ByteArrayInputStream in = new ByteArrayInputStream(pkt.png)) {
            NativeImage ni = NativeImage.read(in);
            replace(ni);
            hasCustom = true;
        } catch (Throwable t) {
            releaseCustom();
        }
    }

    public static ResourceLocation overlayOrNull() {
        if (hasCustom && texture != null) return CUSTOM_ID;
        if (figure != null && !figure.isBlank()) {
            try {
                return new ResourceLocation(figure);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    public static boolean hasCustom() {
        return hasCustom;
    }

    public static String figure() {
        return figure == null ? "" : figure;
    }

    public static String encodePath(String raw) {
        if (raw == null) return "路径为空";
        String s = raw.trim();
        if (s.length() >= 2 && s.charAt(0) == '"' && s.charAt(s.length() - 1) == '"') {
            s = s.substring(1, s.length() - 1);
        }
        if (s.isBlank()) return "路径为空";
        Path path = Path.of(s);
        if (!Files.isRegularFile(path)) return "找不到文件";
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!(name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg"))) {
            return "只要 png / jpg";
        }
        try {
            long size = Files.size(path);
            if (size <= 0 || size > 8L * 1024 * 1024) return "文件太大（上限 8MB）";
            BufferedImage src = ImageIO.read(path.toFile());
            if (src == null) return "读不了这张图";
            byte[] png = toPng(src);
            if (png.length < 8) return "转 PNG 失败";
            if (png.length > NewsPaperCatalog.MAX_IMAGE_BYTES) return "压缩后仍超过 96KB，请换更小的图";
            com.yourname.radaraddon.network.RadarAddonNetwork.sendToServer(NewsImagePacket.upload(png));
            return "正在上传 " + png.length + "B";
        } catch (Throwable t) {
            return "读取失败：" + t.getClass().getSimpleName();
        }
    }

    private static byte[] toPng(BufferedImage src) throws Exception {
        int max = NewsPaperCatalog.MAX_IMAGE_PX;
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= 0 || h <= 0) return new byte[0];
        float scale = Math.min(1f, Math.min(max / (float) w, max / (float) h));
        for (int attempt = 0; attempt < 6; attempt++) {
            int nw = Math.max(1, Math.round(w * scale));
            int nh = Math.max(1, Math.round(h * scale));
            BufferedImage dst = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = dst.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(src, 0, 0, nw, nh, null);
            g.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(dst, "png", out);
            byte[] png = out.toByteArray();
            if (png.length <= NewsPaperCatalog.MAX_IMAGE_BYTES) return png;
            scale *= 0.72f;
        }
        return new byte[0];
    }

    private static void replace(NativeImage ni) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getTextureManager() == null) {
            ni.close();
            return;
        }
        releaseCustom();
        image = ni;
        texture = new DynamicTexture(image);
        mc.getTextureManager().register(CUSTOM_ID, texture);
        hasCustom = true;
    }

    private static void releaseCustom() {
        hasCustom = false;
        Minecraft mc = Minecraft.getInstance();
        if (texture != null && mc.getTextureManager() != null) {
            mc.getTextureManager().release(CUSTOM_ID);
        }
        texture = null;
        image = null;
    }
}
