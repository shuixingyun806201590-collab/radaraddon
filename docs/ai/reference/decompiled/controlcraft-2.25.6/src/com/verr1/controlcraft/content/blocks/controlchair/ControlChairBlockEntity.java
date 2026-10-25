package com.verr1.controlcraft.content.blocks.controlchair;

import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.simibubi.create.foundation.utility.animation.LerpedFloat;
import com.simibubi.create.foundation.utility.animation.LerpedFloat.Chaser;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.ControlChairPlant;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.input.ControlChairAxis;
import com.verr1.controlcraft.foundation.input.ControlChairButton;
import com.verr1.controlcraft.foundation.input.ControlChairClientInput;
import com.verr1.controlcraft.foundation.input.ControlChairInputFrame;
import com.verr1.controlcraft.foundation.input.ControlChairInputManager;
import com.verr1.controlcraft.foundation.input.ControlChairSession;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.type.descriptive.ControlChairRotationMode;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.Ship;

public class ControlChairBlockEntity extends OnShipBlockEntity implements IPlant {
   public static final NetworkKey FIRST_PERSON_ROTATION_MODE = NetworkKey.create("first_person_rotation_mode");
   public static final NetworkKey THIRD_PERSON_ROTATION_MODE = NetworkKey.create("third_person_rotation_mode");
   private static final float HANDLE_MAX_ANGLE = 30.0F;
   private static final double HANDLE_INPUT_LIMIT = 1.0;
   private static final double HANDLE_CHASE_SPEED = 0.25;
   private final ControlChairPlant plant;
   private final LerpedFloat animatedHandleRoll = LerpedFloat.angular();
   private final LerpedFloat animatedHandlePitch = LerpedFloat.angular();
   @Nullable
   private UUID currentPilotId = null;
   private String currentPilotName = "";
   private ControlChairRotationMode firstPersonRotationMode = ControlChairRotationMode.FOLLOW_SHIP;
   private ControlChairRotationMode thirdPersonRotationMode = ControlChairRotationMode.FOLLOW_SHIP;
   private float targetHandleRoll = 0.0F;
   private float targetHandlePitch = 0.0F;

