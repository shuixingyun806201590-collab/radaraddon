package com.verr1.taov.blocks.forbes_aa;

import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.entities.forbes_aa.ForbesAASeatEntity;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.index.TaovEntities;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption.Block;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.CannonContraptionProviderBlock;

public class ForbesAAGunBlockEntity extends TaovBlockEntityBase implements Block {
   public static final float MIN_PITCH = -10.0F;
   public static final float MAX_PITCH = 85.0F;
   public static final float ROTATION_COEFFICIENT = 0.15F;
   public static final int DEFAULT_FIRE_POWER = 12;
   private static final double SEAT_LEFT_OFFSET = 0.72;
   private static final double SEAT_BACK_OFFSET = 0.58;
   private static final double SEAT_DOWN_OFFSET = 2.2;
   private static final double CAMERA_FORWARD_OFFSET = 0.95;
   private static final double CAMERA_RIGHT_OFFSET = 0.4;
   private static final double CAMERA_UP_OFFSET = 0.5;
   @Nullable
   private PitchOrientedContraptionEntity mountedContraption;
   private boolean running;
   private boolean triggerHeld;
   private float yaw;
   private float pitch;
   private float prevYaw;
   private float prevPitch;
   private int clientContraptionId = -1;
   private int clientSeatId = -1;
   private long shipId = -1L;
   @Nullable
   private UUID riderUuid;

   public ForbesAAGunBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      if (state.m_61138_(BlockStateProperties.f_61374_)) {
         this.yaw = ((Direction)state.m_61143_(BlockStateProperties.f_61374_)).m_122435_();
         this.prevYaw = this.yaw;
      }

