package com.yourname.radaraddon;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.rotor.RotorKind;
import com.yourname.radaraddon.rotor.RotorRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * One creative tab. Contents stay grouped (sensors → hull → racks → ammo → bread deco → leftovers)
 * so other mods cannot split our pages apart. CTAB-1: the client filters it by sub-category
 * ({@code ctab.CreativeSubTabRules}); bread_deco / fleet_missiles / heavy_bombs tabs were folded in here.
 * Intermediate {@code rocketpod_1..} fill states stay hidden (same as before).
 */
public final class RadarAddonCreativeTabs {

	private RadarAddonCreativeTabs() {}

	static CreativeModeTab all() {
		return CreativeModeTab.builder()
				.withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
				.icon(() -> new ItemStack(RadarAddonMod.SEARCH_RADAR_ITEM.get()))
				.title(Component.translatable("itemGroup.radaraddon"))
				.displayItems((params, out) -> fillAll(out))
				.build();
	}

	private static void fillAll(CreativeModeTab.Output out) {
		Set<Item> seen = new LinkedHashSet<>();
		fillSensors(out, seen);
		fillShip(out, seen);
		fillRacks(out, seen);
		fillAmmo(out, seen);
		fillBreadDeco(out, seen);
		fillBreadStatic(out, seen);
		appendLeftovers(out, seen);
	}

	private static void fillSensors(CreativeModeTab.Output out, Set<Item> seen) {
		add(out, seen,
				RadarAddonMod.SEARCH_RADAR_ITEM, RadarAddonMod.RADAR_ANTENNA_ITEM, RadarAddonMod.RADAR_FEED_ITEM,
				RadarAddonMod.TRACKING_RADAR_ITEM,
				RadarAddonMod.COUNTER_BATTERY_RADAR_ITEM,
				RadarAddonMod.AIRBORNE_RADAR_ITEM, RadarAddonMod.SAPFIR_23_ITEM, RadarAddonMod.N001_ITEM, RadarAddonMod.ZHUK_ME_ITEM, RadarAddonMod.N011M_BARS_ITEM,
				RadarAddonMod.N035_IRBIS_ITEM, RadarAddonMod.N036_BYELKA_ITEM, RadarAddonMod.AESA_ARRAY_ITEM, RadarAddonMod.AIRBORNE_FCR_ITEM,
				RadarAddonMod.SONAR_ITEM,
				RadarAddonMod.ESM_ITEM, RadarAddonMod.MISSILE_WARNING_ITEM, RadarAddonMod.AI_ESM_ITEM,
				RadarAddonMod.COORDINATE_DESIGNATOR_ITEM, RadarAddonMod.CIWS_ITEM, RadarAddonMod.AI_CIWS_ITEM,
				RadarAddonMod.SENSOR_DISPLAY_ITEM, RadarAddonMod.HUD_DISPLAY_ITEM,
				RadarAddonMod.ELECTROOPTICALPOD_2_ITEM, RadarAddonMod.EW_POD_ITEM, RadarAddonMod.GROUND_EW_ITEM,
				com.yourname.radaraddon.heliircm.HeliIrcmRegistry.POD_ITEM,
				com.yourname.radaraddon.heliircm.HeliIrcmRegistry.WINGTIP_LEFT_ITEM,
				com.yourname.radaraddon.heliircm.HeliIrcmRegistry.WINGTIP_RIGHT_ITEM,
				RadarAddonMod.LASER_TARGETING_POD_ITEM, RadarAddonMod.TARGET_POINTER_ITEM,
				RadarAddonMod.DS_CONSOLE_ITEM, RadarAddonMod.DS_FIGURINE_ITEM,
				RadarAddonMod.RAM_SPRAY_ITEM,
				RadarAddonMod.CANNON_SCOPE_ITEM, RadarAddonMod.BATTERY_TELESCOPE_ITEM,
				RadarAddonMod.CANNONSCOPE_1_ITEM, RadarAddonMod.CANNONSCOPE_2_ITEM, RadarAddonMod.PERISCOPE_ITEM,
				RadarAddonMod.AI_MISSILE_ITEM, RadarAddonMod.BVR_AIR_BRAIN_ITEM, RadarAddonMod.AI_SMOKE_ITEM,
				MianbaosModernwarfareModItems.FIRESUPPORTCALLERMORTAR, RadarAddonMod.TACTICAL_RADIO_ITEM,
				RadarAddonMod.BACKPACK_RADIO);
	}