   public ControlChairBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.buildRegistry(FIRST_PERSON_ROTATION_MODE)
         .withBasic(SerializePort.of(this::firstPersonRotationMode, this::setFirstPersonRotationMode, SerializeUtils.ofEnum(ControlChairRotationMode.class)))
         .withClient(ClientBuffer.ofEnum(ControlChairRotationMode.class))
         .dispatchToSync()
         .register();
      this.buildRegistry(THIRD_PERSON_ROTATION_MODE)
         .withBasic(SerializePort.of(this::thirdPersonRotationMode, this::setThirdPersonRotationMode, SerializeUtils.ofEnum(ControlChairRotationMode.class)))
         .withClient(ClientBuffer.ofEnum(ControlChairRotationMode.class))
         .dispatchToSync()
         .register();
      this.plant = new ControlChairPlant(this);
   }

   @Override
   public void tickServer() {
      super.tickServer();
      this.refreshPilotBinding();
   }

   @Override
   public void tickClient() {
      super.tickClient();
      this.tickHandleAnimation();
   }

   @Override
   public void removeServer() {
      super.removeServer();
      this.releaseBinding();
   }

   public boolean isOccupied() {
      return this.currentPilotId != null;
   }

   public double occupiedSignal() {
      return this.isOccupied() ? 1.0 : 0.0;
   }

   public boolean acceptingInput() {
      return this.session().map(ControlChairSession::acceptingInput).orElse(false);
   }

   public double axis(ControlChairAxis axis) {
      return this.acceptingInput() ? this.latestFrame().axis(axis) : 0.0;
   }

   public boolean button(ControlChairButton button) {
      return this.acceptingInput() && this.latestFrame().held(button);
   }

   public boolean thirdPersonView() {
      return this.session().map(ControlChairSession::thirdPersonView).orElse(false);
   }

   public double viewYaw() {
      return this.session().map(ControlChairSession::viewYaw).orElse(0.0);
   }

   public double viewPitch() {
      return this.session().map(ControlChairSession::viewPitch).orElse(0.0);
   }

   public double absYaw() {
      return angle(this.absViewForward()).yaw();
   }

   public double absPitch() {
      return angle(this.absViewForward()).pitch();
   }

   public Vector3d absViewForward() {
      return this.getAbsViewTransform().transform(new Vector3d(0.0, 0.0, 1.0)).normalize();
   }

   public ControlChairRotationMode firstPersonRotationMode() {
      return this.firstPersonRotationMode;
   }

   public void setFirstPersonRotationMode(ControlChairRotationMode firstPersonRotationMode) {
      this.firstPersonRotationMode = firstPersonRotationMode;
      this.queueUpdate(new NetworkKey[]{FIRST_PERSON_ROTATION_MODE});
   }

   public ControlChairRotationMode thirdPersonRotationMode() {
      return this.thirdPersonRotationMode;
   }

   public void setThirdPersonRotationMode(ControlChairRotationMode thirdPersonRotationMode) {
      this.thirdPersonRotationMode = thirdPersonRotationMode;
      this.queueUpdate(new NetworkKey[]{THIRD_PERSON_ROTATION_MODE});
   }

   public ControlChairRotationMode rotationMode(boolean thirdPerson) {
      return thirdPerson ? this.thirdPersonRotationMode() : this.firstPersonRotationMode();
   }

   public ControlChairRotationMode activeRotationMode() {
      return this.rotationMode(this.thirdPersonView());
   }

   public boolean transformRotation(boolean thirdPerson) {
      return this.rotationMode(thirdPerson) == ControlChairRotationMode.FOLLOW_SHIP;
   }

   public boolean transformRotation() {
      return this.transformRotation(this.thirdPersonView());
   }

   @OnlyIn(Dist.CLIENT)
   public float animatedHandleRoll(float partialTicks) {
      return this.animatedHandleRoll.getValue(partialTicks);
   }

   @OnlyIn(Dist.CLIENT)
   public float animatedHandlePitch(float partialTicks) {
      return this.animatedHandlePitch.getValue(partialTicks);
   }

   @Nullable
   public UUID currentPilotId() {
      return this.currentPilotId;
   }

   public String currentPilotName() {
      return this.currentPilotName;
   }

   public Optional<ControlChairSession> session() {
      return this.currentPilotId == null ? Optional.empty() : ControlChairInputManager.sessionOf(this.currentPilotId);
   }

   private void refreshPilotBinding() {
      Player pilot = this.findPilot();
      UUID nextPilotId = pilot == null ? null : pilot.m_20148_();
      if (Objects.equals(this.currentPilotId, nextPilotId)) {
         if (pilot != null) {
            this.currentPilotName = pilot.m_7755_().getString();
            ControlChairInputManager.ensureBound(pilot.m_20148_(), this.getWorldBlockPos());
         }

         if (pilot == null) {
            this.currentPilotName = "";
         }
      } else {
         this.releaseBinding();
         this.currentPilotId = nextPilotId;
         this.currentPilotName = pilot == null ? "" : pilot.m_7755_().getString();
         if (nextPilotId != null) {
            ControlChairInputManager.bind(nextPilotId, this.getWorldBlockPos());
         }
      }
   }

   private void releaseBinding() {
      if (this.currentPilotId != null) {
         ControlChairInputManager.releasePlayer(this.currentPilotId);
      } else {
         ControlChairInputManager.releaseChair(this.getWorldBlockPos());
      }

      this.currentPilotId = null;
      this.currentPilotName = "";
   }

   @Nullable
   private Player findPilot() {
      return this.f_58857_ == null
         ? null
         : this.f_58857_
            .m_45976_(SeatEntity.class, new AABB(this.m_58899_()))
            .stream()
            .flatMap(seat -> seat.m_20197_().stream())
            .filter(Player.class::isInstance)
            .map(Player.class::cast)
            .findFirst()
            .orElse(null);
   }

   @NotNull
   @Override
   public NamedComponent plant() {
      return this.plant;
   }

   public Quaterniond getViewTransform() {
      return new Quaterniond().rotateY(Math.toRadians(-this.viewYaw())).rotateX(Math.toRadians(this.viewPitch())).normalize();
   }

   public Quaterniond getAbsViewTransform() {
      Quaterniondc rawRotation = this.getViewTransform();
      return this.transformRotation() ? this.getViewBaseRotation().mul(rawRotation, new Quaterniond()) : new Quaterniond(rawRotation);
   }

   public Quaterniond getViewBaseRotation() {
      Quaterniond q = new Quaterniond();
      Ship ship = this.getShipOn();
      if (ship == null) {
         return q;
      } else {
         return ship instanceof ClientShip clientShip
            ? new Quaterniond(clientShip.getRenderTransform().getShipToWorldRotation())
            : new Quaterniond(this.readSelf().quaternion());
      }
   }

   private ControlChairInputFrame latestFrame() {
      return this.session().map(ControlChairSession::latestFrame).orElse(ControlChairInputFrame.empty());
   }

   @OnlyIn(Dist.CLIENT)
   private void tickHandleAnimation() {
      this.updateTargetHandleAngles();
      this.animatedHandleRoll.chase((double)this.targetHandleRoll, 0.25, Chaser.EXP);
      this.animatedHandlePitch.chase((double)this.targetHandlePitch, 0.25, Chaser.EXP);
      this.animatedHandleRoll.tickChaser();
      this.animatedHandlePitch.tickChaser();
   }

   @OnlyIn(Dist.CLIENT)
   private void updateTargetHandleAngles() {
      ControlChairClientInput.RenderState renderState = ControlChairClientInput.renderState();
      if (renderState.active() && renderState.chairPos() != null && this.getWorldBlockPos().equals(renderState.chairPos())) {
         this.targetHandleRoll = inputToHandleAngle(renderState.roll());
         this.targetHandlePitch = inputToHandleAngle(renderState.pitch());
      } else {
         this.targetHandleRoll = 0.0F;
         this.targetHandlePitch = 0.0F;
      }
   }

   private static float inputToHandleAngle(double input) {
      return (float)Mth.m_14008_(input, -1.0, 1.0) * 30.0F;
   }

   private static ControlChairBlockEntity.Angles angle(Vector3dc view) {
      return new ControlChairBlockEntity.Angles(
         MathUtils.angleReset(Math.toDegrees(Math.atan2(-view.x(), view.z()))), Mth.m_14008_(Math.toDegrees(Math.asin(-view.y())), -90.0, 90.0)
      );
   }

   private static record Angles(double yaw, double pitch) {
   }
}
