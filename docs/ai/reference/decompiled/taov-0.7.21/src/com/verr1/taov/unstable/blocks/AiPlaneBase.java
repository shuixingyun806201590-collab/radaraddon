package com.verr1.taov.unstable.blocks;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.receiver.PeripheralInterfaceBlockEntity;
import com.verr1.controlcraft.content.blocks.spinalyzer.SpinalyzerBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import com.verr1.controlcraft.content.cctweaked.peripheral.SpinalyzerPeripheral;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.managers.PeripheralNetwork.PeripheralKey;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.TaovAIBase;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.ai.api.IAirContext;
import com.verr1.taov.unstable.ai.core.BehaviorTree;
import com.verr1.taov.unstable.ai.game.SharedAIKeys;
import com.verr1.taov.unstable.ai.game.cruiser.AirBaseAwareness;
import com.verr1.taov.unstable.valkyrienskies.attachments.ConstantCruiseNavigator;
import com.verr1.taov.unstable.valkyrienskies.context.CruiseController;
import com.verr1.taov.unstable.valkyrienskies.context.LogicalDirectionTarget;
import com.verr1.taov.unstable.valkyrienskies.context.PoseController;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.Level.ExplosionInteraction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.munitions.ShellExplosion;

public abstract class AiPlaneBase extends TaovAIBase implements IAirContext {
   protected final CruiseController cruiseController = new CruiseController();
   protected final PoseController poseController = new PoseController();
   protected final AirBaseAwareness awareness = new AirBaseAwareness(this);
   protected String debugTargetName = "";
   protected double cruiseVelocity = 50.0;
   private boolean isDead = false;

   public AiPlaneBase(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.registerDouble(this::cruiseVelocity, this::setCruiseVelocity, SharedAIKeys.VEL);
      this.registerDouble(this::extremeRadius, this::setExtremeRadius, SharedAIKeys.E_RAD);
      this.registerDouble(this::twistOmega, this::setTwistOmega, SharedAIKeys.TWI);
      this.registerDouble(this::yawOmega, this::setYawOmega, SharedAIKeys.YAW);
      this.registerDouble(this::pDrive, this::setPDrive, SharedAIKeys.P_DRIVE);
      this.registerDouble(this::iDrive, this::setIDrive, SharedAIKeys.I_DRIVE);
      this.registerDouble(this::turnResistance, this::setTurnResistance, SharedAIKeys.TURN_RESIST);
      this.registerDouble(() -> this.controller().pCom(), p -> this.controller().setPCom(p), SharedAIKeys.P_COMMON);
      this.registerDouble(() -> this.controller().pPitch(), p -> this.controller().setPPitch(p), SharedAIKeys.P_PITCH);
      this.registerDouble(() -> this.controller().pYaw(), p -> this.controller().setPYaw(p), SharedAIKeys.P_YAW);
      this.registerDouble(() -> this.controller().pAgRoll(), p -> this.controller().setPAgRoll(p), SharedAIKeys.P_AG_ROLL);
      this.registerDouble(() -> this.controller().pLvRoll(), p -> this.controller().setPLvRoll(p), SharedAIKeys.P_LV_ROLL);
      this.buildRegistry(SharedAIKeys.TAR)
         .withBasic(SerializePort.of(this::debugTargetName, this::setDebugTargetName, SerializeUtils.STRING))
         .withClient((ClientBuffer)ClientBuffer.STRING.get())
         .register();
   }

   @Override
   protected abstract BehaviorTree constructAI();

   public AirBaseAwareness awareness() {
      return this.awareness;
   }

   public double pDrive() {
      return this.controller().pDrive();
   }

   public double iDrive() {
      return this.controller().iDrive();
   }

   public void setPDrive(double p_drive) {
      this.controller().setPDrive(p_drive);
   }

   public void setIDrive(double i_drive) {
      this.controller().setIDrive(i_drive);
   }

   public double turnResistance() {
      return this.controller().turnResistance();
   }

   public void setTurnResistance(double turnResistance) {
      this.controller().setTurnResistance(turnResistance);
   }

   public double yawOmega() {
      return this.controller().yawOmega();
   }

   public void setYawOmega(double yawOmega) {
      this.controller().setYawOmega(yawOmega);
   }

   public double twistOmega() {
      return this.controller().twistOmega();
   }

   public void setTwistOmega(double twistOmega) {
      this.controller().setTwistOmega(twistOmega);
   }

   public String debugTargetName() {
      return this.debugTargetName;
   }

   public void setDebugTargetName(String debugTargetName) {
      this.debugTargetName = debugTargetName;
   }

   @Override
   public double cruiseVelocity() {
      return this.controller().velocity();
   }

   public void setCruiseVelocity(double cruiseVelocity) {
      this.controller().setVelocity(cruiseVelocity);
   }

   public CruiseController controller() {
      return this.cruiseController;
   }

