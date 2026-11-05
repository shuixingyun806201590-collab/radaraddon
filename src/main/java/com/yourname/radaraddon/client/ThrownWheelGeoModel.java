package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.ThrownWheelEntity;
import com.yourname.radaraddon.vehicle.wheel.WheelKind;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * TR-6 H 掉下的端轮：复用履带的 geo / 贴图（只画 {@code idler} 或 {@code sprocket} 骨骼，{@link ThrownWheelRenderer}）。顶层类。
 * WD-1 打飞的汽车轮胎 / 起落架机轮：按种类用那种轮子自己的 geo / 贴图（{@link CarTireGeoModel} / {@link LandingGearGeoModel} 的资源，只画一只轮子骨骼）。
 */
public class ThrownWheelGeoModel extends GeoModel<ThrownWheelEntity> {
	@Override
	public ResourceLocation getModelResource(ThrownWheelEntity e) {
		if (!e.genericWheel()) return e.kind() == WheelKind.TRACK_HEAVY ? TrackGeoModel.HEAVY : TrackGeoModel.LIGHT;
		return wheelModel(e.kind());
	}

	@Override
	public ResourceLocation getTextureResource(ThrownWheelEntity e) {
		if (!e.genericWheel()) return TrackGeoModel.TEXTURE;
		return e.kind().isTire() ? CarTireGeoModel.TEXTURE : LandingGearGeoModel.TEXTURE;
	}

	@Override
	public ResourceLocation getAnimationResource(ThrownWheelEntity e) {
		if (!e.genericWheel()) return TrackGeoModel.ANIM;
		return e.kind().isTire() ? CarTireGeoModel.ANIM : LandingGearGeoModel.ANIM;
	}

	/** WD-1 汽车轮胎 / 起落架机轮种类 → 那种方块的 geo（同 {@link CarTireGeoModel} / {@link LandingGearGeoModel} 的选法）。 */
	static ResourceLocation wheelModel(WheelKind k) {
		if (k == WheelKind.TIRE_SMALL) return CarTireGeoModel.SMALL;
		if (k == WheelKind.TIRE_MEDIUM) return CarTireGeoModel.MEDIUM;
		if (k == WheelKind.TIRE_LARGE) return CarTireGeoModel.LARGE;
		if (k == WheelKind.NOSE_GEAR) return LandingGearGeoModel.NOSE;
		if (k == WheelKind.TAIL_WHEEL) return LandingGearGeoModel.TAIL;
		if (k == WheelKind.FLAT_GEAR) return LandingGearGeoModel.FLAT;
		if (k == WheelKind.TANDEM_GEAR) return LandingGearGeoModel.TANDEM;
		if (k == WheelKind.POD_GEAR) return LandingGearGeoModel.POD;
		if (k == WheelKind.NOSE_BIG) return LandingGearGeoModel.NOSE_BIG;
		if (k == WheelKind.MAIN_BIG) return LandingGearGeoModel.MAIN_BIG;
		if (k == WheelKind.TAIL_BIG) return LandingGearGeoModel.TAIL_BIG;
		return LandingGearGeoModel.MAIN;
	}
}
