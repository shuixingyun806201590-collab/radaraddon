
/*
 *	MCreator note: This file will be REGENERATED on each build.
 */
package com.yourname.radaraddon.bread.init;

import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.DeferredRegister;

import net.minecraft.world.effect.MobEffect;

import com.yourname.radaraddon.bread.potion.ZapedMobEffect;
import com.yourname.radaraddon.bread.potion.UAVonlineMobEffect;
import com.yourname.radaraddon.bread.potion.TargetpointerlockedMobEffect;
import com.yourname.radaraddon.bread.potion.RadarscanMobEffect;
import com.yourname.radaraddon.bread.potion.RadarLockonMobEffect;
import com.yourname.radaraddon.bread.potion.MedicalkitnoMobEffect;
import com.yourname.radaraddon.bread.potion.MedicalhealingMobEffect;
import com.yourname.radaraddon.bread.potion.Lockon2MobEffect;
import com.yourname.radaraddon.bread.potion.LasermissilelaunchercooldownMobEffect;
import com.yourname.radaraddon.bread.potion.JamedMobEffect;
import com.yourname.radaraddon.bread.potion.GasMobEffect;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;

public class MianbaosModernwarfareModMobEffects {
	public static final DeferredRegister<MobEffect> REGISTRY = DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, MianbaosModernwarfareMod.MODID);
	public static final RegistryObject<MobEffect> MEDICALKITNO = REGISTRY.register("medicalkitno", () -> new MedicalkitnoMobEffect());
	public static final RegistryObject<MobEffect> RADAR_LOCKON = REGISTRY.register("radar_lockon", () -> new RadarLockonMobEffect());
	public static final RegistryObject<MobEffect> LOCKON_2 = REGISTRY.register("lockon_2", () -> new Lockon2MobEffect());
	public static final RegistryObject<MobEffect> RADARSCAN = REGISTRY.register("radarscan", () -> new RadarscanMobEffect());
	public static final RegistryObject<MobEffect> GAS = REGISTRY.register("gas", () -> new GasMobEffect());
	public static final RegistryObject<MobEffect> MEDICALHEALING = REGISTRY.register("medicalhealing", () -> new MedicalhealingMobEffect());
	public static final RegistryObject<MobEffect> UAVONLINE = REGISTRY.register("uavonline", () -> new UAVonlineMobEffect());
	public static final RegistryObject<MobEffect> TARGETPOINTERLOCKED = REGISTRY.register("targetpointerlocked", () -> new TargetpointerlockedMobEffect());
	public static final RegistryObject<MobEffect> JAMED = REGISTRY.register("jamed", () -> new JamedMobEffect());
	public static final RegistryObject<MobEffect> ZAPED = REGISTRY.register("zaped", () -> new ZapedMobEffect());
	public static final RegistryObject<MobEffect> LASERMISSILELAUNCHERCOOLDOWN = REGISTRY.register("lasermissilelaunchercooldown", () -> new LasermissilelaunchercooldownMobEffect());
}
