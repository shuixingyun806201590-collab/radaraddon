package com.yourname.radaraddon.cannon.naval;

/**
 * 舰炮强度：药包 ×3 后 CBC 钢 {@code maxSafe=6} + 闩 6 会在 3 包 overload。
 * 材质必须继续走 STEEL 才能和钢炮组炮，所以安全药量在 mixin 里单独抬。顶层类。
 */
public final class NavalCannonStrength {

	/** 8 包 × added_stress 3 = 24；余量到 10 包才 overload。 */
	public static final int MAX_SAFE_STRESS = 32;

	private NavalCannonStrength() {}
}
