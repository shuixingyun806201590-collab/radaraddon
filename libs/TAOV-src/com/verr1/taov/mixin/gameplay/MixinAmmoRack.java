package com.verr1.taov.mixin.gameplay;

import com.cainiao1053.cbcmoreshells.blocks.ammo_rack.AmmoRackBlockEntity;
import com.simibubi.create.foundation.item.SmartInventory;
import com.verr1.taov.TaovServer;
import com.verr1.taov.blocks.loader.ReloadSrc;
import com.verr1.taov.events.game_events.GameEventListenerToken;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({AmmoRackBlockEntity.class})
public class MixinAmmoRack implements ReloadSrc {
   @Shadow(
      remap = false
   )
   @Final
   public SmartInventory inventory;

   @Nullable
   @Override
   public IItemHandler getReloadSourceHandler() {
      return this.inventory;
   }

   @Inject(
      method = {"tick"},
      at = {@At("HEAD")},
      remap = false
   )
   private void taov$activateReloadListener(CallbackInfo ci) {
      BlockEntity blockEntity = (BlockEntity)this;
      Level level = blockEntity.m_58904_();
      if (level != null && !level.m_5776_()) {
         GameEventListenerToken token = GameEventListenerToken.of(level, blockEntity.m_58899_());
         if (token != null) {
            TaovServer.GAME_EVENT_BUS.activateListener(token, this);
         }
      }
   }
}
