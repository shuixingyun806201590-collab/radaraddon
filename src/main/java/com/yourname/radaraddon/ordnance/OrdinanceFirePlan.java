package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.GuidanceMode;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 发射时写入弹体的剖面。顶层类：禁止做成 Block/Screen/tick 内部类型。
 */
public final class OrdinanceFirePlan {

	/** 红石/无火控：沿用中等高抛。 */
	public static final byte PROF_AUTO = 0;
	/** 射击计算机低空突防：贴地约 15 格，前视爬升避障。 */
	public static final byte PROF_LOW = 1;
	/** 射击计算机高空突防：陡爬到 6000 平飞，末端近垂直俯冲。 */
	public static final byte PROF_HIGH = 2;
	/** 火控雷达：S-300/S-400 式重型防空，追高机动目标。 */
	public static final byte PROF_SAM = 3;
	/** 机载空地高超：先自由落体离开载机，再点火高抛俯冲。 */
	public static final byte PROF_ALBM = 4;

	public static boolean validProfile(int profile) { return profile >= PROF_AUTO && profile <= PROF_ALBM; }
	public static boolean needsGps(int profile) { return profile == PROF_LOW || profile == PROF_HIGH || profile == PROF_ALBM; }

	/** SAM requires a radar guide; other native profiles retain the fitted seeker's own steering contract. */
	public static int profiles(OrdinanceKind guide) {
		int all = (1 << (PROF_ALBM + 1)) - 1;
		return guide == OrdinanceKind.GUIDE_ARH || guide == OrdinanceKind.GUIDE_SARH ? all : all & ~(1 << PROF_SAM);
	}

	public byte profile = PROF_AUTO;
	public boolean leadGuide;
	public long shipId;
	@Nullable
	public Vec3 gps;

	public OrdinanceFirePlan() {}

	public static boolean isAlbm(byte profile) {
		return profile == PROF_ALBM;
	}

	public static boolean highLoft(byte profile) {
		return profile == PROF_HIGH || profile == PROF_ALBM;
	}

	public static byte airborneClamp(byte profile) {
		if (profile == PROF_SAM || profile == PROF_HIGH || profile == PROF_ALBM) {
			return profile;
		}
		return PROF_ALBM;
	}

	public static byte cycleAirborne(byte profile) {
		return switch (airborneClamp(profile)) {
			case PROF_SAM -> PROF_HIGH;
			case PROF_HIGH -> PROF_ALBM;
			default -> PROF_SAM;
		};
	}

	public static String airborneHud(byte profile) {
		return switch (airborneClamp(profile)) {
			case PROF_SAM -> "SAM";
			case PROF_HIGH -> "BAL";
			default -> "HAS";
		};
	}

	public static String airborneZh(byte profile) {
		return switch (airborneClamp(profile)) {
			case PROF_SAM -> "重型防空";
			case PROF_HIGH -> "弹道突防";
			default -> "空地高超";
		};
	}

	public static OrdinanceFirePlan cic(boolean highAlt, long shipId, @Nullable Vec3 gps) {
		OrdinanceFirePlan p = new OrdinanceFirePlan();
		p.profile = highAlt ? PROF_HIGH : PROF_LOW;
		p.shipId = shipId;
		p.gps = gps;
		return p;
	}

	public static OrdinanceFirePlan sam(GuidanceMode mode, long shipId, @Nullable Vec3 gps) {
		OrdinanceFirePlan p = new OrdinanceFirePlan();
		p.profile = PROF_SAM;
		p.leadGuide = mode != null && mode != GuidanceMode.PROPORTIONAL;
		p.shipId = shipId;
		p.gps = gps;
		return p;
	}

	public static OrdinanceFirePlan albm(long shipId, @Nullable Vec3 gps) {
		OrdinanceFirePlan p = new OrdinanceFirePlan();
		p.profile = PROF_ALBM;
		p.shipId = shipId;
		p.gps = gps;
		return p;
	}
}
