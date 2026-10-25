package com.verr1.taov.foundation.client.sound;

import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance.Attenuation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class PlayerDirectSoundInstance extends AbstractSoundInstance {
   public PlayerDirectSoundInstance(SoundEvent sound, SoundSource source, float volume, float pitch) {
      super(sound, source, RandomSource.m_216327_());
      this.f_119573_ = volume;
      this.f_119574_ = pitch;
      this.f_119578_ = false;
      this.f_119579_ = 0;
      this.f_119580_ = Attenuation.NONE;
      this.f_119582_ = true;
      this.f_119575_ = 0.0;
      this.f_119576_ = 0.0;
      this.f_119577_ = 0.0;
   }
}
