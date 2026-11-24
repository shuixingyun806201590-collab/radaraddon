package com.verr1.taov.mixin.cursed;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.taov.TaovMod;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.valkyrienskies.core.apigame.physics.PhysicsEntityServer;
import org.valkyrienskies.core.apigame.world.IPlayer;
import org.valkyrienskies.core.impl.game.ships.ShipObjectServerWorld;
import org.valkyrienskies.core.impl.shadow.zI;

@Mixin({ShipObjectServerWorld.class})
public class MixinShipObjectServerWorld {
   @WrapOperation(
      method = {"postTick"},
      at = {@At(
         value = "INVOKE",
         target = "Lorg/valkyrienskies/core/impl/shadow/zI;b(Ljava/util/Set;Ljava/util/Set;Ljava/lang/Iterable;Ljava/lang/Iterable;)V",
         remap = false
      )},
      remap = false
   )
   void avoidNPE(
      zI loadManager,
      Set<? extends IPlayer> players,
      Set<? extends IPlayer> lastTickPlayers,
      Iterable<PhysicsEntityServer> physicsEntities,
      Iterable<Long> deletedPhysicsEntities,
      Operation<Void> original
   ) {
      try {
         original.call(new Object[]{loadManager, players, lastTickPlayers, physicsEntities, deletedPhysicsEntities});
      } catch (NullPointerException var8) {
         MinecraftUtils.broadcastMessage("Taov Mixin Has Rejected A Possible NPE");
         TaovMod.LOGGER.error("Taov Mixin Has Rejected A Possible NPE: {}", var8.getMessage());
      }
   }
}
