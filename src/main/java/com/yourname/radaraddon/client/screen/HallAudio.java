package com.yourname.radaraddon.client.screen;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/** Client-only cues resolved by sounds.json. Never broadcast a click to other players. */
enum HallAudio {
    POWER("power",.46f,3500), RADAR("radar",.21f,900), TERMINAL("terminal",.55f,700),
    MAP("map",.58f,800), FOLDER("folder",.50f,900), FAX("fax",.65f,1700),
    GLITCH("glitch",.26f,2100), ALERT("alert",.20f,15000);

    private final SoundEvent event;
    private final float volume;
    private final int cooldown;
    private long next;
    HallAudio(String id,float volume,int cooldown) {
        event=SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon","hall07."+id));
        this.volume=volume;
        this.cooldown=cooldown;
    }
    void play() {
        long now=Util.getMillis();
        if(now<next) return;
        next=now+cooldown;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event,1,volume));
    }
}