	private static void fillShip(CreativeModeTab.Output out, Set<Item> seen) {
		add(out, seen,
				RadarAddonMod.NAVAL_CANNON_BARREL_ITEM, RadarAddonMod.NAVAL_BUILT_UP_BARREL_ITEM,
				RadarAddonMod.GRAPPLE_BARREL_ITEM, RadarAddonMod.GRAPPLE_BREECH_ITEM,
				RadarAddonMod.NAVAL_BUILT_UP_CHAMBER_ITEM, RadarAddonMod.NAVAL_SCREW_BREECH_ITEM,
				RadarAddonMod.LOYAL_WINGMAN_RACK_ITEM, RadarAddonMod.DRONE_STATION_ITEM,
				RadarAddonMod.BALLISTIC_ASSIST_ITEM, RadarAddonMod.NAVAL_FIRE_COMPUTER_ITEM,
				RadarAddonMod.AMMO_MAGAZINE_ITEM, RadarAddonMod.MISSILE_FUELER_ITEM,
				RadarAddonMod.CANNON_TURRET_ITEM, RadarAddonMod.MG_RCWS_ITEM,
				RadarAddonMod.HEAVY_RCWS_ITEM, RadarAddonMod.HEAVY_RCWS_BARREL_ITEM,
				RadarAddonMod.DUAL_TURRET_ITEM, RadarAddonMod.QUAD_TURRET_ITEM, RadarAddonMod.TURRET_FRAGMENT,
				RadarAddonMod.SHIP_RECYCLE_BIN_ITEM,
				RadarAddonMod.COMPANY_HALL_ITEM, RadarAddonMod.INDUSTRY_GATE_ITEM,
				RadarAddonMod.ENGINE_TELEGRAPH_ITEM, RadarAddonMod.STEERING_GEAR_ITEM, RadarAddonMod.HOVER_YAW_ITEM,
				RadarAddonMod.SUBMERSIBLE_CONTROLLER_ITEM, RadarAddonMod.TORPEDO_NET_ITEM);
		for (RotorKind kind : RotorKind.values()) {
			add(out, seen, RotorRegistry.ITEMS.get(kind));
		}
		add(out, seen,
				MianbaosModernwarfareModItems.SCORCHEDLAND, MianbaosModernwarfareModItems.SCORCHEDLAND_2,
				MianbaosModernwarfareModItems.SCORCHEDSTONE, MianbaosModernwarfareModItems.SCORCHEDSTONE_2,
				MianbaosModernwarfareModItems.SCORCHEDWOOD,
				MianbaosModernwarfareModItems.SEATBLOCK,
				MianbaosModernwarfareModItems.GUNNER_SEAT);
	}

