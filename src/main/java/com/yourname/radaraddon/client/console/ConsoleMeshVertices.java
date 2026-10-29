package com.yourname.radaraddon.client.console;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * {@link ConsoleMeshSink} → 一个 {@code VertexConsumer}（方块图集 {@code entityCutoutNoCull}，与原占位方体同一缓冲，
 * 不加 draw call）。贴图坐标按 {@link ConsolePartSprite} 换成图集 UV；发光顶点用满亮度光照。每帧一次 {@link #begin}。
 */
public final class ConsoleMeshVertices implements ConsoleMeshSink {

    public static final int FULL_BRIGHT = 0xF000F0;
    private static final TextureAtlasSprite[] SPRITES = new TextureAtlasSprite[ConsolePartSprite.count()];
    private static Object atlasKey;

    private VertexConsumer vc;
    private Matrix4f pose;
    private Matrix3f normal;
    private int light, overlay;
    private int alpha = 255;

    /** 换帧 / 换 PoseStack 层级时调用。 */
    public ConsoleMeshVertices begin(VertexConsumer vc, PoseStack.Pose p, int light, int overlay) {
        this.vc = vc;
        this.pose = p.pose();
        this.normal = p.normal();
        this.light = light;
        this.overlay = overlay;
        this.alpha = 255;
        return this;
    }

    /** 半透明（接线示意）：顶点 alpha。 */
    public ConsoleMeshVertices alpha(int a) {
        this.alpha = a;
        return this;
    }

    /** 方块图集重载后 sprite 对象会换：以图集对象 + 首个 sprite 身份为键懒刷新。 */
    static TextureAtlasSprite sprite(int i) {
        Minecraft mc = Minecraft.getInstance();
        java.util.function.Function<ResourceLocation, TextureAtlasSprite> atlas = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
        TextureAtlasSprite probe = atlas.apply(new ResourceLocation("radaraddon", "block/console/" + ConsolePartSprite.byIndex(0).path));
        if (atlasKey != probe) {
            for (int k = 0; k < SPRITES.length; k++) {
                SPRITES[k] = atlas.apply(new ResourceLocation("radaraddon", "block/console/" + ConsolePartSprite.byIndex(k).path));
            }
            atlasKey = probe;
        }
        return SPRITES[i];
    }

    /** 每帧开头调一次：刷新 sprite 缓存（单次图集查表）。 */
    public static void refreshSprites() {
        sprite(0);
    }

    @Override
    public void vertex(int sprite, float x, float y, float z, float u, float v, float nx, float ny, float nz, int argb, boolean glow) {
        TextureAtlasSprite sp = SPRITES[sprite];
        if (sp == null) sp = sprite(sprite);
        int a = Math.min(alpha, (argb >>> 24) & 255);
        vc.vertex(pose, x, y, z)
                .color((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, a)
                .uv(sp.getU(u), sp.getV(v))
                .overlayCoords(overlay)
                .uv2(glow ? FULL_BRIGHT : light)
                .normal(normal, nx, ny, nz)
                .endVertex();
    }
}
