package com.verr1.taov.util;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;

public class TaovMessageUtils {
   public static final String TITLE_PREFIX = "display.taov_core.title";

   public static void sendTitleWithSubCustom(ServerPlayer player, Component title, Component subtitle, int fadeIn, int stay, int fadeOut) {
      player.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(fadeIn, stay, fadeOut));
      if (subtitle != null) {
         player.f_8906_.m_9829_(new ClientboundSetSubtitleTextPacket(subtitle));
      }

      if (title != null) {
         player.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
      }
   }

   public static void sendTitleCustom(ServerPlayer player, Component title, int fadeIn, int stay, int fadeOut) {
      player.f_8906_.m_9829_(new ClientboundSetTitlesAnimationPacket(fadeIn, stay, fadeOut));
      if (title != null) {
         player.f_8906_.m_9829_(new ClientboundSetTitleTextPacket(title));
      }
   }

   public static void sendTitle(ServerPlayer player, Component title) {
      sendTitleCustom(player, title, 10, 30, 10);
   }
}
