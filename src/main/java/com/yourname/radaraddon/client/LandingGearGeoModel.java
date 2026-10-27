package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.LandingGearBlockEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * 起落架 GeckoLib 模型选择（前/主/尾各一份 geo，共用一张贴图）。顶层类（渲染数据类型不用嵌套类）。
 * 资源由 {@code art/landing_gear/build.py} 生成。
 */
public class LandingGearGeoModel extends GeoModel<LandingGearBlockEntity> {
	public static final ResourceLocation NOSE = new ResourceLocation("radaraddon", "geo/landing_gear_nose.geo.json");
	public static final ResourceLocation MAIN = new ResourceLocation("radaraddon", "geo/landing_gear_main.geo.json");
	public static final ResourceLocation TAIL = new ResourceLocation("radaraddon", "geo/landing_gear_tail.geo.json");
	public static final ResourceLocation FLAT = new ResourceLocation("radaraddon", "geo/landing_gear_flat.geo.json");
	public static final ResourceLocation TANDEM = new ResourceLocation("radaraddon", "geo/landing_gear_tandem.geo.json");
	public static final ResourceLocation POD = new ResourceLocation("radaraddon", "geo/landing_gear_pod.geo.json");
	public static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/block/landing_gear.png");
	public static final ResourceLocation ANIM = new ResourceLocation("radaraddon", "animations/landing_gear.animation.json");

	@Override
	public ResourceLocation getModelResource(LandingGearBlockEntity be) {
		return switch (be.kind().id) {
			case "nose" -> NOSE;
			case "tail" -> TAIL;
			case "flat" -> FLAT;
			case "tandem" -> TANDEM;
			case "pod" -> POD;
			default -> MAIN;
		};
	}

	@Override
	public ResourceLocation getTextureResource(LandingGearBlockEntity be) {
		return TEXTURE;
	}

	@Override
	public ResourceLocation getAnimationResource(LandingGearBlockEntity be) {
		return ANIM;
	}
}
