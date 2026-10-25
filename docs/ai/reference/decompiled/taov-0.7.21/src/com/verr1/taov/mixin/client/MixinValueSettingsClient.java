package com.verr1.taov.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.AllKeys;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsClient;
import com.verr1.taov.blocks.gun.machine.MachineGunOffsetScrollValueBehaviour;
import com.verr1.taov.foundation.client.MachineGunValueSettingsScreen;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.MachineGunValueSettingsPacket;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.simple.SimpleChannel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({ValueSettingsClient.class})
public abstract class MixinValueSettingsClient {
   @Shadow(
      remap = false
   )
   public BlockPos interactHeldPos;
   @Shadow(
      remap = false
   )
   public InteractionHand interactHeldHand;
   @Shadow(
      remap = false
   )
   public Direction interactHeldFace;

   @WrapOperation(
      method = {"tick"},
      at = {@At(
         value = "INVOKE",
         target = "Lnet/minecraftforge/network/simple/SimpleChannel;sendToServer(Ljava/lang/Object;)V"
      )},
      remap = false
   )
   private void taov$sendMachineGunPacket(SimpleChannel instance, Object message, Operation<Void> original, @Local ValueSettingsBehaviour valueSettingBehaviour) {
      if (valueSettingBehaviour instanceof MachineGunOffsetScrollValueBehaviour machineGunBehaviour) {
         TaovNetworks.CHANNEL
            .sendToServer(
               new MachineGunValueSettingsPacket(
                  this.interactHeldPos, 0, 0, this.interactHeldHand, this.interactHeldFace, AllKeys.ctrlDown(), machineGunBehaviour.isHorizontal()
               )
            );
      } else {
         original.call(new Object[]{instance, message});
      }
   }

   @WrapOperation(
      method = {"tick"},
      at = {@At(
         value = "INVOKE",
         target = "Lcom/simibubi/create/foundation/gui/ScreenOpener;open(Lnet/minecraft/client/gui/screens/Screen;)V"
      )},
      remap = false
   )
   private void taov$openMachineGunValueScreen(
      Screen screen, Operation<Void> original, @Local ValueSettingsBehaviour valueSettingBehaviour, @Local Player player, @Local BlockHitResult blockHitResult
   ) {
      if (valueSettingBehaviour instanceof MachineGunOffsetScrollValueBehaviour machineGunBehaviour) {
         original.call(
            new Object[]{
               new MachineGunValueSettingsScreen(
                  this.interactHeldPos,
                  valueSettingBehaviour.createBoard(player, blockHitResult),
                  valueSettingBehaviour.getValueSettings(),
                  valueSettingBehaviour::newSettingHovered,
                  machineGunBehaviour.isHorizontal()
               )
            }
         );
      } else {
         original.call(new Object[]{screen});
      }
   }
}
