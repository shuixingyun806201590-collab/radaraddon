package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;

/**
 * 像素画布。颜色按 Mojang NativeImage 约定：setPixelRGBA(ABGR 打包，低字节为 R)。
 * 方画布 {@code size × size}；PL-008 D4 起可建矩形画布（CRT A 显），此时 {@code size} = 宽，按 {@link #width}/{@link #height} 裁剪。
 * <p>性能（PL-008 帧数）：所有画法读写堆内 {@link #raw()}（ABGR，行主序），{@link #upload()} 时才整块写进 NativeImage
 * 一次——NativeImage 每像素读写都是带检查的原生内存访问，余辉 / 混合 / 成像一帧要读写同一像素好几遍。
 */
public final class PixelCanvas implements AutoCloseable {

    /** 方画布边长；矩形画布 = {@link #width}（旧画法都按方画布写，只在方画布上调用） */
    public final int size;
    public final int width;
    public final int height;
    private final NativeImage image;
    private final DynamicTexture texture;
    /** 画面（ABGR，{@code y * width + x}）；NativeImage 只在上传时同步 */
    private final int[] buf;
    private boolean dirty;

    public PixelCanvas(int size) {
        this(size, size);
    }

    public PixelCanvas(int width, int height) {
        this.size = width;
        this.width = width;
        this.height = height;
        this.image = new NativeImage(NativeImage.Format.RGBA, width, height, false);
        this.buf = new int[width * height];
        this.texture = new DynamicTexture(image);
        // 亮青绿底，方便确认贴图是否上传成功
        clear(0xFF083828);
        upload();
    }

    public DynamicTexture texture() {
        return texture;
    }

