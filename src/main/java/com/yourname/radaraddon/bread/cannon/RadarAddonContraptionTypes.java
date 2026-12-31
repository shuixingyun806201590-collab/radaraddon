package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.ContraptionType;
import net.minecraft.resources.ResourceLocation;

/**
 * Create contraption types owned by radaraddon (CBC mount assemblies).
 */
public final class RadarAddonContraptionTypes {
	public static final ContraptionType MOUNTED_ANTIAIR_LAUNCHER = ContraptionType.register(
			new ResourceLocation("radaraddon", "mounted_antiair_launcher").toString(),
			MountedAntiairLauncherContraption::new);
	public static final ContraptionType MOUNTED_AIRCRAFT_CANNON = ContraptionType.register(
			new ResourceLocation("radaraddon", "mounted_aircraft_cannon").toString(),
			com.yourname.radaraddon.cannon.MountedAircraftCannonContraption::new);
	public static final ContraptionType MOUNTED_WEAPON_RACK = ContraptionType.register(
			new ResourceLocation("radaraddon", "mounted_weapon_rack").toString(),
			MountedRackContraption::new);
	public static final ContraptionType MOUNTED_FLAME_LAUNCHER = ContraptionType.register(
			new ResourceLocation("radaraddon", "mounted_flame_launcher").toString(),
			MountedFlameLauncherContraption::new);
	public static final ContraptionType MOUNTED_FAR_ROCKET_LAUNCHER = ContraptionType.register(
			new ResourceLocation("radaraddon", "mounted_far_rocket_launcher").toString(),
			MountedFarRocketContraption::new);
	public static final ContraptionType MOUNTED_QUAD = ContraptionType.register(
			new ResourceLocation("radaraddon", "mounted_quad_frame").toString(),
			com.yourname.radaraddon.quad.MountedQuadContraption::new);
	public static final ContraptionType MOUNTED_ORDINANCE = ContraptionType.register(
			new ResourceLocation("radaraddon", "mounted_ordinance").toString(),
			MountedOrdinanceContraption::new);
	public static final ContraptionType MOUNTED_TARGET_POINTER = ContraptionType.register(
			new ResourceLocation("radaraddon", "mounted_target_pointer").toString(),
			MountedTargetPointerContraption::new);
	public static final ContraptionType LOYAL_WINGMAN = ContraptionType.register(
			new ResourceLocation("radaraddon", "loyal_wingman").toString(),
			com.yourname.radaraddon.wingman.LoyalWingmanContraption::new);
	public static final ContraptionType ORDINANCE_TEL = ContraptionType.register(
			new ResourceLocation("radaraddon", "ordinance_tel").toString(),
			com.yourname.radaraddon.ordnance.OrdinanceTelContraption::new);
	/** RIG-0 (PL-013 flat crane): one crane part. */
	public static final ContraptionType CRANE_PART = ContraptionType.register(
			new ResourceLocation("radaraddon", "crane_part").toString(),
			com.yourname.radaraddon.crane.rig.CranePartContraption::new);

	/** CVBG-RAIL-1: a ship riding a slide rail (transition.rail.RailCarriageContraption). */
	public static final ContraptionType RAIL_CARRIAGE = ContraptionType.register(
			new ResourceLocation("radaraddon", "rail_carriage").toString(),
			com.yourname.radaraddon.transition.rail.RailCarriageContraption::new);

	private RadarAddonContraptionTypes() {}

	public static void prepare() {
		// Force class init so ContraptionType.register runs before worlds load.
	}
}