	private static void fillRacks(CreativeModeTab.Output out, Set<Item> seen) {
		add(out, seen,
				MianbaosModernwarfareModItems.RACKCONTROLTERMINAL,
				MianbaosModernwarfareModItems.RACK,
				MianbaosModernwarfareModItems.COMBINED_RACK_2,
				MianbaosModernwarfareModItems.COMBINED_RACK_3,
				MianbaosModernwarfareModItems.COMBINED_RACK_4,
				MianbaosModernwarfareModItems.CLOSE_MISSILE_1RACK,
				MianbaosModernwarfareModItems.CLOSE_MISSILE_2RACK,
				MianbaosModernwarfareModItems.CLOSE_MISSILE_3RACK,
				MianbaosModernwarfareModItems.MEDIUM_MISSILE_RACK, MianbaosModernwarfareModItems.MEDIUM_RADAR_D_RACK,
				MianbaosModernwarfareModItems.FAR_MISSILE_1RACK,
				MianbaosModernwarfareModItems.FAR_MISSILE_2RACK,
				MianbaosModernwarfareModItems.MIXEDRACK,
				MianbaosModernwarfareModItems.MIXEDRACKLASERMISSILE_1,
				MianbaosModernwarfareModItems.MIXEDRACKLASERMISSILE_2,
				MianbaosModernwarfareModItems.MIXEDRACKLASERMISSILE_3,
				MianbaosModernwarfareModItems.MIXEDRACKLASERMISSILE_4,
				MianbaosModernwarfareModItems.LASER_GUIDED_MISSILE_RACK,
				MianbaosModernwarfareModItems.LMUR_305_RACK, MianbaosModernwarfareModItems.LMUR_305_QUAD_RACK,
				MianbaosModernwarfareModItems.ARM_MISSILE_RACK,
				MianbaosModernwarfareModItems.AGM_MISSILE_1RACK,
				MianbaosModernwarfareModItems.AGM_MISSILE_2RACK,
				MianbaosModernwarfareModItems.AGM_MISSILE_3RACK,
				MianbaosModernwarfareModItems.AGM_MISSILE_4RACK,
				MianbaosModernwarfareModItems.AG_MMISSILEMIXED_RACK,
				MianbaosModernwarfareModItems.ATGM_MISSILEMIXEDLAUNCHER,
				MianbaosModernwarfareModItems.ATGM_MISSILEMIXEDLAUNCHER_2,
				MianbaosModernwarfareModItems.ANTITANKMISSILELAUNCHERSIXING,
				MianbaosModernwarfareModItems.ANTITANKMISSILELAUNCHERERXING_LEFT,
				MianbaosModernwarfareModItems.ANTITANKMISSILELAUNCHERERXING_RIGHT,
				MianbaosModernwarfareModItems.TV_GUIDED_MISSILE_RACK,
				MianbaosModernwarfareModItems.ANTITANKEMISSILELAUNCHER,
				MianbaosModernwarfareModItems.BOMBRACK,
				MianbaosModernwarfareModItems.MEDIUM_BOMBRACK,
				MianbaosModernwarfareModItems.CLUSTER_BOMBRACK,
				MianbaosModernwarfareModItems.FIRE_BOMBRACK, MianbaosModernwarfareModItems.GASBOMBRACK,
				MianbaosModernwarfareModItems.LITTILEBOMBRACK,
				MianbaosModernwarfareModItems.AIRMINE_AP_RACK,
				MianbaosModernwarfareModItems.AIRMINE_AT_RACK,
				MianbaosModernwarfareModItems.AIRMINE_FIRE_RACK,
				MianbaosModernwarfareModItems.JDAM_1RACK,
				MianbaosModernwarfareModItems.JDAM_2RACK,
				MianbaosModernwarfareModItems.GLIDEBOMBRACK,
				MianbaosModernwarfareModItems.EARTHPENETRATORBOMBRACK,
				MianbaosModernwarfareModItems.HIGHRESISTANCEBOMBRACK,
				MianbaosModernwarfareModItems.MIXEDBOMBRACK,
				MianbaosModernwarfareModItems.MIXEDMEDIUMBOMBRACK_1,
				MianbaosModernwarfareModItems.MIXEDMEDIUMBOMBRACK_2,
				MianbaosModernwarfareModItems.MIXEDMEDIUMBOMBRACK_3,
				MianbaosModernwarfareModItems.MIXEDJDAMRACK_1,
				MianbaosModernwarfareModItems.MIXEDJDAMRACK_2,
				MianbaosModernwarfareModItems.MIXEDJDAMRACK_3,
				MianbaosModernwarfareModItems.MIXEDGLIDEBOMB_1,
				MianbaosModernwarfareModItems.MIXEDGLIDEBOMB_2,
				MianbaosModernwarfareModItems.MIXEDGLIDEBOMB_3,
				MianbaosModernwarfareModItems.CRUISEMISSILERACK,
				MianbaosModernwarfareModItems.NUCLEARBOMBRACK,
				MianbaosModernwarfareModItems.NUCLEARCRUISEMISSILERACK,
				MianbaosModernwarfareModItems.ROCKETPOD,
				MianbaosModernwarfareModItems.MEDIUMROCKETPOD,
				MianbaosModernwarfareModItems.PORTABLEANTIAIRMISSILELAUNCHER,
				MianbaosModernwarfareModItems.ANTIAIRMISSILELAUNCHERBLOCK,
				MianbaosModernwarfareModItems.ANTIAIRMISSILELAUNCHERLEFT,
				MianbaosModernwarfareModItems.ANTIAIRMISSILELAUNCHERRIGHT,
				MianbaosModernwarfareModItems.MIXEDMISSILELAUNCHER_H_1,
				MianbaosModernwarfareModItems.ANTIAIRMISSILELAUNCHERTHIRD_H_1,
				MianbaosModernwarfareModItems.ANTIAIRMISSILELAUNCHERTHIRD_H_2,
				MianbaosModernwarfareModItems.ANTIAIRMISSILELAUNCHERTHIRD_H_1SAND,
				MianbaosModernwarfareModItems.ANTIAIRMISSILELAUNCHERTHIRD_H_2SAND,
				MianbaosModernwarfareModItems.FLAMELAUNCHER,
				MianbaosModernwarfareModItems.FLAMELAUNCHERBARREL,
				MianbaosModernwarfareModItems.COUNTERMEASURELAUNCHER,
				MianbaosModernwarfareModItems.SMOKELAUNCHERSANXING,
				MianbaosModernwarfareModItems.MULTIPLESMOKELAUNCHERFUHE,
				MianbaosModernwarfareModItems.MULTIPLESMOKELAUNCHERFUHESHASE,
				MianbaosModernwarfareModItems.GROUNDMISSILELAUNCHERHEAD,
				MianbaosModernwarfareModItems.GROUNDMISSILELAUNCHERTAIL,
				MianbaosModernwarfareModItems.FARROCKETSLAUNCHERHEAD,
				MianbaosModernwarfareModItems.FARROCKETSLAUNCHERTAIL,
				MianbaosModernwarfareModItems.FARROCKETHERACK,
				MianbaosModernwarfareModItems.FARROCKETFIRERACK,
				MianbaosModernwarfareModItems.FARROCKETCLUSTERRACK,
				MianbaosModernwarfareModItems.FARROCKETLASERGUIDEDRACK,
				MianbaosModernwarfareModItems.FARROCKETWPRACK,
				MianbaosModernwarfareModItems.COMMANDERSSCOPESMALL_1,
				MianbaosModernwarfareModItems.COMMANDERSSCOPESMALL_2,
				MianbaosModernwarfareModItems.AMMOBOXOPEN,
				MianbaosModernwarfareModItems.CAISSON,
				MianbaosModernwarfareModItems.GEARBOX,
				MianbaosModernwarfareModItems.GEARBOX_2,
				MianbaosModernwarfareModItems.WEAPONBOX,
				RadarAddonMod.ROCKET_RACK_ITEM);
	}

