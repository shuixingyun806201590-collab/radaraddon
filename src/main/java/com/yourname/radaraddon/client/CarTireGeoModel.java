package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vehicle.wheel.CarTireBlockEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

/**
 * CT-1 汽车轮胎 GeckoLib 模型选择（三种尺寸各一份 geo，共用一张贴图）。顶层类（渲染数据类型不用嵌套类）。
 * 资源由 {@code art/car_tire/build.py} 生成。
 */
public class CarTireGeoModel extends GeoModel<CarTireBlockEntity> {
	public static final ResourceLocation SMALL = new ResourceLocation("radaraddon", "geo/car_tire_small.geo.json");
	public static final ResourceLocation MEDIUM = new ResourceLocation("radaraddon", "geo/car_tire_medium.geo.json");
	public static final ResourceLocation LARGE = new ResourceLocation("radaraddon", "geo/car_tire_large.geo.json");
	public static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/block/car_tire.png");
	public static final ResourceLocation ANIM = new ResourceLocation("radaraddon", "animations/car_tire.animation.json");

	@Override
	public ResourceLocation getModelResource(CarTireBlockEntity be) {
		return switch (be.kind().id) {
			case "tire_s" -> SMALL;
			case "tire_l" -> LARGE;
			default -> MEDIUM;
		};
	}

	@Override
	public ResourceLocation getTextureResource(CarTireBlockEntity be) {
		return TEXTURE;
	}

	@Override
	public ResourceLocation getAnimationResource(CarTireBlockEntity be) {
		return ANIM;
	}
}
