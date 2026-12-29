package com.yourname.radaraddon.linecharge.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * UR77-4: the line-charge rocket's motor roar, one play of the launch clip that follows the rocket's tail along its display
 * flight (stays put on the rails and once landed). Top-level class: client sound tick data.
 */
public final class LineChargeRocketSound extends AbstractTickableSoundInstance implements com.yourname.radaraddon.audio.FrameSound {
    private final LineChargeClientLine line;
    LineChargeRocketSound(LineChargeClientLine line,SoundEvent sound,Vec3 at){
        super(sound,SoundSource.BLOCKS,SoundInstance.createUnseededRandom());
        this.line=line;
        looping=false;delay=0;volume=5f;pitch=.85f;attenuation=Attenuation.LINEAR;relative=false;
        x=at.x;y=at.y;z=at.z;
    }
    @Override public void tick(){
        var level=Minecraft.getInstance().level;
        if(level==null||!LineChargeClientLines.live(line)){stop();return;}
        sampleFrame(0);
    }
    @Override public void sampleFrame(float partial){
        var level=Minecraft.getInstance().level;
        if(level==null)return;
        double now=level.getGameTime()+partial;
        if(!line.flying(now))return;
        double head=line.head(now);
        x=line.x(head);y=line.rocketY(head);z=line.z(head);
    }
}