	private static void fillAmmo(CreativeModeTab.Output out, Set<Item> seen) {
		add(out, seen, com.yourname.radaraddon.quad.QuadRegistry.FRAME_ITEM);
		for (var part : com.yourname.radaraddon.quad.QuadPart.values()) add(out, seen, com.yourname.radaraddon.quad.QuadRegistry.item(part));
		add(out, seen,
				RadarAddonMod.NAVAL_AP_SHELL_ITEM, RadarAddonMod.NAVAL_HE_SHELL_ITEM,
				RadarAddonMod.NAVAL_NUKE_SHELL_ITEM, RadarAddonMod.NAVAL_LANDING_POD_ITEM,
				RadarAddonMod.NAVAL_AP_SHOT_ITEM, RadarAddonMod.NAVAL_POWDER_CHARGE_ITEM, RadarAddonMod.GRAPPLE_HOOK_ITEM,
				RadarAddonMod.HELI_SLOT_ITEM, RadarAddonMod.GUIDED_SHELL_ITEM, RadarAddonMod.CANNON_MISSILE_ITEM,
				RadarAddonMod.CLUSTER_MUNITION_ITEM, RadarAddonMod.EMP_ITEM, RadarAddonMod.GAS_SHELL_ITEM,
				RadarAddonMod.ILLUMINATION_SHELL_ITEM, RadarAddonMod.RAP_ITEM,
				RadarAddonMod.ORDINANCE_CORE_ITEM, RadarAddonMod.ORDINANCE_HEAVY_WARHEAD_ITEM,
				RadarAddonMod.ORDINANCE_INLINE_WARHEAD_ITEM, RadarAddonMod.ORDINANCE_THRUSTER_ITEM,
				RadarAddonMod.ORDINANCE_TEL_ITEM, RadarAddonMod.TELESCOPIC_BOOM_ITEM, RadarAddonMod.BOOM_LUFF_HINGE_ITEM, RadarAddonMod.CRANE_CABLE_SHEAVE_ITEM, RadarAddonMod.CRANE_BOOM_HEAD_ITEM, RadarAddonMod.CRANE_HOOK_ITEM, RadarAddonMod.CRANE_DRIVE_ITEM, RadarAddonMod.CRANE_BASE_ITEM, RadarAddonMod.CRANE_TROLLEY_ITEM, RadarAddonMod.CRANE_GANTRY_BASE_ITEM, RadarAddonMod.CRANE_RAIL_ITEM, RadarAddonMod.CRANE_GANTRY_BOGIE_ITEM, RadarAddonMod.SLIDE_RAIL_ITEM, RadarAddonMod.SLIDE_RAIL_DRIVE_ITEM, RadarAddonMod.ORDINANCE_RAIL_ITEM,
				RadarAddonMod.ORDINANCE_BALLISTIC_PYLON_ITEM, RadarAddonMod.ORDINANCE_BALLISTIC_PYLON_TAIL_ITEM,
				RadarAddonMod.ORDINANCE_WARHEAD_AP_ITEM, RadarAddonMod.ORDINANCE_WARHEAD_GAS_ITEM,
				RadarAddonMod.ORDINANCE_WARHEAD_NUKE_ITEM, RadarAddonMod.ORDINANCE_WARHEAD_CLUSTER_ITEM,
				RadarAddonMod.ORDINANCE_WARHEAD_NAPALM_ITEM, RadarAddonMod.ORDINANCE_GUIDE_SARH_ITEM,
				RadarAddonMod.ORDINANCE_GUIDE_ARH_ITEM, RadarAddonMod.ORDINANCE_GUIDE_LASER_ITEM,
				RadarAddonMod.ORDINANCE_ECM_ITEM, RadarAddonMod.ORDINANCE_CHARGE_ITEM,
				MianbaosModernwarfareModItems.CLOSEMISSILE_1, MianbaosModernwarfareModItems.LIGHT_IR_A, MianbaosModernwarfareModItems.CLOSEMISSILE_2, MianbaosModernwarfareModItems.LIGHT_IR_B, MianbaosModernwarfareModItems.LIGHT_IR_C,
				MianbaosModernwarfareModItems.CLOSEMISSILE_3,
				MianbaosModernwarfareModItems.MEDIUM_MISSILE, MianbaosModernwarfareModItems.MEDIUM_RADAR_A, MianbaosModernwarfareModItems.MEDIUM_RADAR_D, MianbaosModernwarfareModItems.LASER_GUIDED_MISSILE,
				MianbaosModernwarfareModItems.FAR_MISSILE_1, MianbaosModernwarfareModItems.FAR_MISSILE_2,
				MianbaosModernwarfareModItems.ARM_MISSILE,
				MianbaosModernwarfareModItems.AGMMISSILE_1, MianbaosModernwarfareModItems.AGMMISSILE_2,
				MianbaosModernwarfareModItems.AGMMISSILE_3, MianbaosModernwarfareModItems.AGMMISSILE_4,
				MianbaosModernwarfareModItems.TVGUIDEDMISSILE,
				MianbaosModernwarfareModItems.LMUR_305,
				MianbaosModernwarfareModItems.ANTITANKMISSILE_1, MianbaosModernwarfareModItems.ANTITANKMISSILE_2,
				MianbaosModernwarfareModItems.LITTLEBOMBITEM, MianbaosModernwarfareModItems.BOMBITEM,
				MianbaosModernwarfareModItems.MEDIUM_BOMBITEM, MianbaosModernwarfareModItems.CLUSTERBOMBITEM,
				MianbaosModernwarfareModItems.FIRE_BOMBITEM, MianbaosModernwarfareModItems.GASBOMBITEM,
				MianbaosModernwarfareModItems.AIRMINE_AP_ITEM,
				MianbaosModernwarfareModItems.AIRMINE_AT_ITEM, MianbaosModernwarfareModItems.AIRMINE_FIRE_ITEM,
				MianbaosModernwarfareModItems.ANTITANKMINE, MianbaosModernwarfareModItems.GASMINE,
				MianbaosModernwarfareModItems.FIREMINE,
				MianbaosModernwarfareModItems.JDAM_1,
				MianbaosModernwarfareModItems.JDAM_2, MianbaosModernwarfareModItems.GLIDEBOMBITEM,
				MianbaosModernwarfareModItems.EARTHPENETRATORBOMBITEM, MianbaosModernwarfareModItems.HIGHRESISTANCEBOMB,
				MianbaosModernwarfareModItems.NUCLEARBOMBITEM,
				MianbaosModernwarfareModItems.CRUISEMISSILEITEM, MianbaosModernwarfareModItems.KH101, MianbaosModernwarfareModItems.HEAVY_NUCLEAR_CRUISE, MianbaosModernwarfareModItems.NUCLEARCRUISEMISSILEITEM,
				MianbaosModernwarfareModItems.GROUNDMISSILE_1ITEM, MianbaosModernwarfareModItems.GROUNDMISSILE_2ITEM,
				MianbaosModernwarfareModItems.GROUNDMISSILE_3ITEM,
				MianbaosModernwarfareModItems.GROUNDNUCLEARCRUISEMISSILEITEM,
				MianbaosModernwarfareModItems.HIGHEXPLOSIVETORPEDOITEM,
				MianbaosModernwarfareModItems.HIGHEXPLOSIVEGUIDEDTORPEDOITEM,
				MianbaosModernwarfareModItems.ROCKETS,
				MianbaosModernwarfareModItems.FARROCKETSEXPLOSION,
				MianbaosModernwarfareModItems.FARROCKETSFIRE,
				MianbaosModernwarfareModItems.FARROCKETSWP,
				MianbaosModernwarfareModItems.FARROCKETSCLUSTER,
				MianbaosModernwarfareModItems.FARROCKETLASERGUIDED,
				MianbaosModernwarfareModItems.MORTARAMMO,
				MianbaosModernwarfareModItems.MORTARFIREAMMO,
				MianbaosModernwarfareModItems.MORTARGASAMMO,
				MianbaosModernwarfareModItems.MORTARSMOKEAMMO,
				MianbaosModernwarfareModItems.MORTARLASERGUIDEDAMMO,
				MianbaosModernwarfareModItems.MORTARAIRBURSTAMMO,
				MianbaosModernwarfareModItems.LASERPOINTER,
				MianbaosModernwarfareModItems.PORTABLEANTIAIRMISSILE,
				MianbaosModernwarfareModItems.PORTABLEANTIAIRMISSILE_2,
				MianbaosModernwarfareModItems.PORTABLEANTIMISSILEMISSILE,
				MianbaosModernwarfareModItems.COUNTERMEASUREAMMO,
				MianbaosModernwarfareModItems.SMOKELAUNCHERAMMO,
				MianbaosModernwarfareModItems.CLUSTERBOMBBLOCK, MianbaosModernwarfareModItems.CRUISEMISSILEBLOCK,
				MianbaosModernwarfareModItems.FIRE_BOMB, MianbaosModernwarfareModItems.GASBOMB,
				MianbaosModernwarfareModItems.LITTILEBOMBBLOCK,
				MianbaosModernwarfareModItems.GROUNDMISSILE_1, MianbaosModernwarfareModItems.GROUNDMISSILE_2,
				MianbaosModernwarfareModItems.GROUNDMISSILE_3,
				MianbaosModernwarfareModItems.GROUNDNUCLEARCRUISEMISSILE,
				MianbaosModernwarfareModItems.NUCLEARCRUISEMISSILE,
				MianbaosModernwarfareModItems.HIGHEXPLOSIVETORPEDOBLOCK,
				MianbaosModernwarfareModItems.HIGHEXPLOSIVEGUIDEDTORPEDOBLOCK);
	}

