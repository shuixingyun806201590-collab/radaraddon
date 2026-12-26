package com.yourname.radaraddon.limb;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Short mono cues are played at world points, including on a moving VS. */
final class StalkerSounds {
    static final DeferredRegister<SoundEvent> SOUNDS=DeferredRegister.create(ForgeRegistries.SOUND_EVENTS,"radaraddon");
    static final RegistryObject<SoundEvent> SERVO=event("servo_loop"), ALERT=event("alert_pulse"),
            SCRAPE=event("claw_scrape"), CHARGE=event("charge_hiss"), IMPACT=event("slam_impact"), SPARK=event("crippled_spark");

    private static RegistryObject<SoundEvent> event(String key) {
        String name="stalker."+key;
        return SOUNDS.register(name,()->SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon",name)));
    }

    static void play(ServerLevel level, Vec3 p, RegistryObject<SoundEvent> cue, float volume, float pitch) {
        if (p!=null) level.playSound(null,BlockPos.containing(p),cue.get(),SoundSource.HOSTILE,volume,pitch);
    }
}
