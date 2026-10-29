package com.yourname.radaraddon.cannon.naval;

/**
 * 巨炮表现种类与距离衰减（NG-D2）。纯常量/纯函数，无 MC 依赖（javac 可测）。顶层类。
 */
public final class NavalGunFxKinds {

	public static final byte FIRE = 0;
	/** 近失落水：HE 粗矮、AP 细高。 */
	public static final byte SPLASH_HE = 1;
	public static final byte SPLASH_AP = 2;
	/** 命中：HE 火球、AP 舱内爆（火球+火花）、AP 碎裂/穿板火花。 */
	public static final byte IMPACT_HE = 3;
	public static final byte IMPACT_AP = 4;
	public static final byte SPARK_AP = 5;

	/** 开火包发给这么远内的玩家（远层炮声 2000 格衰减）。 */
	public static final double FIRE_RANGE = 2000.0;
	/** 落水/命中包。 */
	public static final double IMPACT_RANGE = 640.0;
	/** 抖屏：≤ NEAR 满强度，线性衰减到 FAR 为 0。 */
	public static final double SHAKE_NEAR = 20.0;
	public static final double SHAKE_FAR = 160.0;
	public static final float SHAKE_MAX = 56.0F;
	public static final int SHAKE_TICKS_MAX = 40;
	/** 声速 340 m/s = 17 格/tick。 */
	public static final double SOUND_BPT = 17.0;
	/** 声音层：< NEAR 近层，< MID 中层，其余远层。 */
	public static final double SOUND_NEAR = 128.0;
	public static final double SOUND_MID = 640.0;
	public static final int LAYER_NEAR = 0;
	public static final int LAYER_MID = 1;
	public static final int LAYER_FAR = 2;
	/** 炮口焰/烟环只在这么近画。 */
	public static final double VISUAL_RANGE = 640.0;

	private NavalGunFxKinds() {}

	/** 抖屏强度系数 0–1。 */
	public static double shakeFactor(double distance) {
		if (!(distance >= 0.0)) {
			return 0.0;
		}
		if (distance <= SHAKE_NEAR) {
			return 1.0;
		}
		if (distance >= SHAKE_FAR) {
			return 0.0;
		}
		return 1.0 - (distance - SHAKE_NEAR) / (SHAKE_FAR - SHAKE_NEAR);
	}

	/** 声音到达延迟（tick）。 */
	public static int soundDelayTicks(double distance) {
		if (!(distance > 0.0)) {
			return 0;
		}
		return (int) Math.min(600, Math.round(distance / SOUND_BPT));
	}

	public static int soundLayer(double distance) {
		if (distance < SOUND_NEAR) {
			return LAYER_NEAR;
		}
		return distance < SOUND_MID ? LAYER_MID : LAYER_FAR;
	}

	/**
	 * 每层音调：近 1.0、中 0.88（近层素材略压闷）、远 0.86。10-29 起远层是独立远距素材（Squad 44），
	 * 不再靠 0.5 降调假装闷雷；保持 近 &gt; 中 &gt; 远。
	 */
	public static float layerPitch(int layer) {
		return layer == LAYER_NEAR ? 1.0F : layer == LAYER_MID ? 0.88F : 0.86F;
	}

	public static float layerVolume(int layer) {
		return layer == LAYER_NEAR ? 1.0F : layer == LAYER_MID ? 0.85F : 0.7F;
	}
}