	/** CTAB-1: the former bread_deco tab, in its own order, before the leftovers (DECOR sub-tab). */
	private static void fillBreadDeco(CreativeModeTab.Output out, Set<Item> seen) {
		for (RegistryObject<Item> item : com.yourname.radaraddon.bread.deco.BreadDecoBlocks.tabItems()) {
			add(out, seen, item);
		}
	}

	/** BREAD-B1: the generated shape-only bread blocks, in the jar's order (colour families stay together). */
	private static void fillBreadStatic(CreativeModeTab.Output out, Set<Item> seen) {
		for (var item : com.yourname.radaraddon.bread.init.BreadPanels.items()) add(out, seen, item);
		for (RegistryObject<Item> item : com.yourname.radaraddon.bread.init.BreadStaticBlocks.ITEMS) {
			add(out, seen, item);
		}
	}

	/** New {@code radaraddon:*} items land at the end instead of vanishing. */
	private static void appendLeftovers(CreativeModeTab.Output out, Set<Item> seen) {
		for (Item item : ForgeRegistries.ITEMS) {
			ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
			if (id == null || !RadarAddonMod.MOD_ID.equals(id.getNamespace())) {
				continue;
			}
			if (hidden(id.getPath()) || !seen.add(item)) {
				continue;
			}
			out.accept(item);
		}
	}