      this.registerSynchronizable(this::running, this::setClientRunning, SerializeUtils.BOOLEAN, TaovNetKeys.RUNNING);
      this.registerSynchronizable(this::yaw, this::setClientYaw, SerializeUtils.FLOAT, TaovNetKeys.TARGET_YAW);
      this.registerSynchronizable(this::pitch, this::setClientPitch, SerializeUtils.FLOAT, TaovNetKeys.TARGET_PITCH);
      this.registerSynchronizable(this::clientContraptionId, this::setClientContraptionId, SerializeUtils.INT, TaovNetKeys.CONTRAPTION_ID);
      this.registerSynchronizable(this::clientSeatId, this::setClientSeatId, SerializeUtils.INT, TaovNetKeys.SEAT_ENTITY_ID);
      this.registerSynchronizable(this::shipId, this::setClientShipId, SerializeUtils.LONG, TaovNetKeys.SHIP_ID);
      this.registerSynchronizable(this::triggerHeld, this::setClientTriggerHeld, SerializeUtils.BOOLEAN, TaovNetKeys.SYNC_0);
   }

   public boolean running() {
      return this.running;
   }

   public float yaw() {
      return this.yaw;
   }

   public float pitch() {
      return this.pitch;
   }

   public float prevYaw() {
      return this.prevYaw;
   }

   public float prevPitch() {
      return this.prevPitch;
   }

   public long shipId() {
      return this.shipId;
   }

   public boolean triggerHeld() {
      return this.triggerHeld;
   }

   public int clientSeatId() {
      return this.clientSeatId;
   }

   public int clientContraptionId() {
      return this.clientContraptionId;
   }

   @Nullable
   public PitchOrientedContraptionEntity mountedContraption() {
      return this.mountedContraption;
   }

   public boolean hasRider(ServerPlayer player) {
      return this.riderUuid != null && this.riderUuid.equals(player.m_20148_());
   }

   public void mount(ServerPlayer player) {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         if (!this.running || this.mountedContraption == null || !this.mountedContraption.m_6084_()) {
            try {
               this.assemble();
            } catch (AssemblyException var3) {
               player.m_5661_(var3.component, true);
               this.sendData();
               return;
            }
         }

         ForbesAASeatEntity seat = this.getOrCreateSeatEntity();
         if (seat != null) {
            this.riderUuid = player.m_20148_();
            player.m_7998_(seat, true);
            this.syncForNear(true, new NetworkKey[]{TaovNetKeys.SEAT_ENTITY_ID});
            this.sendData();
         }
      }
   }

   public void toggleAssembly() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         if (!this.running && this.mountedContraption == null) {
            try {
               this.assemble();
            } catch (AssemblyException var2) {
               TaovMod.LOGGER.info("Failed to assemble Forbes AA gun at {}: {}", this.f_58858_, var2.component.getString());
               this.sendData();
            }
         } else {
            this.disassemble();
            this.sendData();
         }
      }
   }

   public void setAimFromClient(ServerPlayer player, float yaw, float pitch) {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         if (this.hasRider(player)) {
            this.setServerYaw(wrapDegrees(yaw));
            this.setServerPitch(Mth.m_14036_(pitch, -10.0F, 85.0F));
         }
      }
   }

   public void setClientPredictedAim(float yaw, float pitch) {
      if (this.f_58857_ == null || this.f_58857_.f_46443_) {
         this.updateClientYaw(yaw);
         this.updateClientPitch(pitch);
         this.applyRotation();
      }
   }

   public void setClientRenderAim(float yaw, float pitch) {
      if (this.f_58857_ == null || this.f_58857_.f_46443_) {
         float wrappedYaw = wrapDegrees(yaw);
         float clampedPitch = Mth.m_14036_(pitch, -10.0F, 85.0F);
         this.prevYaw = wrappedYaw;
         this.yaw = wrappedYaw;
         this.prevPitch = clampedPitch;
         this.pitch = clampedPitch;
         this.applyRotation();
         if (this.mountedContraption != null) {
            this.mountedContraption.prevPitch = this.mountedContraption.pitch;
            this.mountedContraption.prevYaw = this.mountedContraption.yaw;
            this.mountedContraption.f_19860_ = this.mountedContraption.m_146909_();
            this.mountedContraption.f_19859_ = this.mountedContraption.m_146908_();
         }
      }
   }

   public void setTriggerFromClient(ServerPlayer player, boolean triggerHeld) {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         if (this.hasRider(player)) {
            this.setServerTriggerHeld(triggerHeld);
         }
      }
   }

   private void setServerYaw(float yaw) {
      if (!(Math.abs(Mth.m_14177_(yaw - this.yaw)) < 0.01F)) {
         this.yaw = yaw;
         this.syncForNear(true, new NetworkKey[]{TaovNetKeys.TARGET_YAW});
         this.m_6596_();
      }
   }

   private void setServerPitch(float pitch) {
      if (!(Math.abs(pitch - this.pitch) < 0.01F)) {
         this.pitch = pitch;
         this.syncForNear(true, new NetworkKey[]{TaovNetKeys.TARGET_PITCH});
         this.m_6596_();
      }
   }

   private void setServerRunning(boolean running) {
      if (this.running != running) {
         this.running = running;
         this.syncForNear(true, new NetworkKey[]{TaovNetKeys.RUNNING});
         this.m_6596_();
      }
   }

   private void setServerTriggerHeld(boolean triggerHeld) {
      if (this.triggerHeld != triggerHeld) {
         this.triggerHeld = triggerHeld;
         this.syncForNear(true, new NetworkKey[]{TaovNetKeys.SYNC_0});
         this.updateContraptionFireRate(triggerHeld ? 12 : 0);
         this.m_6596_();
      }
   }

   private void setClientRunning(Boolean running) {
      this.running = running != null && running;
   }

   private void setClientYaw(Float yaw) {
      if (yaw != null) {
         this.updateClientYaw(yaw);
      }
   }

   private void setClientPitch(Float pitch) {
      if (pitch != null) {
         this.updateClientPitch(pitch);
      }
   }

   private void setClientTriggerHeld(Boolean triggerHeld) {
      this.triggerHeld = triggerHeld != null && triggerHeld;
   }

   private void setClientShipId(Long shipId) {
      this.shipId = shipId == null ? -1L : shipId;
   }

   private void setServerShipId(long shipId) {
      if (this.shipId != shipId) {
         this.shipId = shipId;
         this.syncForNear(true, new NetworkKey[]{TaovNetKeys.SHIP_ID});
         this.m_6596_();
      }
   }

   private void setClientContraptionId(Integer contraptionId) {
      this.clientContraptionId = contraptionId == null ? -1 : contraptionId;
      if (this.f_58857_ != null && this.f_58857_.f_46443_ && this.clientContraptionId >= 0) {
         if (this.f_58857_.m_6815_(this.clientContraptionId) instanceof PitchOrientedContraptionEntity contraption) {
            this.mountedContraption = contraption;
         }
      }
   }

   private void setServerContraptionId(int contraptionId) {
      if (this.clientContraptionId != contraptionId) {
         this.clientContraptionId = contraptionId;
         this.syncForNear(true, new NetworkKey[]{TaovNetKeys.CONTRAPTION_ID});
         this.m_6596_();
      }
   }

   private void setClientSeatId(Integer seatId) {
      this.clientSeatId = seatId == null ? -1 : seatId;
   }

   private void updateClientYaw(float yaw) {
      float wrapped = wrapDegrees(yaw);
      if (!(Math.abs(Mth.m_14177_(wrapped - this.yaw)) < 0.01F)) {
         this.prevYaw = this.yaw;
         this.yaw = wrapped;
      }
   }

   private void updateClientPitch(float pitch) {
      float clamped = Mth.m_14036_(pitch, -10.0F, 85.0F);
      if (!(Math.abs(clamped - this.pitch) < 0.01F)) {
         this.prevPitch = this.pitch;
         this.pitch = clamped;
      }
   }

   private void setServerSeatId(int seatId) {
      if (this.clientSeatId != seatId) {
         this.clientSeatId = seatId;
         this.syncForNear(true, new NetworkKey[]{TaovNetKeys.SEAT_ENTITY_ID});
         this.m_6596_();
      }
   }

   public void tickCommon() {
      super.tickCommon();
      this.prevYaw = this.yaw;
      this.prevPitch = this.pitch;
      if (this.mountedContraption != null && !this.mountedContraption.m_6084_()) {
         this.mountedContraption = null;
         if (!this.isClientSide()) {
            this.setServerRunning(false);
            this.setServerContraptionId(-1);
         }
      }

      this.applyRotation();
   }

   public void tickServer() {
      super.tickServer();
      if (this.running) {
         if (this.triggerHeld) {
            this.updateContraptionFireRate(12);
         }

         this.tickSeatEntity();
      }
   }

   private void tickSeatEntity() {
      if (this.level().m_6815_(this.clientSeatId) instanceof ForbesAASeatEntity seat && seat.m_6084_()) {
         seat.setController(this.f_58858_, this.shipId);
         Vector3dc seatPos = this.seatPositionWorld(1.0F);
         seat.m_6034_(seatPos.x(), seatPos.y(), seatPos.z());
         if (seat.m_20197_().isEmpty()) {
            this.riderUuid = null;
            this.setServerTriggerHeld(false);
         }

         return;
      }

      if (this.clientSeatId != -1) {
         this.setServerSeatId(-1);
      }

      this.riderUuid = null;
      this.setServerTriggerHeld(false);
   }

   protected void assemble() throws AssemblyException {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_ && !this.running) {
         BlockPos assemblyPos = this.assemblyPosition();
         if (this.f_58857_.m_151570_(assemblyPos)) {
            throw new AssemblyException(Component.m_237113_("Cannon block is outside of world"));
         } else if (this.f_58857_.m_8055_(assemblyPos).m_60734_() instanceof CannonContraptionProviderBlock providerBlock) {
            AbstractMountedCannonContraption mountedCannon = providerBlock.getCannonContraption();
            if (mountedCannon instanceof MountedAutocannonContraption) {
               if (mountedCannon.assemble(this.f_58857_, assemblyPos)) {
                  Direction facing = this.getDirection();
                  Direction initialOrientation = mountedCannon.initialOrientation();
                  if (facing.m_122434_() == initialOrientation.m_122434_() || !initialOrientation.m_122434_().m_122479_()) {
                     if (!mountedCannon.canBeTurnedByController(this)) {
                        throw new AssemblyException(Component.m_237113_("Forbes AA gun needs a controller-mode autocannon, not a handle autocannon"));
                     } else {
                        mountedCannon.removeBlocksFromWorld(this.f_58857_, BlockPos.f_121853_);
                        this.mountedContraption = PitchOrientedContraptionEntity.create(this.f_58857_, mountedCannon, initialOrientation, this);
                        this.resetContraptionToOffset();
                        this.f_58857_.m_7967_(this.mountedContraption);
                        this.setServerRunning(true);
                        this.setServerContraptionId(this.mountedContraption.m_19879_());
                        this.setServerShipId(this.getShipOrGroundID());
                        AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(this.f_58857_, this.f_58858_);
                        this.sendData();
                     }
                  }
               }
            }
         }
      }
   }

   public void disassemble() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         this.setServerTriggerHeld(false);
         Entity seat = this.f_58857_.m_6815_(this.clientSeatId);
         if (seat instanceof ForbesAASeatEntity) {
            seat.m_20153_();
            seat.m_146870_();
         }

         this.setServerSeatId(-1);
         this.riderUuid = null;
         if (this.mountedContraption != null) {
            this.resetContraptionToOffset();
            this.mountedContraption.m_20223_(new CompoundTag());
            this.mountedContraption.disassemble();
            AllSoundEvents.CONTRAPTION_DISASSEMBLE.playOnServer(this.f_58857_, this.f_58858_);
         }

         this.mountedContraption = null;
         this.setServerContraptionId(-1);
         this.setServerRunning(false);
         this.sendData();
      }
   }

   @Nullable
   private ForbesAASeatEntity getOrCreateSeatEntity() {
      if (this.level().m_6815_(this.clientSeatId) instanceof ForbesAASeatEntity seat && seat.m_6084_()) {
         seat.setController(this.f_58858_, this.shipId);
         return seat;
      }

      ForbesAASeatEntity seat = new ForbesAASeatEntity((EntityType<?>)TaovEntities.FORBES_AA_SEAT.get(), this.level());
      seat.setController(this.f_58858_, this.shipId);
      Vector3dc seatPos = this.seatPositionWorld(1.0F);
      seat.m_6034_(seatPos.x(), seatPos.y(), seatPos.z());
      this.level().m_7967_(seat);
      this.setServerSeatId(seat.m_19879_());
      return seat;
   }

   private void resetContraptionToOffset() {
      if (this.mountedContraption != null) {
         this.yaw = this.getContraptionDirection().m_122435_();
         this.pitch = 0.0F;
         this.prevYaw = this.yaw;
         this.prevPitch = this.pitch;
         this.mountedContraption.pitch = this.signedContraptionPitch();
         this.mountedContraption.yaw = this.yaw;
         this.mountedContraption.prevPitch = this.mountedContraption.pitch;
         this.mountedContraption.prevYaw = this.mountedContraption.yaw;
         this.mountedContraption.m_146926_(this.mountedContraption.pitch);
         this.mountedContraption.m_146922_(this.mountedContraption.yaw);
         this.mountedContraption.f_19860_ = this.mountedContraption.m_146909_();
         this.mountedContraption.f_19859_ = this.mountedContraption.m_146908_();
         Vec3 vec = Vec3.m_82539_(this.assemblyPosition());
         this.mountedContraption.m_146884_(vec);
      }
   }

   protected void applyRotation() {
      if (this.mountedContraption != null) {
         this.mountedContraption.prevPitch = this.mountedContraption.pitch;
         this.mountedContraption.prevYaw = this.mountedContraption.yaw;
         this.mountedContraption.pitch = this.signedContraptionPitch();
         this.mountedContraption.yaw = this.yaw;
         this.mountedContraption.m_146926_(this.mountedContraption.pitch);
         this.mountedContraption.m_146922_(this.mountedContraption.yaw);
      }
   }

   private float signedContraptionPitch() {
      Direction dir = this.mountedContraption == null ? this.getDirection() : this.mountedContraption.getInitialOrientation();
      boolean flag = dir.m_122421_() == AxisDirection.POSITIVE == (dir.m_122434_() == Axis.X);
      float sign = flag ? 1.0F : -1.0F;
      return this.pitch * sign;
   }

   private void updateContraptionFireRate(int firePower) {
      if (this.f_58857_ instanceof ServerLevel serverLevel && this.mountedContraption != null) {
         if (this.mountedContraption.getContraption() instanceof AbstractMountedCannonContraption cannon) {
            cannon.onRedstoneUpdate(serverLevel, this.mountedContraption, true, firePower, this);
         }

         return;
      }
   }

   public Vector3d pivotPositionShip() {
      BlockPos pivot = this.assemblyPosition();
      return new Vector3d((double)pivot.m_123341_() + 0.5, (double)pivot.m_123342_() + 0.5, (double)pivot.m_123343_() + 0.5);
   }

   public Vector3d seatPositionShip() {
      return this.seatPositionShip(1.0F);
   }

   public Vector3d seatPositionShip(float partialTicks) {
      float smoothYaw = this.renderYaw(partialTicks);
      Vector3d forward = horizontalForward(smoothYaw);
      Vector3d left = horizontalLeft(smoothYaw);
      return this.pivotPositionShip().fma(-0.58, forward).fma(0.72, left).add(0.0, -2.2, 0.0);
   }

   public Vector3d cameraPositionShip(float partialTicks) {
      float smoothYaw = this.renderYaw(partialTicks);
      float smoothPitch = Mth.m_14179_(partialTicks, this.prevPitch, this.pitch);
      Vector3d forward = barrelForward(smoothYaw, smoothPitch);
      Vector3d left = horizontalLeft(smoothYaw);
      Vector3d up = cameraUpShip(smoothYaw, smoothPitch);
      return this.pivotPositionShip().fma(0.95, forward).fma(-0.4, left).fma(0.5, up);
   }

   public float renderYaw(float partialTicks) {
      return lerpAngle(this.prevYaw, this.yaw, partialTicks);
   }

   public Vector3dc seatPositionWorld(float partialTicks) {
      return this.transformPositionToWorld(this.seatPositionShip(partialTicks));
   }

   public Vector3dc transformPositionToWorld(Vector3dc shipPosition) {
      return this.isOnShip() ? this.readSelf().s2wTransform().transformPosition(shipPosition, new Vector3d()) : new Vector3d(shipPosition);
   }

   public boolean isAttachedTo(AbstractContraptionEntity entity) {
      return this.mountedContraption == entity;
   }

   public void attach(PitchOrientedContraptionEntity contraption) {
      if (contraption.getContraption() instanceof AbstractMountedCannonContraption) {
         this.mountedContraption = contraption;
         if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
            this.setServerRunning(true);
            this.setServerContraptionId(contraption.m_19879_());
            this.sendData();
         }
      }
   }

   public void onStall() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         this.sendData();
      }
   }

   public BlockPos getDismountPositionForContraption(PitchOrientedContraptionEntity poce) {
      Direction facing = this.mountedContraption == null ? this.getDirection() : this.mountedContraption.getInitialOrientation();
      return this.f_58858_.m_121945_(facing.m_122424_()).m_121945_(this.getVerticalDirection().m_122424_());
   }

   public BlockState getControllerState() {
      return this.m_58900_();
   }

   public BlockPos getControllerBlockPos() {
      return this.f_58858_;
   }

   public Direction getContraptionDirection() {
      return this.mountedContraption == null
         ? this.getDirection()
         : ((AbstractMountedCannonContraption)this.mountedContraption.getContraption()).initialOrientation();
   }

   public void remove() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         this.disassemble();
      }

      super.remove();
   }

   @NotNull
   public Direction getDirection() {
      BlockState state = this.m_58900_();
      return state.m_61138_(ForbesAAGunBlock.HORIZONTAL_FACING) ? (Direction)state.m_61143_(ForbesAAGunBlock.HORIZONTAL_FACING) : Direction.NORTH;
   }

   @NotNull
   public Direction getVerticalDirection() {
      BlockState state = this.m_58900_();
      return state.m_61138_(ForbesAAGunBlock.VERTICAL_DIRECTION) ? (Direction)state.m_61143_(ForbesAAGunBlock.VERTICAL_DIRECTION) : Direction.DOWN;
   }

   public BlockPos assemblyPosition() {
      return this.f_58858_.m_5484_(this.getVerticalDirection(), -2);
   }

   private static Vector3d barrelForward(float yaw, float pitch) {
      return viewDirection(yaw, -pitch);
   }

   private static Vector3d horizontalForward(float yaw) {
      return viewDirection(yaw, 0.0F);
   }

   private static Vector3d horizontalLeft(float yaw) {
      double yawRad = Math.toRadians((double)yaw);
      return new Vector3d(Math.cos(yawRad), 0.0, Math.sin(yawRad)).normalize();
   }

   private static Vector3d cameraUpShip(float yaw, float pitch) {
      Vector3d forward = barrelForward(yaw, pitch);
      Vector3d left = horizontalLeft(yaw);
      return forward.cross(left, new Vector3d()).normalize();
   }

   private static Vector3d viewDirection(float cameraYaw, float cameraPitch) {
      double yawRad = Math.toRadians((double)cameraYaw);
      double pitchRad = Math.toRadians((double)cameraPitch);
      double cosPitch = Math.cos(pitchRad);
      return new Vector3d(-Math.sin(yawRad) * cosPitch, -Math.sin(pitchRad), Math.cos(yawRad) * cosPitch).normalize();
   }

   public static float lerpAngle(float from, float to, float partialTicks) {
      return from + Mth.m_14177_(to - from) * partialTicks;
   }

   private static float wrapDegrees(float value) {
      float wrapped = value % 360.0F;
      if (wrapped < 0.0F) {
         wrapped += 360.0F;
      }

      return wrapped;
   }
}
