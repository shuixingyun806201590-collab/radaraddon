package com.yourname.radaraddon.cannon.rotary;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * ROT-1 small rotary cannon firing sounds, registered ahead of the gun itself (1b not started): start when it begins to fire,
 * a 0.84 s loop held while it fires, stop when it ceases. Audio: the game Forts' minigun (`mini_gun_fire_01`), split by
 * docs/ai/assets/forts_minigun_audio_20261117 and installed by tools/ai/rotary/install_forts_minigun_sounds.py; bundling
 * decided by the user 11-17 (see sounds/ATTRIBUTION.txt). New ids only (rotary_cannon_fire / _far belong to the CIWS).
 * Top-level class.
 */
public final class RotarySounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, "radaraddon");
    public static final RegistryObject<SoundEvent> BURST_START = sound("rotary_cannon_burst_start");
    public static final RegistryObject<SoundEvent> BURST_LOOP = sound("rotary_cannon_burst_loop");
    public static final RegistryObject<SoundEvent> BURST_STOP = sound("rotary_cannon_burst_stop");

    private RotarySounds() {}

    private static RegistryObject<SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", name)));
    }

    public static void register(IEventBus bus) {
        SOUNDS.register(bus);
    }
}
