package com.verr1.controlcraft.content.blocks.jet;

import com.simibubi.create.foundation.utility.Couple;
import com.simibubi.create.foundation.utility.animation.LerpedFloat;
import com.simibubi.create.foundation.utility.animation.LerpedFloat.Chaser;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.NetworkEvent.Context;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class JetRudderBlockEntity extends OnShipBlockEntity implements IPacketHandler {
   public static NetworkKey THRUST = NetworkKey.create("thrust");
   public static NetworkKey HORIZONTAL = NetworkKey.create("horizontal");
   public static NetworkKey VERTICAL = NetworkKey.create("vertical");
   public LerpedFloat animatedHorizontalAngle = LerpedFloat.angular();
   private Vector3dc lastTickDirection = new Vector3d();
   private Vector3dc thisTickDirection = new Vector3d();
   public float targetHorizontalAngle = 0.0F;
   public LerpedFloat animatedVerticalAngle = LerpedFloat.angular();
   public float targetVerticalAngle = 0.0F;
   public LerpedFloat animatedThrust = LerpedFloat.linear();
   public float targetThrust = 0.0F;
   private Direction vertical = Direction.UP;
   private Direction horizontal = Direction.NORTH;

   public float getTargetThrust() {
      return this.targetThrust;
   }

   @OnlyIn(Dist.CLIENT)
   public float getAnimatedThrust(float partialTick) {
      return this.animatedThrust.getValue(partialTick);
   }

   public float getTargetVerticalAngle() {
      return this.targetVerticalAngle;
   }

   public float getTargetHorizontalAngle() {
      return this.targetHorizontalAngle;
   }

   public void setTargetHorizontalAngle(float targetHorizontalAngle) {
      this.targetHorizontalAngle = (float)VSMathUtils.clamp((double)targetHorizontalAngle, Math.toRadians(90.0));
      this.queueUpdate(new NetworkKey[]{HORIZONTAL});
   }

   public void setTargetVerticalAngle(float targetVerticalAngle) {
      this.targetVerticalAngle = (float)VSMathUtils.clamp((double)targetVerticalAngle, Math.toRadians(90.0));
      this.queueUpdate(new NetworkKey[]{VERTICAL});
   }

   public void setTargetThrust(float targetThrust) {
      this.targetThrust = targetThrust;
      this.queueUpdate(new NetworkKey[]{THRUST});
   }

   public Direction getFiexdDirection() {
      return this.getDirection().m_122424_();
   }

   public void updateVertical() {
      this.vertical = BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, this.m_58899_().m_121945_(this.getDirection().m_122424_()), JetBlockEntity.class)
         .map(JetBlockEntity::getVertical)
         .orElse(Direction.UP);
   }

   public void updateHorizontal() {
      this.horizontal = BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, this.m_58899_().m_121945_(this.getDirection().m_122424_()), JetBlockEntity.class)
         .map(JetBlockEntity::getHorizontal)
         .orElse(Direction.NORTH);
   }

   public Direction getVertical() {
      return this.vertical;
   }

   public Direction getHorizontal() {
      return this.horizontal;
   }

   public Vector3d getVerticalJOML() {
      return ValkyrienSkies.set(new Vector3d(), this.getVertical().m_122436_());
   }

   public Vector3d getHorizontalJOML() {
      return ValkyrienSkies.set(new Vector3d(), this.getHorizontal().m_122436_());
   }

   public JetRudderBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.buildRegistry(THRUST)
         .withBasic(SerializePort.of(this::getTargetThrust, this::setTargetThrust, SerializeUtils.FLOAT))
         .dispatchToSync()
         .runtimeOnly()
         .register();
      this.buildRegistry(HORIZONTAL)
         .withBasic(SerializePort.of(this::getTargetHorizontalAngle, this::setTargetHorizontalAngle, SerializeUtils.FLOAT))
         .dispatchToSync()
         .runtimeOnly()
         .register();
      this.buildRegistry(VERTICAL)
         .withBasic(SerializePort.of(this::getTargetVerticalAngle, this::setTargetVerticalAngle, SerializeUtils.FLOAT))
         .dispatchToSync()
         .runtimeOnly()
         .register();
   }

   public void setAnimatedAngles(double horizontal, double vertical, double thrust) {
      this.targetHorizontalAngle = (float)VSMathUtils.clamp(horizontal, Math.toRadians(90.0));
      this.targetVerticalAngle = (float)VSMathUtils.clamp(vertical, Math.toRadians(90.0));
      this.targetThrust = (float)thrust;
      this.queueUpdate(new NetworkKey[]{THRUST, VERTICAL, HORIZONTAL});
   }

   public Couple<Double> getRenderAngles() {
      int sign_fix = this.getDirection() != Direction.SOUTH && this.getDirection() != Direction.EAST && this.getDirection() != Direction.UP ? 1 : -1;
      float h = this.animatedHorizontalAngle.getValue(1.0F) * (float)sign_fix;
      float v = this.animatedVerticalAngle.getValue(1.0F);
      double sh = Math.sin((double)h) / Math.sqrt(2.0);
      double sv = Math.sin((double)v) / Math.sqrt(2.0);
      double st = Math.sqrt(Math.abs(1.0 - (sh * sh + sv * sv)));
      double rh = Math.atan2(sh, st);
      double rv = Math.atan2(sv, st);
      return Couple.create(rh, rv);
   }

   private void tickDirections() {
      this.lastTickDirection = this.thisTickDirection;
      this.thisTickDirection = this.getRenderThrustDir();
   }

   public Vector3dc getRenderDirection(float partialTick) {
      return this.lastTickDirection.lerp(this.thisTickDirection, (double)partialTick, new Vector3d()).normalize();
   }

   @Override
   public void tickClient() {
      super.tickClient();
      this.tickAnimation();
      this.tickDirections();
   }

   @Override
   public void lazyTickClient() {
      super.lazyTickClient();
      this.updateHorizontal();
      this.updateVertical();
   }

   @Override
   public void tickServer() {
      super.tickServer();
   }

   @Override
   public void lazyTick() {
      super.lazyTick();
      this.checkDrivenJet();
   }

   public void checkDrivenJet() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         BlockPos jetPos = this.m_58899_().m_121945_(this.getDirection().m_122424_());
         if (!(this.f_58857_.getExistingBlockEntity(jetPos) instanceof JetBlockEntity jet)) {
            this.setAnimatedAngles(0.0, 0.0, 0.0);
         }
      }
   }

   public void tickParticles() {
      if (this.f_58857_ != null && this.f_58857_.f_46443_) {
         Ship ship = VSGameUtilsKt.getShipObjectManagingPos(this.f_58857_, this.m_58899_());
         Vector3d dir = this.getRenderThrustDir().mul(-1.0);
         Vector3d p_wc = ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_252807_()).fma(0.2, this.frontLocal());
         Vector3d v_wc = dir.mul(MathUtils.clamp1((double)this.targetThrust * 0.001) * 3.0, new Vector3d());
         if (!(v_wc.lengthSquared() < 0.01)) {
            Vector3d extraVelocity = new Vector3d();
            if (ship != null) {
               ship.getTransform().getShipToWorld().transformPosition(p_wc);
               ship.getTransform().getShipToWorld().transformDirection(v_wc);
               Vector3d r_sc = ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_121945_(this.getDirection())).sub(ship.getTransform().getPositionInShip());
               Vector3d r_wc = ship.getTransform().getShipToWorld().transformDirection(r_sc);
               extraVelocity = ship.getOmega().cross(r_wc, new Vector3d()).add(ship.getVelocity());
            }

            v_wc.add(extraVelocity.mul(0.05));
            this.addParticles(p_wc, v_wc);
         }
      }
   }

   private void addParticles(Vector3dc p_wc, Vector3dc v_wc) {
      if (this.f_58857_ != null) {
         double scale = v_wc.length();
         Vector3d dir = v_wc.normalize(new Vector3d()).mul(scale);
         double spread = 0.1;
         this.f_58857_
            .m_7106_(
               ParticleTypes.f_123796_,
               p_wc.x() + (2.0 * this.f_58857_.f_46441_.m_188500_() - 1.0) * spread,
               p_wc.y() + (2.0 * this.f_58857_.f_46441_.m_188500_() - 1.0) * spread,
               p_wc.z() + (2.0 * this.f_58857_.f_46441_.m_188500_() - 1.0) * spread,
               dir.x(),
               dir.y(),
               dir.z()
            );
      }
   }

   private Vector3d getRenderThrustDir() {
      Vector3dc basis_h = this.getHorizontalJOML();
      Vector3dc basis_v = this.getVerticalJOML();
      Vector3dc basis_t = this.frontLocal().mul(-1.0);
      float h = this.targetHorizontalAngle;
      float v = this.targetVerticalAngle;
      return JetBlockEntity.getThrustDir((double)h, (double)v, basis_h, basis_v, basis_t);
   }

   public void syncClient() {
      if (!this.f_58857_.f_46443_) {
         BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.SYNC_0)
            .withDouble((double)this.targetHorizontalAngle)
            .withDouble((double)this.targetVerticalAngle)
            .withDouble((double)this.targetThrust)
            .build();
         ControlCraftPackets.getChannel().send(PacketDistributor.ALL.noArg(), p);
      }
   }

   @OnlyIn(Dist.CLIENT)
   private void tickAnimation() {
      this.animatedHorizontalAngle.chase((double)this.targetHorizontalAngle, 0.05, Chaser.EXP);
      this.animatedVerticalAngle.chase((double)this.targetVerticalAngle, 0.05, Chaser.EXP);
      this.animatedThrust.chase((double)this.targetThrust, 0.05, Chaser.EXP);
      this.animatedHorizontalAngle.tickChaser();
      this.animatedVerticalAngle.tickChaser();
      this.animatedThrust.tickChaser();
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void handleClient(Context context, BlockBoundClientPacket packet) {
   }
}
