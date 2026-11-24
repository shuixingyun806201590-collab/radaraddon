package com.verr1.taov.foundation.client.info_display.info_getter;

import com.verr1.taov.blocks.player_helm.PlayerHelmBlockEntity;

public class HelmCooldownGetter implements NetInfoGetter<PlayerHelmBlockEntity> {
   public float get(PlayerHelmBlockEntity blockEntity) {
      return (float)blockEntity.getCommandCooldown() * 5.0F;
   }

   @Override
   public Class<PlayerHelmBlockEntity> clazz() {
      return PlayerHelmBlockEntity.class;
   }
}
