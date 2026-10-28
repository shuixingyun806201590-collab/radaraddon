package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * TR-1 履带 GeckoLib 模型选择（轻 / 重各一份 geo，共用一张贴图）。顶层类（渲染数据类型不用嵌套类）。
 * 资源由 {@code art/track/build.py} 生成。
 */
public class TrackGeoModel extends GeoModel<TrackBlockEntity> {
	public static final ResourceLocation LIGHT = new ResourceLocation("radaraddon", "geo/track_light.geo.json");
	public static final ResourceLocation HEAVY = new ResourceLocation("radaraddon", "geo/track_heavy.geo.json");
	public static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/block/track.png");
	public static final ResourceLocation ANIM = new ResourceLocation("radaraddon", "animations/track.animation.json");

	@Override
	public ResourceLocation getModelResource(TrackBlockEntity be) {
		return "track_h".equals(be.kind().id) ? HEAVY : LIGHT;
	}

	@Override
	public ResourceLocation getTextureResource(TrackBlockEntity be) {
		return TEXTURE;
	}

	@Override
	public ResourceLocation getAnimationResource(TrackBlockEntity be) {
		return ANIM;
	}
}