	private static boolean hidden(String path) {
		return com.yourname.radaraddon.industry.Industry.hidden(path) || path.startsWith("rocketpod_")
				|| "warium_frag".equals(path)
				|| "jetradar".equals(path)
				|| "runway".equals(path)
				|| "carrier".equals(path)
				|| "aircraft_bay".equals(path)
				|| "carrier_deck".equals(path)
				|| "ai_artillery".equals(path)
				|| "air_strike_controller".equals(path)
				|| "ai_deny_zone".equals(path)
				|| "hangar".equals(path)
				|| "adventure_daily".equals(path)
				|| "route_board".equals(path)
				|| "airship_gasbag".equals(path)
				|| "airship_ballast".equals(path)
				|| "airship_drive_coupler".equals(path)
				|| "airship_helm_console".equals(path)
				|| "dianzuan".equals(path)
				|| "chennelchanger".equals(path)
				|| "coordinatechanger".equals(path)
				|| "terminalconector".equals(path)
				|| "terminalsaver".equals(path)
				|| "movementtracker".equals(path)
				|| "heavy_rocket".equals(path)
				|| "rocket_warhead".equals(path)
				|| "rocket_fuel_tank".equals(path)
				|| "rocket_thruster".equals(path)
				|| "laser_targeting_pod".equals(path)
				|| "turret_ring".equals(path)
				|| "turret_ring_part".equals(path)
				|| "turret_trunnion".equals(path)
				|| "turret_elevation".equals(path)
				|| "crew_seat_driver".equals(path)
				|| "crew_seat_gunner".equals(path)
				|| "crew_seat_commander".equals(path);
	}

	@SafeVarargs
	private static void add(CreativeModeTab.Output out, Set<Item> seen, RegistryObject<? extends Item>... items) {
		for (RegistryObject<? extends Item> obj : items) {
			if (obj == null || !obj.isPresent()) {
				continue;
			}
			add(out, seen, obj.get());
		}
	}

	private static void add(CreativeModeTab.Output out, Set<Item> seen, ItemLike like) {
		if (like == null) {
			return;
		}
		Item item = like.asItem();
		if (item == null || item == Items.AIR) {
			return;
		}
		ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
		if (id != null && hidden(id.getPath())) {
			seen.add(item);
			return;
		}
		if (!seen.add(item)) {
			return;
		}
		if (out != null) {
			out.accept(like);
		}
	}
}
