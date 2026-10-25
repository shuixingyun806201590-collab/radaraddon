package com.verr1.controlcraft.content.blocks.flap;

import com.jozufozu.flywheel.util.transform.TransformStack;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity.ContraptionRotationState;
import com.simibubi.create.foundation.utility.AngleHelper;
import com.simibubi.create.foundation.utility.NBTHelper;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftEntities;
import com.verr1.controlcraft.utils.MathUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

public class FlapContraptionEntity extends AbstractContraptionEntity {
   protected BlockPos controllerPos;
   protected Direction angleDirection = Direction.UP;
   protected Direction tiltDirection = Direction.NORTH;
   protected double prevAngle;
   protected double angle;
   protected double prevTilt;
   protected double tilt;
   protected Vec3 localRotationCenter = new Vec3(0.5, 0.5, 0.5);

   public FlapContraptionEntity(EntityType<?> entityTypeIn, Level worldIn) {
      super(entityTypeIn, worldIn);
      this.f_19811_ = true;
   }

   public static FlapContraptionEntity create(Level world, CompactFlapBlockEntity controller, Contraption contraption) {
      FlapContraptionEntity entity = new FlapContraptionEntity((EntityType<?>)ControlCraftEntities.FLAP.get(), world);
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

      if (compound.m_128441_("TiltDirection")) {
         this.tiltDirection = (Direction)NBTHelper.readEnum(compound, "TiltDirection", Direction.class);
      }

      this.angle = (double)compound.m_128457_("Angle");
      this.tilt = (double)compound.m_128457_("Tilt");
   }

   protected void writeAdditional(CompoundTag compound, boolean spawnPacket) {
      super.writeAdditional(compound, spawnPacket);
      if (this.controllerPos != null) {
         compound.m_128365_("ControllerRelative", NbtUtils.m_129224_(this.controllerPos.m_121996_(this.m_20183_())));
      }

      NBTHelper.writeEnum(compound, "AngleDirection", this.angleDirection);
      NBTHelper.writeEnum(compound, "TiltDirection", this.tiltDirection);
      compound.m_128350_("Angle", (float)this.angle);
      compound.m_128350_("Tilt", (float)this.tilt);
   }

   protected void tickContraption() {
      this.prevAngle = this.angle;
      this.prevTilt = this.tilt;
      if (this.controllerPos != null) {
         if (this.m_9236_().m_46749_(this.controllerPos)) {
            CompactFlapBlockEntity controller = this.getFlap();
            if (controller == null) {
               this.m_146870_();
            } else {
               if (!controller.isAttachedTo(this)) {
                  controller.attach(this);
                  if (this.m_9236_().f_46443_) {
                     this.m_6034_(this.m_20185_(), this.m_20186_(), this.m_20189_());
                  }
               }

               this.updateRotationCenter(controller);
            }
         }
      }
   }

   private void updateRotationCenter(CompactFlapBlockEntity controller) {
      Vec3 desiredWorldCenter = Vec3.m_82512_(controller.m_58899_());
      Vec3 anchor = this.getAnchorVec();
      if (anchor == null) {
         anchor = this.m_20182_();
      }

      this.localRotationCenter = desiredWorldCenter.m_82546_(anchor.m_82520_(0.5, 0.5, 0.5));
   }

   protected CompactFlapBlockEntity getFlap() {
      if (this.controllerPos == null) {
         return null;
      } else if (!this.m_9236_().m_46749_(this.controllerPos)) {
         return null;
      } else {
         BlockEntity be = this.m_9236_().m_7702_(this.controllerPos);
         return be instanceof CompactFlapBlockEntity ? (CompactFlapBlockEntity)be : null;
      }
   }

   public float getAngle(float partialTicks) {
      return partialTicks == 1.0F ? (float)this.angle : AngleHelper.angleLerp((double)partialTicks, this.prevAngle, this.angle);
   }

   public float getTilt(float partialTicks) {
      return partialTicks == 1.0F ? (float)this.tilt : AngleHelper.angleLerp((double)partialTicks, this.prevTilt, this.tilt);
   }

   public Vec3 applyRotation(Vec3 localPos, float partialTicks) {
      Vector3d rotateAxis = this.getRotateAxis();
      Vector3d tiltAxis = this.getTiltAxis();
      double radians0 = Math.toRadians((double)MathUtils.angleReset(this.getAngle(partialTicks)));
      double radians1 = Math.toRadians((double)MathUtils.angleReset(this.getTilt(partialTicks)));
      Vec3 center = this.localRotationCenter;
      Vector3d applied = ValkyrienSkies.toJOML(localPos)
         .sub(center.f_82479_, center.f_82480_, center.f_82481_)
         .rotateAxis(radians0, rotateAxis.x(), rotateAxis.y(), rotateAxis.z())
         .rotateAxis(radians1, tiltAxis.x(), tiltAxis.y(), tiltAxis.z())
         .add(center.f_82479_, center.f_82480_, center.f_82481_);
      return ValkyrienSkies.toMinecraft(applied);
   }

