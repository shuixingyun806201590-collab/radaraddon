package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.TrackBigEndBlockEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** BE-1 大诱导轮 / 大主动轮 GeckoLib 模型（两种方块共用一份 geo，渲染器藏掉另一只轮子；贴图同履带）。顶层类。资源由 art/track/build.py 生成。 */
public class TrackBigEndGeoModel extends GeoModel<TrackBigEndBlockEntity> {
	public static final ResourceLocation GEO = new ResourceLocation("radaraddon", "geo/track_big_end.geo.json");

	@Override
	public ResourceLocation getModelResource(TrackBigEndBlockEntity be) {
		return GEO;
	}

	@Override
	public ResourceLocation getTextureResource(TrackBigEndBlockEntity be) {
		return TrackGeoModel.TEXTURE;
	}

	@Override
	public ResourceLocation getAnimationResource(TrackBigEndBlockEntity be) {
		return TrackGeoModel.ANIM;
	}
}
