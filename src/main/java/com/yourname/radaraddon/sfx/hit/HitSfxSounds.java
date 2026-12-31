package com.yourname.radaraddon.sfx.hit;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * SFX-HIT-1 sound events (new ids only; files in assets/radaraddon/sounds/hit, entries in sounds.json).
 * 81 existing events and 54 vehicle contacts. Existing events: {ricochet, penetrate, nonpen} x calibre x layer, surface x calibre x {wood, earth, water, concrete} x layer,
 * flyby x calibre x {sub, super} x layer. Played without vanilla attenuation (the client sets the gain), so variable range.
 */
public final class HitSfxSounds {
	public static final DeferredRegister<SoundEvent> SOUND_EVENTS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, "radaraddon");
	private static final Map<String, RegistryObject<SoundEvent>> BY_NAME = new HashMap<>();

	static {
		HitSfxMaterial[] surface = {HitSfxMaterial.WOOD, HitSfxMaterial.EARTH, HitSfxMaterial.WATER, HitSfxMaterial.CONCRETE};
		HitSfxLayer[] layers = {HitSfxLayer.NEAR, HitSfxLayer.MID, HitSfxLayer.FAR};
		for (HitSfxCaliber c : HitSfxCaliber.values()) {
			for (HitSfxLayer l : layers) {
				for (HitSfxKind k : HitSfxKind.values()) {
					if (k == HitSfxKind.SURFACE) {
						for (HitSfxMaterial m : surface) reg(HitSfxRules.eventName(k, c, m, l));
					} else {
						reg(HitSfxRules.eventName(k, c, HitSfxMaterial.STEEL, l));
						if (!k.flyby()) {
							reg(HitSfxRules.armorEvent(HitSfxRules.GROUND, k, c, l));
							reg(HitSfxRules.armorEvent(HitSfxRules.AIRFRAME, k, c, l));
						}
					}
				}
			}
		}
	}

	private HitSfxSounds() {}

	private static void reg(String name) {
		BY_NAME.put(name, SOUND_EVENTS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", name))));
	}

	/** The registered event for a name from {@link HitSfxRules#eventName}, or null. */
	public static SoundEvent get(String name) {
		RegistryObject<SoundEvent> r = name == null ? null : BY_NAME.get(name);
		return r != null && r.isPresent() ? r.get() : null;
	}

	public static int count() { return BY_NAME.size(); }
}
