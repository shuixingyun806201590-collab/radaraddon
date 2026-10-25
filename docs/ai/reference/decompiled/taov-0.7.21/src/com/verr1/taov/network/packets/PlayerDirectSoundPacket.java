package com.verr1.taov.network.packets;

import com.verr1.taov.foundation.client.sound.PlayerDirectSoundInstance;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record PlayerDirectSoundPacket(ResourceLocation soundId, SoundSource source, float volume, float pitch) {
   public static void encode(PlayerDirectSoundPacket m, FriendlyByteBuf buf) {
      buf.m_130085_(m.soundId);
      buf.m_130068_(m.source);
      buf.writeFloat(m.volume);
      buf.writeFloat(m.pitch);
   }

   public static PlayerDirectSoundPacket decode(FriendlyByteBuf buf) {
      return new PlayerDirectSoundPacket(buf.m_130281_(), (SoundSource)buf.m_130066_(SoundSource.class), buf.readFloat(), buf.readFloat());
   }

   public static void handle(PlayerDirectSoundPacket m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> PlayerDirectSoundPacket.Client.play(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void play(PlayerDirectSoundPacket m) {
         Minecraft mc = Minecraft.m_91087_();
         SoundEvent sound = (SoundEvent)BuiltInRegistries.f_256894_.m_6612_(m.soundId).orElse(null);
         if (sound != null) {
            mc.m_91106_().m_120367_(new PlayerDirectSoundInstance(sound, m.source, m.volume, m.pitch));
         }
      }
   }
}
