package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * AI 导弹进攻弹种：物品 agmmissile_2 / far_missile_2 / groundmissile_3。
 * 拦截弹 portableantimissilemissile 不在这里，由 {@code ai_esm} 发射。
 */
public enum AiMissileKind {
	AGM2(0, "radaraddon:agm_2tanshe", TaovHeBlast.AGM2_POWER, false, "PROPORTIONAL", 1200, AamKind.NONE),
	FAR2(1, "radaraddon:farmissile_2tanshe", TaovHeBlast.VLS_SAM_POWER, false, "PROPORTIONAL", 900, AamKind.ARH_FOX3_FAR),
	VLS_SAM(2, "radaraddon:groundmissile_3tanshe", TaovHeBlast.VLS_SAM_POWER, true, "PROPORTIONAL", 600, AamKind.VLS_SAM);

	public static final float HE_MIN = 4.0F;
	public static final float HE_MAX = 24.0F;

	private final int id;
	private final ResourceLocation entityId;
	private final float defaultHe;
	private final boolean defaultVls;
	private final String guidanceTag;
	private final int defaultCooldownTicks;
	private final AamKind aamKind;

	AiMissileKind(int id, String entityId, float defaultHe, boolean defaultVls, String guidanceTag,
				  int defaultCooldownTicks, AamKind aamKind) {
		this.id = id;
		this.entityId = new ResourceLocation(entityId);
		this.defaultHe = defaultHe;
		this.defaultVls = defaultVls;
		this.guidanceTag = guidanceTag;
		this.defaultCooldownTicks = defaultCooldownTicks;
		this.aamKind = aamKind;
	}

	public int id() {
		return id;
	}

	public ResourceLocation entityId() {
		return entityId;
	}

	public float defaultHe() {
		return defaultHe;
	}

	public boolean defaultVls() {
		return defaultVls;
	}

	public String guidanceTag() {
		return guidanceTag;
	}

	public int defaultCooldownTicks() {
		return defaultCooldownTicks;
	}

	public AamKind aamKind() {
		return aamKind;
	}

	/** 空空/垂发防空走 SeekerBrain 诱饵；AGM 走 DecoyBreakLock。 */
	public void stampSeeker(Entity missile) {
		if (missile == null) return;
		if (aamKind != null && aamKind.isAam()) {
			aamKind.tag(missile);
		}
	}

	public String zhName() {
		return switch (this) {
			case AGM2 -> "AGM-2";
			case FAR2 -> "远程弹-2";
			case VLS_SAM -> "垂发-3";
		};
	}

	public static AiMissileKind byId(int id) {
		for (AiMissileKind k : values()) {
			if (k.id == id) return k;
		}
		return AGM2;
	}

	public static float clampHe(float power) {
		return Mth.clamp(power, HE_MIN, HE_MAX);
	}
}
