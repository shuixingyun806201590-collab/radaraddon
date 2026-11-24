package com.verr1.taov.blocks.ai_naval;

import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.cannon_control.big_cannon.AITarget;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.naval.INavalTargeter;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovTargetingUtils;
import com.verr1.taov.util.VariableTicker;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public class TaovNavalTargeter implements INavalTargeter {
   private final AINavalBlockEntity delegate;
   protected final VariableTicker searchWorker = new VariableTicker(this::scheduleSearch);
   private final AITarget selected = new AITarget();

   public List<ServerPlayer> getTargetablePlayers() {
      return this.delegate.level().m_8795_(p -> {
         if (p instanceof FakePlayer) {
            return false;
         } else {
            Vec3 pos = p.m_20182_();
            Vec3 cannonPos = VectorConversionsMCKt.toMinecraft(this.delegate.readSelf().position());
            if (p.m_5833_()) {
               return false;
            } else {
               return pos.m_82554_(cannonPos) > this.delegate.shootRange() ? false : !(pos.f_82480_ < cannonPos.f_82480_ - 40.0);
            }
         }
      }).stream().toList();
   }

   public List<Ship> getTargetableShips() {
      Ship selfShip = this.delegate.getShipOn();
      return VSGameUtilsKt.getAllShips(this.delegate.level()).stream().filter(s -> {
         if (AIServer.MANAGER.isInPool(s.getId())) {
            return false;
         } else {
            Vector3dc pos = s.getTransform().getPositionInWorld();
            Vector3dc cannonPos = this.delegate.readSelf().position();
            if (pos.distance(cannonPos) > this.delegate.shootRange()) {
               return false;
            } else {
               return s == selfShip ? false : cannonPos.y() > pos.y() - 40.0;
            }
         }
      }).toList();
   }

   public void tick() {
      this.searchWorker.tick();
      TaovDebugUtils.safeRenderBox(this.selected.position(), 12.0, this.hashCode() ^ 7, Color.GRAY, 1);
   }

   public void scheduleSearch(VariableTicker.TickCallback callback) {
      callback.setCooldownTicks(600);
      List<ServerPlayer> players = new ArrayList<>(this.getTargetablePlayers());
      List<Ship> ships = new ArrayList<>(this.getTargetableShips());
      if (this.delegate.aiNetwork().isPresent()) {
         AIVehicleBlackboard data = this.delegate.aiNetwork().get().getAttachedData().get(TaovAISpawningUtils.AI_INFO);
         if (data != null) {
            if (data.hasBelonging) {
               ships.removeIf(s -> {
                  AIBlockNetwork targetNetwork = AIBlockNetwork.get((ServerShip)s);
                  if (targetNetwork == null) {
                     return false;
                  } else {
                     AIVehicleBlackboard targetData = targetNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                     return targetData == null ? false : TaovTargetingUtils.isFromSameIsland(targetData, data);
                  }
               });
            }

            switch (data.targetingType) {
               case MANUAL:
               case PATROL_POINT:
               case MOVE_TO_POINT:
               case STOP:
               case ARTILLERY_SUPPORT:
               case FOLLOW:
                  return;
               case NORMAL:
                  ships.removeIf(s -> {
                     if (AIServer.MANAGER.isAI(s.getId())) {
                        AIBlockNetwork targetNetwork = AIBlockNetwork.get((ServerShip)s);
                        if (targetNetwork != null) {
                           AIVehicleBlackboard targetBlackboard = targetNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                           if (targetBlackboard != null && targetBlackboard.hired) {
                              return true;
                           }
                        }

                        return true;
                     } else {
                        return false;
                     }
                  });
                  break;
               case HIRED:
                  ships.removeIf(s -> {
                     AIBlockNetwork targetNetwork = AIBlockNetwork.get((ServerShip)s);
                     AIVehicleBlackboard targetData = targetNetwork != null ? targetNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO) : null;
                     return TaovTargetingUtils.isAllyShip((ServerShip)s, targetData, data, this.delegate.level());
                  });
                  players.removeIf(p -> TaovTargetingUtils.isAllyPlayer(data, this.delegate.level(), p));
                  break;
               default:
                  ships.removeIf(s -> {
                     if (AIServer.MANAGER.isAI(s.getId())) {
                        AIBlockNetwork targetNetwork = AIBlockNetwork.get((ServerShip)s);
                        if (targetNetwork != null) {
                           AIVehicleBlackboard targetBlackboard = targetNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                           if (targetBlackboard != null && targetBlackboard.hired) {
                              return false;
                           }
                        }

                        return true;
                     } else {
                        return false;
                     }
                  });
            }
         }
      }

      boolean skipPlayer = Math.random() < 0.5;
      if (!players.isEmpty() && !skipPlayer) {
         ServerPlayer player = players.get((int)((double)players.size() * Math.random()));
         TaovMod.LOGGER.debug("Boat at {} acquired player target {}", this.delegate.m_58899_(), player.m_7755_().getString());
         this.selected.setAsPlayer(player);
      } else if (!ships.isEmpty()) {
         Ship ship = ships.get((int)((double)ships.size() * Math.random()));
         TaovMod.LOGGER.debug("Boat at {} acquired ship target {}", this.delegate.m_58899_(), ship.getId());
         this.selected.setAsShip(ship);
      } else {
         TaovMod.LOGGER.debug("Boat at {} found no target", this.delegate.m_58899_());
         callback.setCooldownTicks(40);
         this.selected.clear();
      }
   }

   @Override
   public void setTargetShip(ServerShip ship) {
      this.selected.setAsShip(ship);
   }

   @Override
   public void setWaypoint(Vector3dc position) {
      this.selected.setAsWaypoint(position);
   }

   public TaovNavalTargeter(AINavalBlockEntity delegate) {
      this.delegate = delegate;
   }

   @Override
   public INonNullAITarget followTarget() {
      return this.selected;
   }
}
