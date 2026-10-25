package com.verr1.taov.blocks.cannon_companion;

import com.jozufozu.flywheel.util.transform.TransformStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity.ContraptionRotationState;
import com.simibubi.create.foundation.utility.AngleHelper;
import com.simibubi.create.foundation.utility.NBTHelper;
import com.simibubi.create.foundation.utility.VecHelper;
import com.verr1.taov.index.TaovEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

public class CannonCompanionContraptionEntity extends AbstractContraptionEntity {
   protected BlockPos controllerPos;
   protected Direction angleDirection = Direction.UP;
   protected Direction leftDirection = Direction.NORTH;
   protected boolean multiTurret = false;
   protected float yawOffset = 0.0F;
   protected double prevAngle;
   protected double angle;

   public CannonCompanionContraptionEntity(EntityType<?> entityTypeIn, Level worldIn) {
      super(entityTypeIn, worldIn);
   }

   public static CannonCompanionContraptionEntity create(Level world, CannonCompanionBlockEntity controller, Contraption contraption) {
      CannonCompanionContraptionEntity entity = new CannonCompanionContraptionEntity((EntityType<?>)TaovEntities.CANNON_COMP.get(), world);
      entity.controllerPos = controller.m_58899_();
      entity.setContraption(contraption);
      return entity;
   }

   protected void readAdditional(CompoundTag compound, boolean spawnPacket) {
      super.readAdditional(compound, spawnPacket);
      if (compound.m_128441_("ControllerRelative")) {
         this.controllerPos = NbtUtils.m_129239_(compound.m_128469_("ControllerRelative")).m_121955_(this.m_20183_());
      }

      if (compound.m_128441_("AngleDirection")) {
         this.angleDirection = (Direction)NBTHelper.readEnum(compound, "AngleDirection", Direction.class);
      }

      if (compound.m_128441_("LeftDirection")) {
         this.leftDirection = (Direction)NBTHelper.readEnum(compound, "LeftDirection", Direction.class);
      }

      this.angle = (double)compound.m_128457_("Angle");
      this.multiTurret = compound.m_128471_("MultiTurret");
   }

   protected void writeAdditional(CompoundTag compound, boolean spawnPacket) {
      super.writeAdditional(compound, spawnPacket);
      if (this.controllerPos != null) {
         compound.m_128365_("ControllerRelative", NbtUtils.m_129224_(this.controllerPos.m_121996_(this.m_20183_())));
      }

      NBTHelper.writeEnum(compound, "LeftDirection", this.leftDirection);
      NBTHelper.writeEnum(compound, "AngleDirection", this.angleDirection);
      compound.m_128350_("Angle", (float)this.angle);
      compound.m_128379_("MultiTurret", this.multiTurret);
   }

   protected void tickContraption() {
      this.prevAngle = this.angle;
      if (this.controllerPos != null) {
         if (this.m_9236_().m_46749_(this.controllerPos)) {
            CannonCompanionBlockEntity controller = this.getCannonCompanion();
            if (controller == null) {
               this.m_146870_();
            } else {
               if (!controller.isAttachedTo(this)) {
                  controller.attach(this);
                  if (this.m_9236_().f_46443_) {
                     this.m_6034_(this.m_20185_(), this.m_20186_(), this.m_20189_());
                  }
               }
            }
         }
      }
   }

   public void setYawOffset(float yawOffset) {
      this.yawOffset = yawOffset;
   }

   protected CannonCompanionBlockEntity getCannonCompanion() {
      if (this.controllerPos == null) {
         return null;
      } else if (!this.m_9236_().m_46749_(this.controllerPos)) {
         return null;
      } else {
         BlockEntity be = this.m_9236_().m_7702_(this.controllerPos);
         return be instanceof CannonCompanionBlockEntity ? (CannonCompanionBlockEntity)be : null;
      }
   }

   public void setAngleDirection(Direction rotationAxis) {
      this.angleDirection = rotationAxis;
   }

   public float getAngle(float partialTicks) {
      return partialTicks == 1.0F ? (float)this.angle : AngleHelper.angleLerp((double)partialTicks, this.prevAngle, this.angle);
   }

   public Vec3 applyRotation(Vec3 localPos, float partialTicks) {
      Axis rotationAxis = this.angleDirection.m_122434_();
      return VecHelper.rotate(localPos, (double)this.getAngle(partialTicks), rotationAxis);
   }

   public Vec3 reverseRotation(Vec3 localPos, float partialTicks) {
      Axis rotationAxis = this.angleDirection.m_122434_();
      return VecHelper.rotate(localPos, (double)(-this.getAngle(partialTicks)), rotationAxis);
   }

   protected StructureTransform makeStructureTransform() {
      BlockPos offset = BlockPos.m_274446_(this.getAnchorVec().m_82520_(0.5, 0.5, 0.5));
      if (!this.multiTurret) {
         offset = offset.m_121945_(this.leftDirection);
      }

      return new StructureTransform(offset, 0.0F, 0.0F, 0.0F);
   }

   protected float getStalledAngle() {
      return 0.0F;
   }

   public void setAngle(float v) {
      this.angle = (double)v;
   }

   protected void handleStallInformation(double x, double y, double z, float angle) {
      this.m_20343_(x, y, z);
      this.angle = this.prevAngle = (double)angle;
   }

   public ContraptionRotationState getRotationState() {
      ContraptionRotationState crs = new ContraptionRotationState();
      Axis rotationAxis = this.angleDirection.m_122434_();
      if (rotationAxis == Axis.X) {
         crs.xRotation = (float)this.angle;
      }

      if (rotationAxis == Axis.Y) {
         crs.yRotation = (float)this.angle;
      }

      if (rotationAxis == Axis.Z) {
         crs.zRotation = (float)this.angle;
      }

      return crs;
   }

   public void applyLocalTransforms(PoseStack matrixStack, float partialTicks) {
      float angle = this.getAngle(partialTicks);
      Axis axis = this.angleDirection.m_122434_();
      if (this.multiTurret) {
         ((TransformStack)((TransformStack)((TransformStack)TransformStack.cast(matrixStack).nudge(this.m_19879_())).centre())
               .rotate((double)(angle + this.yawOffset), axis))
            .unCentre();
      } else {
         ((TransformStack)((TransformStack)((TransformStack)((TransformStack)TransformStack.cast(matrixStack).nudge(this.m_19879_()))
                     .translate(this.leftDirection.m_122436_()))
                  .centre())
               .rotate((double)(angle + this.yawOffset), axis))
            .unCentre();
      }
   }

   public Direction leftDirection() {
      return this.leftDirection;
   }

   public void setLeftDirection(Direction leftDirection) {
      this.leftDirection = leftDirection;
   }

   public void setMultiTurret(boolean multiTurret) {
      this.multiTurret = multiTurret;
   }
}