   @Override
   public Level world() {
      return this.m_58904_();
   }

   @Override
   public Long shipId() {
      return this.getShipOrGroundID();
   }

   @Override
   public double extremeRadius() {
      return this.controller().radius();
   }

   public void setExtremeRadius(double radius) {
      this.controller().setRadius(radius);
   }

   public boolean isDead() {
      return this.isDead;
   }

   public void tickHealth() {
      long id = this.getShipOrGroundID();
      ServerShip ship = this.getLoadedServerShip();
      if (ship != null) {
         if (AIServer.MANAGER.isAI(id)) {
            double mass = this.originalMass();
            if (!(mass < 0.0)) {
               double currentMass = this.mass();
               if (!(currentMass / mass > 0.9)) {
                  this.scheduleDeath();
               }
            }
         }
      }
   }

   public void scheduleDeath() {
      if (this.isAI() && !this.isDead) {
         this.isDead = true;
         ControlCraftServer.SERVER_EXECUTOR.executeOnSchedule(this.m_58899_().m_123344_() + " + explode", this::explode, 10, 3);
         ControlCraftServer.SERVER_EXECUTOR.executeLater(this.m_58899_().m_123344_() + " + discard", this::discard, 50);
      }
   }

   @Override
   public void onSpawnInternal() {
      this.isDead = false;
      this.awareness.resetStuckScore();
      this.cruiseController.overrideNext(this.getRotation());
      this.poseController.overrideTarget(this.getRotation());
   }

   public void explode() {
      if (this.f_58857_ != null) {
         Vector3dc p = this.getPosition();
         ShellExplosion impact2 = new ShellExplosion(this.f_58857_, null, null, p.x(), p.y(), p.z(), 3.0F, false, ExplosionInteraction.NONE);
         CreateBigCannons.handleCustomExplosion(this.f_58857_, impact2);
      }
   }

   public LogicalDirectionTarget getLogical() {
      return new LogicalDirectionTarget(this.controller(), this.poseController(), this.pDrive());
   }

   public PoseController poseController() {
      return this.poseController;
   }

   @Override
   public void tickServer() {
      super.tickServer();
   }

   @Override
   public void kill() {
      if (this.isAI()) {
         this.scheduleDeath();
      }
   }

   public void syncCruiseTarget() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         Optional.ofNullable(this.getLoadedServerShip())
            .map(ConstantCruiseNavigator::getOrCreate)
            .ifPresent(navi -> navi.replace(WorldBlockPos.of(this.f_58857_, this.m_58899_()), this::getLogical));
      }
   }

   @NotNull
   @Override
   public Vector3dc getPosition() {
      return this.readSelf().position();
   }

   @NotNull
   @Override
   public Vector3dc getVelocity() {
      return this.readSelf().velocity();
   }

   @Override
   public Quaterniondc getRotation() {
      return this.readSelf().quaternion();
   }

   @Override
   public Vector3dc getHeading() {
      return this.readSelf().s2wTransform().transformDirection(new Vector3d(0.0, 0.0, 1.0));
   }

   @Override
   protected void tickAI() {
      ServerShip ship = this.getLoadedServerShip();
      if (ship != null && !ship.isStatic() && !this.isDead()) {
         this.ai.update(this.storage);
      }
   }

   @Nullable
   public Vector3dc debug_getTarget() {
      WorldBlockPos wpb = ControlCraftServer.CC_NETWORK.valid(new PeripheralKey(0L, this.debugTargetName));
      return wpb == null
         ? null
         : BlockEntityGetter.INSTANCE
            .getBlockEntityAt(wpb, PeripheralInterfaceBlockEntity.class)
            .<IPeripheral>map(PeripheralInterfaceBlockEntity::attachedPeripheral)
            .filter(SpinalyzerPeripheral.class::isInstance)
            .map(SpinalyzerPeripheral.class::cast)
            .map(AbstractAttachedPeripheral::getTarget)
            .<Vector3dc>map(SpinalyzerBlockEntity::getPosition)
            .orElse(null);
   }

   @Nullable
   public Vector3dc debug_getTargetVelocity() {
      WorldBlockPos wpb = ControlCraftServer.CC_NETWORK.valid(new PeripheralKey(0L, this.debugTargetName));
      return wpb == null
         ? null
         : BlockEntityGetter.INSTANCE
            .getBlockEntityAt(wpb, PeripheralInterfaceBlockEntity.class)
            .<IPeripheral>map(PeripheralInterfaceBlockEntity::attachedPeripheral)
            .filter(SpinalyzerPeripheral.class::isInstance)
            .map(SpinalyzerPeripheral.class::cast)
            .map(AbstractAttachedPeripheral::getTarget)
            .<Vector3dc>map(SpinalyzerBlockEntity::getVelocity)
            .orElse(null);
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.tickHealth();
   }
}
