package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/**
 * 履带印的渲染类型：同原版 {@code entityTranslucent}（实体半透明着色器、贴图、半透明混合、不剔背面、光照图 / 覆盖），但**只写颜色、不写深度**。
 * 履带印在 {@code AFTER_ENTITIES} 画；冰 / 水 / 染色玻璃这类半透明方块在它之后才画。印写了深度 → 印底下那块冰的顶面、冰下的水都过不了
 * 深度测试，冰面上像开了个洞、直接看见海底（用户 10-31 截图）。不写深度 → 冰照常盖在印上（隔着冰淡一点），不透明地面上不变。
 * 顶层类，只当工厂用（继承 RenderType 才拿得到受保护的渲染状态）。
 */
public final class TrackMarkRenderType extends RenderType {
	private static ResourceLocation cachedTexture;
	private static RenderType cached;

	private TrackMarkRenderType() {
		super("radaraddon_track_mark_unused", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, false, true, () -> {}, () -> {});
	}

	/** 履带印用的渲染类型（同一张贴图只建一次）。 */
	public static RenderType get(ResourceLocation texture) {
		if (cached != null && texture.equals(cachedTexture)) return cached;
		CompositeState state = CompositeState.builder()
				.setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
				.setTextureState(new TextureStateShard(texture, false, false))
				.setTransparencyState(TRANSLUCENT_TRANSPARENCY)
				.setCullState(NO_CULL)
				.setLightmapState(LIGHTMAP)
				.setOverlayState(OVERLAY)
				.setWriteMaskState(COLOR_WRITE)
				.createCompositeState(false);
		cached = create("radaraddon_track_mark", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, true, true, state);
		cachedTexture = texture;
		return cached;
	}
}
