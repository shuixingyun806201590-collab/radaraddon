package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.ThrownTrackEntity;
import com.yourname.radaraddon.vehicle.wheel.WheelKind;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/** TR-4 甩掉的履带：复用履带的 geo / 贴图（只画 {@code link} 骨骼，{@link ThrownTrackRenderer}）。顶层类。 */
public class ThrownTrackGeoModel extends GeoModel<ThrownTrackEntity> {
	@Override
	public ResourceLocation getModelResource(ThrownTrackEntity e) {
		return e.kind() == WheelKind.TRACK_HEAVY ? TrackGeoModel.HEAVY : TrackGeoModel.LIGHT;
	}

	@Override
	public ResourceLocation getTextureResource(ThrownTrackEntity e) {
		return TrackGeoModel.TEXTURE;
	}

	@Override
	public ResourceLocation getAnimationResource(ThrownTrackEntity e) {
		return TrackGeoModel.ANIM;
	}
}
