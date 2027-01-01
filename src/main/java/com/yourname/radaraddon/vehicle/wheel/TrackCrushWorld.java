package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-6 G R2 碾压判定（{@link TrackCrushPlan}）与车体正面采样（{@link TrackHullFace}）要的世界方块查询：世界坐标，只读。顶层接口，纯 Java。
 * 游戏里是 {@link TrackCrushLevel}（服务端主线程、只读已加载区块、不为查询去加载）；离线测试用解析方块世界，同一份判定代码。
 */
public interface TrackCrushWorld {
	/** 巨型档单独识别薄型构件。离线世界可直接提供已分类的方块事实。 */
	default TrackCrushWorld giantView() { return this; }

	/** 这一格的区块已加载。 */
	boolean loaded(int x, int y, int z);

	/** 这一格挡路：不是空气、碰撞箱非空（区块没加载 = false）。 */
	boolean solid(int x, int y, int z);

	/** 这一格碰撞箱最高处（它自己的坐标里：整格 1，围墙 / 栅栏 1.5；没有 = 0）。 */
	double top(int x, int y, int z);

	/** 这一格的方块事实；厚度 {@code thick} 由调用方沿碾压方向按 {@link #solid} 量好传进来。 */
	TrackCrushBlock block(int x, int y, int z, int thick);
}