   public Vec3 reverseRotation(Vec3 localPos, float partialTicks) {
      Vector3d rotateAxis = this.getRotateAxis();
      Vector3d tiltAxis = this.getTiltAxis();
      double radians0 = -Math.toRadians(MathUtils.angleReset(this.angle));
      double radians1 = -Math.toRadians(MathUtils.angleReset(this.tilt));
      Vec3 center = this.localRotationCenter;
      Vector3d applied = ValkyrienSkies.toJOML(localPos)
         .sub(center.f_82479_, center.f_82480_, center.f_82481_)
         .rotateAxis(radians1, tiltAxis.x(), tiltAxis.y(), tiltAxis.z())
         .rotateAxis(radians0, rotateAxis.x(), rotateAxis.y(), rotateAxis.z())
         .add(center.f_82479_, center.f_82480_, center.f_82481_);
      return ValkyrienSkies.toMinecraft(applied);
   }

   protected StructureTransform makeStructureTransform() {
      BlockPos offset = BlockPos.m_274446_(this.getAnchorVec().m_82520_(0.5, 0.5, 0.5));
      return new StructureTransform(offset, 0.0F, 0.0F, 0.0F);
   }

   public Vector3d getRotZYX() {
      return this.getRotZYX(0.0F);
   }

   public Quaterniond getRot(float partialTick) {
      Vector3d rotateAxis = this.getRotateAxis();
      Vector3d tiltAxis = this.getTiltAxis();
      double radians0 = Math.toRadians((double)MathUtils.angleReset(this.getAngle(partialTick)));
      double radians1 = Math.toRadians((double)MathUtils.angleReset(this.getTilt(partialTick)));
      return new Quaterniond()
         .rotateAxis(radians1, tiltAxis.x(), tiltAxis.y(), tiltAxis.z())
         .rotateAxis(radians0, rotateAxis.x(), rotateAxis.y(), rotateAxis.z());
   }

   public Vector3d getRotZYX(float partialTick) {
      return this.getRot(partialTick).getEulerAnglesZYX(new Vector3d()).mul(Math.toDegrees(1.0));
   }

   protected float getStalledAngle() {
      return (float)this.angle;
   }

   protected void handleStallInformation(double x, double y, double z, float angle) {
      this.m_20343_(x, y, z);
      this.angle = this.prevAngle = (double)angle;
   }

   public ContraptionRotationState getRotationState() {
      ContraptionRotationState crs = new ContraptionRotationState();
      Vector3f xyz = this.getRotZYX().get(new Vector3f());
      crs.xRotation = xyz.x;
      crs.yRotation = xyz.y;
      crs.zRotation = xyz.z;
      return crs;
   }

   public void applyLocalTransforms(PoseStack matrixStack, float partialTicks) {
      ((TransformStack)TransformStack.cast(matrixStack).nudge(this.m_19879_())).centre();
      matrixStack.m_85837_(this.localRotationCenter.f_82479_, this.localRotationCenter.f_82480_, this.localRotationCenter.f_82481_);
      matrixStack.m_252781_(this.getRot(partialTicks).get(new Quaternionf()));
      matrixStack.m_85837_(-this.localRotationCenter.f_82479_, -this.localRotationCenter.f_82480_, -this.localRotationCenter.f_82481_);
      TransformStack.cast(matrixStack).unCentre();
   }

   public void setAngle(float v) {
      this.angle = (double)v;
   }

   public void setTilt(float v) {
      this.tilt = (double)v;
   }

   public void resetRotationForBlockification() {
      this.prevAngle = 0.0;
      this.angle = 0.0;
      this.prevTilt = 0.0;
      this.tilt = 0.0;
   }

   public void setAngleDirection(Direction rotationAxis) {
      this.angleDirection = rotationAxis;
   }

   public void setTiltDirection(Direction rotationAxis) {
      this.tiltDirection = rotationAxis;
   }

   private Vector3d getRotateAxis() {
      return ValkyrienSkies.set(new Vector3d(), this.angleDirection.m_122436_());
   }

   private Vector3d getTiltAxis() {
      return ValkyrienSkies.set(new Vector3d(), this.tiltDirection.m_122436_());
   }

   public Direction getAngleDirection() {
      return this.angleDirection;
   }

   public Direction getTiltDirection() {
      return this.tiltDirection;
   }
}
