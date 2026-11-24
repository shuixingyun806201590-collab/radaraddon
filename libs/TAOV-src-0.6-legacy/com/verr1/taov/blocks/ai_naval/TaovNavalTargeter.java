package com.verr1.taov.blocks.ai_naval;

import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.cannon_control.big_cannon.AIBigCannonControllerBlockEntity;
import com.verr1.taov.blocks.cannon_control.big_cannon.AITarget;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.naval.INavalTargeter;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.VariableTicker;
import java.awt.Color;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import org.joml.Vector3dc;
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
         if (AIServer.MANAGER.isAI(s.getId())) {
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
      List<ServerPlayer> players = this.getTargetablePlayers();
      List<Ship> ships = this.getTargetableShips();
      boolean skipPlayer = false;
      if (!players.isEmpty() && !skipPlayer) {
         ServerPlayer player = players.get((int)((double)players.size() * Math.random()));
         TaovMod.LOGGER.debug("Boat at {} acquired player target {}", this.delegate.m_58899_(), player.m_7755_().getString());
         this.selected.setAsPlayer(player);
         this.delegate.aiNetwork().ifPresent(n -> n.forEachObject(AIBigCannonControllerBlockEntity.class, cannon -> cannon.getAITarget().setAsPlayer(player)));
      } else if (!ships.isEmpty()) {
         Ship ship = ships.get((int)((double)ships.size() * Math.random()));
         TaovMod.LOGGER.debug("Boat at {} acquired ship target {}", this.delegate.m_58899_(), ship.getId());
         this.selected.setAsShip(ship);
         this.delegate.aiNetwork().ifPresent(n -> n.forEachObject(AIBigCannonControllerBlockEntity.class, cannon -> cannon.getAITarget().setAsShip(ship)));
      } else {
         TaovMod.LOGGER.debug("Boat at {} found no target", this.delegate.m_58899_());
         callback.setCooldownTicks(10);
         this.selected.clear();
      }
   }

   public TaovNavalTargeter(AINavalBlockEntity delegate) {
      this.delegate = delegate;
   }

   @Override
   public INonNullAITarget followTarget() {
      return this.selected;
   }
}
