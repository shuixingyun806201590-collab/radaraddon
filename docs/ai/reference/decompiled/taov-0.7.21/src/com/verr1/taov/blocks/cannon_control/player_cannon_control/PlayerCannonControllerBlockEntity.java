package com.verr1.taov.blocks.cannon_control.player_cannon_control;

import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.mixinducks.IEntityDuck;
import com.verr1.taov.blocks.cannon_control.CannonControllerBlockEntity;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.index.TaovEffects;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.VariableTicker;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class PlayerCannonControllerBlockEntity extends CannonControllerBlockEntity {
   protected final VariableTicker aimWorker = new VariableTicker(this::scheduleAim);
   protected final VariableTicker checkPlayerWorker = new VariableTicker(this::checkPlayerWithGreeting);
   protected final VariableTicker stressWorker = new VariableTicker(this::updateStressValue);
   @Nullable
   protected ServerPlayer cachedPlayerHost = null;
   @Nullable
   protected UUID playerHostUUID;
   protected List<UUID> playersAround = new ArrayList<>();
   private int playerIdSelectIndex = 0;
   public static final Consumer<String> EMPTY = s -> {
   };
   protected double rangeLeft = 90.0;
   protected double rangeRight = 90.0;
   protected double rangeLockLeft = 0.0;
   protected double rangeLockRight = 0.0;
   protected double rangeUp = 60.0;
   protected double rangeDown = -7.0;
   protected double pitchOffset = 0.0;
   protected int connections = 0;
   protected BlockPos cachedRelatedPlayerPos = BlockPos.f_121853_;
   protected double currentAimYaw = 0.0;
   protected double currentAimPitch = 0.0;
   protected boolean horizontalMode = false;

   public PlayerCannonControllerBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerDouble(this::rangeLeft, this::setRangeLeft, TaovNetKeys.RANGE_LEFT);
      this.registerDouble(this::rangeRight, this::setRangeRight, TaovNetKeys.RANGE_RIGHT);
      this.registerDouble(this::rangeLockLeft, this::setRangeLockLeft, TaovNetKeys.RANGE_LOCK_LEFT);
      this.registerDouble(this::rangeLockRight, this::setRangeLockRight, TaovNetKeys.RANGE_LOCK_RIGHT);
      this.registerDouble(this::pitchOffset, this::setPitchOffset, TaovNetKeys.PITCH_OFFSET);
      this.panel().registerUnit(TaovNetKeys.SCAN_PLAYERS_AROUND, this::scanPlayersAround);
      this.panel().registerUnit(TaovNetKeys.SWITCH_PLAYER_IN_CONTROL, this::switchPlayerInControl);
      this.panel().registerUnitWithSender(TaovNetKeys.SET_SELF_IN_CONTROL, this::setSelfInControl);
      this.registerString(this::selectedPlayerName, EMPTY, TaovNetKeys.PLAYER_NAME);
      this.registerInt(this::connections, this::setConnections, TaovNetKeys.CONNECTIONS);
      this.registerBoolean(this::horizontalMode, this::setHorizontalMode, TaovNetKeys.HORIZONTAL_MODE);
   }

   private double[] pushArray(double[] array, double first, int size) {
      for (int i = size - 1; i > 0; i--) {
         array[i] = array[i - 1];
      }

      array[0] = first;
      return array;
   }

   private double arrayDot(double[] array, double[] filter, int size) {
      double out = 0.0;

      for (int i = 0; i < size; i++) {
         out += array[i] * filter[i];
      }

      return out;
   }

   public void removeServer() {
      this.tryDisassembleAll();
   }

   public Vector3d getSelfVelocityShip() {
      return ValkyrienSkies.toJOML(this.m_58899_().m_252807_());
   }

   private static double clampYaw(double y) {
      return y < 0.0 ? y + 360.0 : (y > 360.0 ? y - 360.0 : y);
   }

   public void scheduleAim(VariableTicker.TickCallback callback) {
      ServerPlayer playerHost = this.playerHost();
      if (playerHost == null) {
         callback.setCooldownTicks(20);
      } else {
         Vec3 playerVec = playerHost.m_20154_();
         this.currentAimYaw = clampYaw(playerVec.f_82480_);
         if (this.isOnShip()) {
            AABB selfBox = toAABB(this.getShipOn().getWorldAABB());
            AABB playerBox = playerHost.m_20191_();
            if (!selfBox.m_82381_(playerBox)) {
               callback.setCooldownTicks(40);
               return;
            }

            ShipPhysics shipPhys = this.readSelf();
            Vector3dc playerVecShip = shipPhys.w2sTransform().transformDirection(new Vector3d(playerVec.m_7096_(), playerVec.m_7098_(), playerVec.m_7094_()));
            this.currentAimYaw = clampYaw((double)yawDeg(playerVecShip));
            this.currentAimPitch = clampYaw((double)pitchDeg(playerVecShip) + this.pitchOffset);
         } else {
            this.currentAimYaw = clampYaw((double)yawDeg(playerVec));
            this.currentAimPitch = clampYaw((double)pitchDeg(playerVec) + this.pitchOffset);
         }

         this.currentAimYaw = this.keepYawInRange(this.currentAimYaw);
         this.setTargetYaw(TaovMathUtils.nonNan(this.currentAimYaw));
         if (!this.horizontalMode) {
            this.setTargetPitch(TaovMathUtils.nonNan(this.currentAimPitch));
         } else {
            this.setTargetPitch(0.0);
         }

         callback.setCooldownTicks(2);
      }
   }

   public void fireAll() {
      if (this.safeYaw(this.currentAimYaw)) {
         this.triggerFire();
         this.scanAndUpdateDistance();
      }
   }

   public void scanAndUpdateDistance() {
      ServerPlayer playerHost = this.playerHost();
      if (playerHost != null) {
         double range = this.getAutoFiringShootRange();
         Vec3 start = playerHost.m_146892_();
         Vec3 end = start.m_82549_(playerHost.m_20154_().m_82490_(range));
         this.updateRelatedPlayerPos(start);
         long selfId = this.getShipOrGroundID();
         double nearest = -1.0;

         for (Ship ship : VSGameUtilsKt.getAllShips(this.level())) {
            if (ship.getId() != selfId) {
               AABB box = TaovMathUtils.toAABB(ship.getWorldAABB()).m_82377_(20.0, 200.0, 20.0);
               if (TaovMathUtils.segmentIntersectsAABB(box, start, end)) {
                  double distance = TaovMathUtils.distanceToAABB(box, start);
                  if (nearest < 0.0 || distance < nearest) {
                     nearest = distance;
                  }
               }
            }
         }

         if (!(nearest < 0.0)) {
            this.setTargetDistance(Math.max(nearest, 150.0));
         }
      }
   }

   protected void updateRelatedPlayerPos(Vec3 playerEyeWorld) {
      Vector3dc eyeModel = this.readSelf().w2sTransform().transformPosition(ValkyrienSkies.toJOML(playerEyeWorld), new Vector3d());
      Vector3d offset = new Vector3d(eyeModel).sub(this.positionModel());
      this.cachedRelatedPlayerPos = BlockPos.m_274561_(offset.x(), offset.y(), offset.z());
   }

   @Override
   protected double crossAimingYaw(ICannonAccess ic, Vector3d targetModel) {
      Vector3d toTarget = new Vector3d(targetModel)
         .add((double)this.cachedRelatedPlayerPos.m_123341_(), (double)this.cachedRelatedPlayerPos.m_123342_(), (double)this.cachedRelatedPlayerPos.m_123343_())
         .sub(ValkyrienSkies.toJOML(ic.taov$getBlockPos().m_252807_()));
      return TaovMathUtils.nonNan(Math.toDegrees(Math.atan2(-toTarget.x(), toTarget.z())));
   }

   public boolean safeYaw(double yaw) {
      double phi = this.degreeOffset();
      double arg1 = Math.toRadians(yaw - (phi - this.rangeLeft));
      double arg2 = Math.toRadians(yaw - (phi + this.rangeRight));
      double arg3 = Math.toRadians(yaw - phi);
      double arg4 = Math.toRadians(yaw - (phi - this.rangeLockLeft));
      double arg5 = Math.toRadians(yaw - (phi + this.rangeLockRight));
      double sinAxis = Math.sin(arg3);
      return sinAxis < 0.0 && Math.sin(arg1) > 0.0 && Math.sin(arg4) < 0.0 || sinAxis > 0.0 && Math.sin(arg2) < 0.0 && Math.sin(arg5) > 0.0;
   }

   public static float yawDeg(Vector3dc d) {
      return (float)Math.toDegrees(Math.atan2(-d.x(), d.z()));
   }

   public static float pitchDeg(Vector3dc d) {
      return (float)Math.toDegrees(Math.asin(d.y()));
   }

   public static float yawDeg(Vec3 d) {
      return (float)Math.toDegrees(Math.atan2(-d.m_7096_(), d.m_7094_()));
   }

   public static float pitchDeg(Vec3 d) {
      return (float)Math.toDegrees(Math.asin(d.m_7098_()));
   }

   protected double degreeOffset() {
      return switch (this.getDirection()) {
         case NORTH -> 180.0;
         case SOUTH -> 0.0;
         case WEST -> 90.0;
         case EAST -> 270.0;
         default -> throw new IllegalArgumentException("How can a direction has state non-horizontal state?");
      };
   }

   public void scanPlayersAround() {
      Vector3dc pos = this.position();
      Vec3 posV3 = new Vec3(pos.x(), pos.y(), pos.z());
      AABB selfBox = AABB.m_165882_(posV3, 20.0, 20.0, 20.0);
      this.playersAround.clear();
      this.level().m_6443_(ServerPlayer.class, selfBox, p -> this.playersAround.add(p.m_20148_()));
      this.switchPlayerInControl();
   }

   @Nullable
   public ServerPlayer playerHost() {
      return this.cachedPlayerHost;
   }

   public void cacheHost() {
      if (this.playerHostUUID == null) {
         this.cachedPlayerHost = null;
      }

      this.cachedPlayerHost = this.level().m_7654_().m_6846_().m_11259_(this.playerHostUUID);
   }

   public void switchPlayerInControl() {
      int size = this.playersAround.size();
      if (size != 0) {
         if (this.playerIdSelectIndex >= size) {
            this.playerIdSelectIndex = 0;
         }

         this.playerHostUUID = this.playersAround.get(this.playerIdSelectIndex);
         this.playerIdSelectIndex++;
      }
   }

   public void setSelfInControl(ServerPlayer sender) {
      this.playerHostUUID = sender.m_20148_();
   }

   public String selectedPlayerName() {
      this.cacheHost();
      ServerPlayer playerHost = this.playerHost();
      return playerHost == null ? "No player" : playerHost.m_7755_().getString();
   }

   public void checkPlayerWithGreeting(VariableTicker.TickCallback callback) {
      ServerPlayer playerHost = this.playerHost();
      if (this.running) {
         callback.setCooldownTicks(600);
         this.targetDistance = Math.min(1000.0, this.targetDistance + 100.0);
         if (playerHost != null) {
            this.setCrossAiming(!this.horizontalMode);
            if (!this.isOnShip()) {
               Vector3dc pos = this.position();
               Vec3 playerPos = playerHost.m_20182_();
               double distSqr = playerPos.m_82557_(new Vec3(pos.x(), pos.y(), pos.z()));
               if (distSqr > 6400.0) {
                  this.disconnectPlayer();
                  return;
               }
            }

            if (!playerHost.m_21023_((MobEffect)TaovEffects.IN_FIRE_CONTROL_EFFECT.get())) {
               playerHost.m_7292_(new MobEffectInstance((MobEffect)TaovEffects.IN_FIRE_CONTROL_EFFECT.get(), 190, 0, false, false));
            } else {
               if (playerHost.m_21124_((MobEffect)TaovEffects.IN_FIRE_CONTROL_EFFECT.get()).m_267577_()) {
                  this.disconnectPlayer();
                  return;
               }

               int duration = playerHost.m_21124_((MobEffect)TaovEffects.IN_FIRE_CONTROL_EFFECT.get()).m_19557_();
               if (duration > 800) {
                  this.disconnectPlayer();
                  return;
               }

               playerHost.m_7292_(new MobEffectInstance((MobEffect)TaovEffects.IN_FIRE_CONTROL_EFFECT.get(), 190 + duration, 0, false, false));
            }
         }
      }
   }

   public void disconnectPlayer() {
      ServerPlayer playerHost = this.playerHost();
      if (playerHost != null) {
         playerHost.m_213846_(Component.m_237115_("block.taov_core.player_cannon_control_block.force_disconnect"));
      }

      this.playerHostUUID = null;
      this.cachedRelatedPlayerPos = BlockPos.f_121853_;
   }

   public double keepYawInRange(double yaw) {
      double phi = this.degreeOffset();
      double arg1 = Math.toRadians(yaw - (phi - this.rangeLeft));
      double arg2 = Math.toRadians(yaw - (phi + this.rangeRight));
      double arg3 = Math.toRadians(yaw - phi);
      double sinAxis = Math.sin(arg3);
      if (sinAxis < 0.0 && Math.sin(arg1) < 0.0) {
         return phi - this.rangeLeft;
      } else {
         return sinAxis > 0.0 && Math.sin(arg2) > 0.0 ? phi + this.rangeRight : yaw;
      }
   }

   public void updateStressValue(VariableTicker.TickCallback callback) {
      if (this.running) {
         callback.setCooldownTicks(40);
         if (this.level().m_7702_(this.m_58899_().m_7495_()) instanceof PlayerCannonControllerKineticPortalBlockEntity kbe) {
            int rotateSpeed = Math.min((int)(Math.abs(kbe.calculateStressApplied() * kbe.getSpeed()) / 48.0F / (float)Math.max(2, this.connections())), 128);
            if (this.horizontalMode) {
               rotateSpeed *= 2;
            }

            this.setRotationSpeed((double)rotateSpeed);
         } else {
            this.setRotationSpeed(0.0);
         }
      }
   }

   @Override
   protected void tickAI() {
      this.aimWorker.tick();
      this.checkPlayerWorker.tick();
      this.stressWorker.tick();
   }

   @Override
   public void setRunning(boolean running) {
      if (running) {
         int cannons = this.getLinks().getLinkSize();
         this.setConnections(cannons);
         this.setRotationSpeed(0.0);
         if (cannons > 9 && !this.horizontalMode) {
            return;
         }

         if (cannons > 16) {
            return;
         }
      }

      super.setRunning(running);
   }

   public static AABB toAABB(AABBdc i) {
      return new AABB(i.minX(), i.minY(), i.minZ(), i.maxX(), i.maxY(), i.maxZ());
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.activeJoinAI();
      this.cacheHost();
   }

   public static Vec3 vel(Entity entity) {
      return entity instanceof IEntityDuck duck ? duck.controlCraft$velocityObserver() : entity.m_20184_().m_82490_(20.0);
   }

   @Override
   public void updateConnections() {
      this.setConnections(this.getLinks().getLinkSize());
      if (this.connections > 16 || this.connections > 9 && !this.horizontalMode) {
         this.setRunning(false);
      }
   }

   public double rangeRight() {
      return this.rangeRight;
   }

   public void setRangeRight(double rangeRight) {
      this.rangeRight = rangeRight;
   }

   public double rangeLeft() {
      return this.rangeLeft;
   }

   public void setRangeLeft(double rangeLeft) {
      this.rangeLeft = rangeLeft;
   }

   public double rangeLockLeft() {
      return this.rangeLockLeft;
   }

   public void setRangeLockLeft(double rangeLockLeft) {
      this.rangeLockLeft = rangeLockLeft;
   }

   public double rangeLockRight() {
      return this.rangeLockRight;
   }

   public void setRangeLockRight(double rangeLockRight) {
      this.rangeLockRight = rangeLockRight;
   }

   public double pitchOffset() {
      return this.pitchOffset;
   }

   public void setPitchOffset(double pitchOffset) {
      this.pitchOffset = pitchOffset;
   }

   public int connections() {
      return this.connections;
   }

   public void setConnections(int connections) {
      this.connections = connections;
   }

   public boolean horizontalMode() {
      return this.horizontalMode;
   }

   public void setHorizontalMode(boolean horizontalMode) {
      this.horizontalMode = horizontalMode;
   }
}
