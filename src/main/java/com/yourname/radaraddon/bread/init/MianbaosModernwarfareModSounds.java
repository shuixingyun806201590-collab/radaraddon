
/*
 *    MCreator note: This file will be REGENERATED on each build.
 */
package com.yourname.radaraddon.bread.init;

import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.DeferredRegister;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.resources.ResourceLocation;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.init.ModSounds;

public class MianbaosModernwarfareModSounds {
	public static final DeferredRegister<SoundEvent> REGISTRY = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MianbaosModernwarfareMod.MODID);
	/** Siege soldiers' shot and the fly-by of their rounds (Musket Mod sounds, MIT; see sounds/ATTRIBUTION.txt). Additive IDs. */
	public static final RegistryObject<SoundEvent> MUSKET_FIRE = REGISTRY.register("musket_fire", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "musket_fire")));
	public static final RegistryObject<SoundEvent> MUSKET_FLY_BY = REGISTRY.register("musket_fly_by", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "musket_fly_by")));
	public static final RegistryObject<SoundEvent> ANTIMANGRENADELAUNHER = REGISTRY.register("antimangrenadelaunher", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "antimangrenadelaunher")));
	public static final RegistryObject<SoundEvent> MEDICAL_KITS = REGISTRY.register("medical_kits", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "medical_kits")));
	public static final RegistryObject<SoundEvent> MEDICAL_PACK = REGISTRY.register("medical_pack", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "medical_pack")));
	public static final RegistryObject<SoundEvent> APS_FIRE = REGISTRY.register("aps_fire", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "aps_fire")));
	public static final RegistryObject<SoundEvent> APS_ON = REGISTRY.register("aps_on", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "aps_on")));
	public static final RegistryObject<SoundEvent> APS_OFF = REGISTRY.register("aps_off", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "aps_off")));
	public static final RegistryObject<SoundEvent> LASERPRESSINGSYSTEM_ON = REGISTRY.register("laserpressingsystem_on", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "laserpressingsystem_on")));
	public static final RegistryObject<SoundEvent> SMOKELAUNCHER = REGISTRY.register("smokelauncher", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "smokelauncher")));
	public static final RegistryObject<SoundEvent> SMOKEEXPLODE = REGISTRY.register("smokeexplode", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "smokeexplode")));
	public static final RegistryObject<SoundEvent> ROCKET_LAUNCHER = REGISTRY.register("rocket_launcher", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "rocket_launcher")));
	public static final RegistryObject<SoundEvent> COUNTERMEASURE_LAUNCHER = REGISTRY.register("countermeasure_launcher", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "countermeasure_launcher")));
	public static final RegistryObject<SoundEvent> MISSILE_LAUNCHER = REGISTRY.register("missile_launcher", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "missile_launcher")));
	/** Alias — already registered by {@link ModSounds}; do not DeferredRegister again. */
	public static final RegistryObject<SoundEvent> MISSILE_EXPLODE = ModSounds.MISSILE_EXPLODE;
	public static final RegistryObject<SoundEvent> MISSILELAUNCH = REGISTRY.register("missilelaunch", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "missilelaunch")));
	public static final RegistryObject<SoundEvent> MORTAR_LAUNCH = REGISTRY.register("mortar_launch", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "mortar_launch")));
	public static final RegistryObject<SoundEvent> BOMB_EXPLODE_3 = REGISTRY.register("bomb_explode_3", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "bomb_explode_3")));
	public static final RegistryObject<SoundEvent> FAR_ROCKETS_LAUNCH = REGISTRY.register("far_rockets_launch", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "far_rockets_launch")));
	public static final RegistryObject<SoundEvent> EXPLODE_FAR_SOUND = REGISTRY.register("explode_far_sound", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "explode_far_sound")));
	public static final RegistryObject<SoundEvent> NEW_ROCKET_EXPLODE = REGISTRY.register("new_rocket_explode", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "new_rocket_explode")));
	public static final RegistryObject<SoundEvent> NEW_LITTLE_BOMB_EXPLODE = REGISTRY.register("new_little_bomb_explode", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "new_little_bomb_explode")));
	public static final RegistryObject<SoundEvent> EXPLODE_FAR_SOUND2 = REGISTRY.register("explode_far_sound2", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "explode_far_sound2")));
	public static final RegistryObject<SoundEvent> EXPLODE_FAR_SOUND3 = REGISTRY.register("explode_far_sound3", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "explode_far_sound3")));
	public static final RegistryObject<SoundEvent> EXPLODE_FAR_SOUND4 = REGISTRY.register("explode_far_sound4", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "explode_far_sound4")));
	public static final RegistryObject<SoundEvent> EXPLODE_FAR_SOUND5 = REGISTRY.register("explode_far_sound5", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "explode_far_sound5")));
	public static final RegistryObject<SoundEvent> WATER_EXPLOSION = REGISTRY.register("water_explosion", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "water_explosion")));
	public static final RegistryObject<SoundEvent> NEW_MORTAR_EXPLODE2 = REGISTRY.register("new_mortar_explode2", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "new_mortar_explode2")));
	public static final RegistryObject<SoundEvent> AUTOCANNONFIRE_FAR_SOUND = REGISTRY.register("autocannonfire_far_sound", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "autocannonfire_far_sound")));
	public static final RegistryObject<SoundEvent> TURRET_HURT = REGISTRY.register("turret_hurt", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "turret_hurt")));
	public static final RegistryObject<SoundEvent> TURRET_DAMAGE = REGISTRY.register("turret_damage", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "turret_damage")));
	public static final RegistryObject<SoundEvent> DRONE_SERCHING = REGISTRY.register("drone_serching", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "drone_serching")));
	public static final RegistryObject<SoundEvent> DRONE_FLY = REGISTRY.register("drone_fly", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "drone_fly")));
	public static final RegistryObject<SoundEvent> DRONE_ALERM = REGISTRY.register("drone_alerm", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "drone_alerm")));
	public static final RegistryObject<SoundEvent> DRONE_CALL = REGISTRY.register("drone_call", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "drone_call")));
	public static final RegistryObject<SoundEvent> NUKE_EXPLODE = REGISTRY.register("nuke_explode", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "nuke_explode")));
	public static final RegistryObject<SoundEvent> LASER_FIRE = REGISTRY.register("laser_fire", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "laser_fire")));
	public static final RegistryObject<SoundEvent> NEW_CANNONFIRE_FAR = REGISTRY.register("new_cannonfire_far", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "new_cannonfire_far")));
	public static final RegistryObject<SoundEvent> BULLET_FLYBY = REGISTRY.register("bullet_flyby", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "bullet_flyby")));
	public static final RegistryObject<SoundEvent> NEW_AUTOCANNON_FIRE = REGISTRY.register("new_autocannon_fire", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "new_autocannon_fire")));
	public static final RegistryObject<SoundEvent> NEW_MACHINEGUN_FIRE = REGISTRY.register("new_machinegun_fire", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "new_machinegun_fire")));
	public static final RegistryObject<SoundEvent> RADIO = REGISTRY.register("radio", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "radio")));
	public static final RegistryObject<SoundEvent> HELICOPTER_ENGIN_FAR = REGISTRY.register("helicopter_engin_far", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "helicopter_engin_far")));
	public static final RegistryObject<SoundEvent> HELICOPTER_ENGIN = REGISTRY.register("helicopter_engin", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "helicopter_engin")));
	public static final RegistryObject<SoundEvent> HELICOPTER_ENGIN_START = REGISTRY.register("helicopter_engin_start", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "helicopter_engin_start")));
	public static final RegistryObject<SoundEvent> ROTARY_CANNON_FIRE = REGISTRY.register("rotary_cannon_fire", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "rotary_cannon_fire")));
	public static final RegistryObject<SoundEvent> ROTARY_CANNON_FIRE_FAR = REGISTRY.register("rotary_cannon_fire_far", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "rotary_cannon_fire_far")));
	public static final RegistryObject<SoundEvent> DRONE_TRACK_WALK = REGISTRY.register("drone_track_walk", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "drone_track_walk")));
	public static final RegistryObject<SoundEvent> SHELL_RACK_EXPLODE = REGISTRY.register("shell_rack_explode", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "shell_rack_explode")));
	public static final RegistryObject<SoundEvent> HEAVY_MACHINE_GUN_FIRE_CLOSE = REGISTRY.register("heavy_machine_gun_fire_close", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "heavy_machine_gun_fire_close")));
	public static final RegistryObject<SoundEvent> HEAVY_MACHINE_GUN_FIRE_FAR = REGISTRY.register("heavy_machine_gun_fire_far", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "heavy_machine_gun_fire_far")));
	public static final RegistryObject<SoundEvent> MACHINE_GUN_EXPLODE = REGISTRY.register("machine_gun_explode", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "machine_gun_explode")));
	public static final RegistryObject<SoundEvent> ROCKET_POD_FIRE = REGISTRY.register("rocket_pod_fire", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "rocket_pod_fire")));
	public static final RegistryObject<SoundEvent> ROCKET_POD_FIRE_FAR = REGISTRY.register("rocket_pod_fire_far", () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "rocket_pod_fire_far")));
}
