package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;

/**
 * BVR 出膛弹种：空战 far/close，对地 AGM。顶层类，勿塞进 BE。
 */
public final class BvrAirShot {

	public static final ResourceLocation FAR = new ResourceLocation("radaraddon", "farmissile_1tanshe");
	public static final ResourceLocation CLOSE = new ResourceLocation("radaraddon", "closemissile_1tanshe");
	public static final ResourceLocation AGM = new ResourceLocation("radaraddon", "agm_1tanshe");
	public static final double AIR_Y = 85.0;
	public static final double CLOSE_RANGE = 200.0;

	private BvrAirShot() {}

	public static boolean airTarget(double ownY, double tgtY, AABB tgtBox) {
		double cy = tgtY;
		if (tgtBox != null) {
			cy = (tgtBox.minY + tgtBox.maxY) * 0.5;
		}
		if (cy >= AIR_Y) return true;
		if (ownY >= AIR_Y && Math.abs(cy - ownY) < 40.0) return true;
		return false;
	}

	public static ResourceLocation entityId(boolean air, double horiz) {
		if (!air) return AGM;
		if (horiz >= CLOSE_RANGE) return FAR;
		return CLOSE;
	}

	public static AamKind seeker(ResourceLocation id) {
		if (id == null) return AamKind.NONE;
		if (FAR.equals(id)) return AamKind.ARH_FOX3_FAR;
		if (CLOSE.equals(id)) return AamKind.IR_FOX2;
		return AamKind.NONE;
	}

	public static float he(ResourceLocation id) {
		if (id == null) return TaovHeBlast.AGM1_POWER;
		if (FAR.equals(id)) return 10.0F;
		if (CLOSE.equals(id)) return TaovHeBlast.VLS_SAM_POWER;
		return TaovHeBlast.AGM1_POWER;
	}

	public static String guidance(ResourceLocation id) {
		if (id != null && AGM.equals(id)) return "PROPORTIONAL";
		return "PROPORTIONAL";
	}
}
