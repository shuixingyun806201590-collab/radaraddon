package com.verr1.taov.blocks.anti_boarding_block;

import com.cainiao1053.cbcmoreshells.CBCMSEntityTypes;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.depth_charge.DepthChargeProjectile;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.VariableTicker;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.primitives.AABBdc;
import org.valkyrienskies.core.api.ships.Ship;
import rbasamoyai.createbigcannons.index.CBCItems;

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
         double bottomY = box.f_82289_ - 2.0;
         AABB bottomBox = new AABB(box.f_82288_ - 50.0, box.f_82289_ - 200.0, box.f_82290_ - 50.0, box.f_82291_ + 50.0, bottomY, box.f_82293_ + 50.0);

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
         if (Math.random() < 0.15 && hasPlayersUnderneath(this.level(), bottomBox)) {
            this.spawnDepthCharge(this.level(), bottomBox.m_82399_(), bottomY);
         }
      }
   }

   public void spawnDepthCharge(ServerLevel level, Vec3 boxCenter, double bottomY) {
      DepthChargeProjectile depthChargeProjectile = new DepthChargeProjectile((EntityType)CBCMSEntityTypes.DEPTH_CHARGE.get(), level);
      depthChargeProjectile.setChargePower(1.0F);
      ItemStack delayFuze = new ItemStack(CBCItems.TIMED_FUZE);
      CompoundTag tag = delayFuze.m_41784_();
      tag.m_128405_("FuzeTimer", 100 + (int)(220.0 * Math.random()));
      depthChargeProjectile.setFuze(delayFuze);
      depthChargeProjectile.m_6034_(boxCenter.f_82479_, bottomY, boxCenter.f_82481_);
      double angle = Math.random() * Math.PI * 2.0;
      depthChargeProjectile.m_6686_(Math.cos(angle), 0.0, Math.sin(angle) - 0.5, (float)(Math.random() * 3.0), 0.0F);
      level.m_7967_(depthChargeProjectile);
   }

   public static List<ServerPlayer> getPlayersInBox(ServerLevel level, AABB box) {
      return level.m_6443_(ServerPlayer.class, box, p -> !p.m_5833_() && !p.m_7500_() && p.m_6084_());
   }

   public static boolean hasPlayersUnderneath(ServerLevel level, AABB box) {
      for (ServerPlayer sp : getPlayersInBox(level, box)) {
         if (sp.m_20069_()) {
            return true;
         }
      }

      return false;
   }

   @Override
   public void lazyTickServer() {
   }
}
