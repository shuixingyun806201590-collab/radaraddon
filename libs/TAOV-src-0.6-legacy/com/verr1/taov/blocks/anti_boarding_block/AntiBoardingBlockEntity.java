package com.verr1.taov.blocks.anti_boarding_block;

import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.VariableTicker;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.primitives.AABBdc;
import org.valkyrienskies.core.api.ships.Ship;

public class AntiBoardingBlockEntity extends TaovBlockEntityBase {
   protected final VariableTicker expulsionWorker = new VariableTicker(this::scheduleExpulsion);
   private int activationGap = 50;

   public AntiBoardingBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerInt(this::activationGap, this::setActivationGap, TaovNetKeys.ACTIVATION_GAP);
   }

   public int activationGap() {
      return this.activationGap;
   }

   public void setActivationGap(int activationGap) {
      this.activationGap = activationGap;
   }

   public void tickServer() {
      super.tickServer();
      this.expulsionWorker.tick();
   }

   public void scheduleExpulsion(VariableTicker.TickCallback callback) {
      callback.setCooldownTicks(this.activationGap);
      Ship s = this.getShipOn();
      if (s != null) {
         AABBdc boxDc = s.getWorldAABB();
         AABB box = TaovMathUtils.toAABB(boxDc);

         for (ServerPlayer rp : getPlayersInBox(this.level(), box)) {
            if (rp.m_20159_()) {
               rp.m_8127_();
               rp.m_6469_(this.f_58857_.m_269111_().m_287287_(), 15.0F);
               rp.m_7292_(new MobEffectInstance(MobEffects.f_19599_, 400, 5, false, true, true));
            }
         }

         List<ServerPlayer> players = ProjectileTracker.dragBy(s.getId(), this.level());
         players.forEach(p -> {
            if (p.m_6084_() && !p.m_7500_()) {
               p.m_6469_(this.f_58857_.m_269111_().m_287287_(), 15.0F);
               p.m_7292_(new MobEffectInstance(MobEffects.f_19599_, 400, 5, false, true, true));
               p.m_5997_(Math.random() * 3.0, 3.0, Math.random() * 3.0);
            }
         });
      }
   }

   public static List<ServerPlayer> getPlayersInBox(ServerLevel level, AABB box) {
      return level.m_6443_(ServerPlayer.class, box, p -> !p.m_5833_() && !p.m_7500_() && p.m_6084_());
   }

   public void lazyTickServer() {
   }
}