    public void clear(int argb) {
        int px = pack(argb);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                buf[y * width + x] = px;
            }
        }
        dirty = true;
    }

    public void fill(int x0, int y0, int x1, int y1, int argb) {
        int px = pack(argb);
        int xa = Math.max(0, Math.min(x0, x1));
        int xb = Math.min(width, Math.max(x0, x1));
        int ya = Math.max(0, Math.min(y0, y1));
        int yb = Math.min(height, Math.max(y0, y1));
        for (int y = ya; y < yb; y++) {
            for (int x = xa; x < xb; x++) {
                buf[y * width + x] = px;
            }
        }
        dirty = true;
    }

    public void set(int x, int y, int argb) {
        if ((x | y) < 0 || x >= width || y >= height) return;
        buf[y * width + x] = pack(argb);
        dirty = true;
    }

    /** 读像素（ARGB）；越界返回 0。 */
    public int get(int x, int y) {
        if ((x | y) < 0 || x >= width || y >= height) return 0;
        return unpack(buf[y * width + x]);
    }

    /** Alpha 混合（src ARGB over dst）。用于扫描余晖 / 光晕。 */
    public void blend(int x, int y, int argb) {
        if ((x | y) < 0 || x >= width || y >= height) return;
        int sa = (argb >>> 24) & 0xFF;
        if (sa <= 0) return;
        if (sa >= 255) {
            buf[y * width + x] = pack(argb);
            dirty = true;
            return;
        }
        int dst = buf[y * width + x]; // ABGR
        int da = (dst >>> 24) & 0xFF;
        int db = (dst >>> 16) & 0xFF;
        int dg = (dst >>> 8) & 0xFF;
        int dr = dst & 0xFF;
        int sr = (argb >>> 16) & 0xFF;
        int sg = (argb >>> 8) & 0xFF;
        int sb = argb & 0xFF;
        int inv = 255 - sa;
        int or = (sr * sa + dr * inv) / 255;
        int og = (sg * sa + dg * inv) / 255;
        int ob = (sb * sa + db * inv) / 255;
        int oa = Math.min(255, sa + (da * inv) / 255);
        buf[y * width + x] = (oa << 24) | (ob << 16) | (og << 8) | or;
        dirty = true;
    }

    public void blendLine(int x0, int y0, int x1, int y1, int argb) {
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int x = x0, y = y0;
        while (true) {
            blend(x, y, argb);
            if (x == x1 && y == y1) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x += sx; }
            if (e2 < dx) { err += dx; y += sy; }
        }
    }

    public void softDisk(int cx, int cy, int r, int argb) {
        if (r <= 0) return;
        int rr = r * r;
        int sa = (argb >>> 24) & 0xFF;
        int rgb = argb & 0x00FFFFFF;
        int y0 = Math.max(0, cy - r);
        int y1 = Math.min(height - 1, cy + r);
        for (int y = y0; y <= y1; y++) {
            int dy = y - cy;
            int half = (int) Math.sqrt(rr - dy * dy);
            int xa = Math.max(0, cx - half);
            int xb = Math.min(width - 1, cx + half);
            for (int x = xa; x <= xb; x++) {
                int d2 = (x - cx) * (x - cx) + dy * dy;
                float t = 1f - (float) d2 / (float) rr;
                int a = Math.max(1, (int) (sa * t * t));
                blend(x, y, (a << 24) | rgb);
            }
        }
    }

    public void hLine(int x0, int x1, int y, int argb) {
        if (y < 0 || y >= height) return;
        int a = Math.max(0, Math.min(x0, x1));
        int b = Math.min(width - 1, Math.max(x0, x1));
        int px = pack(argb);
        for (int x = a; x <= b; x++) buf[y * width + x] = px;
        dirty = true;
    }

    public void vLine(int x, int y0, int y1, int argb) {
        if (x < 0 || x >= width) return;
        int a = Math.max(0, Math.min(y0, y1));
        int b = Math.min(height - 1, Math.max(y0, y1));
        int px = pack(argb);
        for (int y = a; y <= b; y++) buf[y * width + x] = px;
        dirty = true;
    }

    public void line(int x0, int y0, int x1, int y1, int argb) {
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int x = x0, y = y0;
        int px = pack(argb);
        while (true) {
            if ((x | y) >= 0 && x < width && y < height) {
                buf[y * width + x] = px;
            }
            if (x == x1 && y == y1) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x += sx; }
            if (e2 < dx) { err += dx; y += sy; }
        }
        dirty = true;
    }

    public void circle(int cx, int cy, int r, int argb) {
        if (r <= 0) return;
        int step = Math.max(2, 360 / Math.max(32, r));
        int px = pack(argb);
        for (int i = 0; i < 360; i += step) {
            double rad = Math.toRadians(i);
            int x = cx + (int) Math.round(r * Math.cos(rad));
            int y = cy + (int) Math.round(r * Math.sin(rad));
            if ((x | y) >= 0 && x < width && y < height) buf[y * width + x] = px;
        }
        dirty = true;
    }

    public void filledCircle(int cx, int cy, int r, int argb) {
        if (r <= 0) return;
        int rr = r * r;
        int px = pack(argb);
        int y0 = Math.max(0, cy - r);
        int y1 = Math.min(height - 1, cy + r);
        for (int y = y0; y <= y1; y++) {
            int dy = y - cy;
            int half = (int) Math.sqrt(rr - dy * dy);
            int xa = Math.max(0, cx - half);
            int xb = Math.min(width - 1, cx + half);
            for (int x = xa; x <= xb; x++) {
                buf[y * width + x] = px;
            }
        }
        dirty = true;
    }

    /** Copy another canvas into this one at (dstX, dstY). Clips to bounds. */
    public void blitFrom(PixelCanvas src, int dstX, int dstY) {
        if (src == null) return;
        int w = src.width;
        int h = src.height;
        for (int y = 0; y < h; y++) {
            int dy = dstY + y;
            if (dy < 0 || dy >= height) continue;
            for (int x = 0; x < w; x++) {
                int dx = dstX + x;
                if (dx < 0 || dx >= width) continue;
                buf[dy * width + dx] = src.buf[y * src.width + x];
            }
        }
        dirty = true;
    }

    /** 最近邻缩放绘制到目标矩形（用于窗口内嵌 PPI）。 */
    public void blitScaled(PixelCanvas src, int dstX, int dstY, int dstW, int dstH) {
        if (src == null || dstW <= 0 || dstH <= 0) return;
        int sw = src.width;
        int sh = src.height;
        for (int y = 0; y < dstH; y++) {
            int dy = dstY + y;
            if (dy < 0 || dy >= height) continue;
            int sy = y * sh / dstH;
            for (int x = 0; x < dstW; x++) {
                int dx = dstX + x;
                if (dx < 0 || dx >= width) continue;
                int sx = x * sw / dstW;
                buf[dy * width + dx] = src.buf[sy * src.width + sx];
            }
        }
        dirty = true;
    }

    /**
     * 画面数组（ABGR，{@code y * width + x}），给整幅逐像素处理（CRT 成像 {@code CrtPhosphor.finish}）直接读写；
     * 写完调 {@link #markDirty()}。
     */
    public int[] raw() {
        return buf;
    }

    public void markDirty() {
        dirty = true;
    }

    /** 堆内画面 → NativeImage（整幅一次）→ GPU。 */
    public void upload() {
        if (!dirty) return;
        int i = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) image.setPixelRGBA(x, y, buf[i++]);
        }
        com.yourname.radaraddon.client.ShaderPipelineCompat.aroundTextureUpload(texture::upload);
        dirty = false;
    }

    @Override
    public void close() {
        texture.close();
    }

    /** ARGB → NativeImage.setPixelRGBA 所需的 ABGR 整型（低字节 R） */
    private static int pack(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return (a << 24) | (b << 16) | (g << 8) | r;
    }

    /** ABGR → ARGB（pack 的逆，同一换位） */
    private static int unpack(int abgr) {
        return pack(abgr);
    }
}
