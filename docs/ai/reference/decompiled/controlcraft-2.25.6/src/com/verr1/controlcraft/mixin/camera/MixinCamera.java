package com.verr1.controlcraft.mixin.camera;

import com.verr1.controlcraft.mixinducks.ICameraDuck;
import java.util.Optional;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3f;
import org.joml.primitives.AABBi;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.core.impl.game.ships.ShipTransformImpl;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

@Mixin({Camera.class})
public abstract class MixinCamera implements ICameraDuck {
   @Shadow
   private boolean f_90549_;
   @Shadow
   private BlockGetter f_90550_;
   @Shadow
   private Entity f_90551_;
   @Shadow
   @Final
   private Vector3f f_90554_;
   @Shadow
   @Final
   private Vector3f f_90555_;
   @Shadow
   @Final
   private Vector3f f_90556_;
   @Shadow
   private float f_90557_;
   @Shadow
   private float f_90558_;
   @Shadow
   @Final
   private Quaternionf f_90559_;
   @Shadow
   private boolean f_90560_;
   @Shadow
   private float f_90562_;
   @Shadow
   private float f_90563_;
   @Shadow
   private Vec3 f_90552_;

   @Shadow
   protected abstract double m_90566_(double var1);

   @Shadow
   protected abstract void m_90568_(double var1, double var3, double var5);

   @Shadow
   protected abstract void m_90584_(double var1, double var3, double var5);

   @Unique
   @Override
   public void controlCraft$setupWithShipMounted(
      @NotNull BlockGetter level,
      @NotNull Entity renderViewEntity,
      boolean thirdPerson,
      boolean thirdPersonReverse,
      float partialTicks,
      @Nullable ClientShip shipMountedTo,
      @NotNull Vector3dc inShipPlayerPosition,
      boolean transformRotation
   ) {
      ShipTransform renderTransform = Optional.ofNullable(shipMountedTo)
         .<ShipTransform>map(ClientShip::getRenderTransform)
         .orElse(new ShipTransformImpl(new Vector3d(), new Vector3d(), new Quaterniond(), new Vector3d(1.0, 1.0, 1.0)));
      Vector3dc playerBasePos = renderTransform.getShipToWorld().transformPosition(inShipPlayerPosition, new Vector3d());
      this.m_90584_(playerBasePos.x(), playerBasePos.y(), playerBasePos.z());
      this.f_90549_ = true;
      this.f_90550_ = level;
      this.f_90551_ = renderViewEntity;
      this.f_90560_ = thirdPerson;
      if (transformRotation) {
         this.controlCraft$setRotationWithShipTransform(renderViewEntity.m_5675_(partialTicks), renderViewEntity.m_5686_(partialTicks), renderTransform);
      } else {
         this.controlCraft$setRotationWithoutShipTransform(renderViewEntity.m_5675_(partialTicks), renderViewEntity.m_5686_(partialTicks));
      }

      if (thirdPerson && shipMountedTo != null) {
         double targetDistance = this.controlCraft$thirdPersonDistance(shipMountedTo);
         playerBasePos = renderTransform.getShipToWorld().transformPosition(inShipPlayerPosition, new Vector3d());
         this.m_90584_(playerBasePos.x(), playerBasePos.y(), playerBasePos.z());
         double zoom = this.f_90550_ instanceof Level ? this.controlCraft$getVanillaZoom((Level)this.f_90550_, targetDistance) : this.m_90566_(targetDistance);
         double backward = thirdPersonReverse ? zoom : -zoom;
         this.m_90568_(backward, zoom / 3.0, 0.0);
      }
   }

   @Unique
   private double controlCraft$thirdPersonDistance(@NotNull ClientShip shipMountedTo) {
      AABBi boundingBox = (AABBi)Optional.ofNullable((AABBi)shipMountedTo.getShipVoxelAABB()).orElse(new AABBi());
      double distance = (double)(boundingBox.lengthX() + boundingBox.lengthY() + boundingBox.lengthZ()) / 3.0 * 1.5;
      return Math.max(distance, 4.0);
   }

   @Unique
   private double controlCraft$getVanillaZoom(Level level, double maxZoom) {
      for (int i = 0; i < 8; i++) {
         float f = (float)((i & 1) * 2 - 1);
         float g = (float)((i >> 1 & 1) * 2 - 1);
         float h = (float)((i >> 2 & 1) * 2 - 1);
         f *= 0.1F;
         g *= 0.1F;
         h *= 0.1F;
         Vec3 vec3 = this.f_90552_.m_82520_((double)f, (double)g, (double)h);
         Vec3 vec32 = new Vec3(
            this.f_90552_.f_82479_ - (double)this.f_90554_.x() * maxZoom + (double)f + (double)h,
            this.f_90552_.f_82480_ - (double)this.f_90554_.y() * maxZoom + (double)g,
            this.f_90552_.f_82481_ - (double)this.f_90554_.z() * maxZoom + (double)h
         );
         HitResult hitResult = RaycastUtilsKt.vanillaClip(level, new ClipContext(vec3, vec32, Block.VISUAL, Fluid.NONE, this.f_90551_));
         if (hitResult.m_6662_() != Type.MISS) {
            double e = hitResult.m_82450_().m_82554_(this.f_90552_);
            if (e < maxZoom) {
               maxZoom = e;
            }
         }
      }

      return maxZoom;
   }

   @Unique
   public void controlCraft$setRotationWithShipTransform(float yaw, float pitch, ShipTransform renderTransform) {
      Quaterniondc originalRotation = new Quaterniond().rotateY(Math.toRadians((double)(-yaw))).rotateX(Math.toRadians((double)pitch)).normalize();
      Quaterniondc newRotation = renderTransform.getShipToWorldRotation().mul(originalRotation, new Quaterniond());
      this.f_90557_ = pitch;
      this.f_90558_ = yaw;
      this.f_90559_.set(newRotation);
      this.f_90554_.set(0.0F, 0.0F, 1.0F);
      this.f_90559_.transform(this.f_90554_);
      this.f_90555_.set(0.0F, 1.0F, 0.0F);
      this.f_90559_.transform(this.f_90555_);
      this.f_90556_.set(1.0F, 0.0F, 0.0F);
      this.f_90559_.transform(this.f_90556_);
   }

   @Unique
   public void controlCraft$setRotationWithoutShipTransform(float yaw, float pitch) {
      Quaterniondc originalRotation = new Quaterniond().rotateY(Math.toRadians((double)(-yaw))).rotateX(Math.toRadians((double)pitch)).normalize();
      this.f_90557_ = pitch;
      this.f_90558_ = yaw;
      this.f_90559_.set(originalRotation);
      this.f_90554_.set(0.0F, 0.0F, 1.0F);
      this.f_90559_.transform(this.f_90554_);
      this.f_90555_.set(0.0F, 1.0F, 0.0F);
      this.f_90559_.transform(this.f_90555_);
      this.f_90556_.set(1.0F, 0.0F, 0.0F);
      this.f_90559_.transform(this.f_90556_);
   }

   @Unique
   @Override
   public void controlCraft$setDetached(boolean detached) {
      this.f_90560_ = detached;
   }
}
