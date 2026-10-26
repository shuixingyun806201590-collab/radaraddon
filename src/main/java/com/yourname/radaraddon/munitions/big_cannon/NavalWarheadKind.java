package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.munitions.WeaponSpectacle;

/**
 * 巨炮弹终端效果档（destruction profile）。独立顶层枚举，禁止塞进实体/tick 类。
 * power 交给 {@code WeaponDestruction}（≤40）；aiFraction 0 表示不扣 AI 船血。
 */
public enum NavalWarheadKind {
	/** 榴弹：触发/延时引信着发。 */
	HE(TaovHeBlast.NAVAL_HE_POWER, WeaponSpectacle.LARGE, AiCombatMass.NAVAL_HE_FRACTION, true),
	/** 穿甲弹穿过隔层后的舱内爆（N3：10→18，能炸空一个舱）。 */
	AP_CABIN(18.0F, WeaponSpectacle.LARGE, AiCombatMass.NAVAL_CANNON_FRACTION, true),
	/** 穿甲弹在硬甲面上碎裂：小爆，不扣 AI。 */
	SHATTER(4.0F, WeaponSpectacle.SMALL, 0.0, false);

	public final float power;
	public final byte spectacle;
	public final double aiFraction;
	public final boolean loud;

	NavalWarheadKind(float power, byte spectacle, double aiFraction, boolean loud) {
		this.power = power;
		this.spectacle = spectacle;
		this.aiFraction = aiFraction;
		this.loud = loud;
	}
}
