package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.ThrownWheelEntity;
import com.yourname.radaraddon.vehicle.wheel.WheelKind;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** TR-6 H 掉下的端轮：复用履带的 geo / 贴图（只画 {@code idler} 或 {@code sprocket} 骨骼，{@link ThrownWheelRenderer}）。顶层类。 */
public class ThrownWheelGeoModel extends GeoModel<ThrownWheelEntity> {
	@Override
	public ResourceLocation getModelResource(ThrownWheelEntity e) {
		return e.kind() == WheelKind.TRACK_HEAVY ? TrackGeoModel.HEAVY : TrackGeoModel.LIGHT;
	}

	@Override
	public ResourceLocation getTextureResource(ThrownWheelEntity e) {
		return TrackGeoModel.TEXTURE;
	}

	@Override
	public ResourceLocation getAnimationResource(ThrownWheelEntity e) {
		return TrackGeoModel.ANIM;
	}
}
