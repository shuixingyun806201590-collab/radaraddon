/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Camera
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.level.BlockGetter
 *  net.minecraft.world.level.ClipContext
 *  net.minecraft.world.level.ClipContext$Block
 *  net.minecraft.world.level.ClipContext$Fluid
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.phys.BlockHitResult
 *  net.minecraft.world.phys.HitResult$Type
 *  net.minecraft.world.phys.Vec3
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Quaternionf
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.joml.Vector3f
 *  org.joml.primitives.AABBi
 *  org.spongepowered.asm.mixin.Final
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Shadow
 *  org.spongepowered.asm.mixin.Unique
 *  org.valkyrienskies.core.api.ships.ClientShip
 *  org.valkyrienskies.core.api.ships.properties.ShipTransform
 *  org.valkyrienskies.core.impl.game.ships.ShipTransformImpl
 *  org.valkyrienskies.mod.common.world.RaycastUtilsKt
 */
package com.verr1.controlcraft.mixin.camera;

import com.verr1.controlcraft.mixinducks.ICameraDuck;
import java.util.Optional;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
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

@Mixin(value={Camera.class})
public abstract class MixinCamera
implements ICameraDuck {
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

    @Override
    @Unique
    public void controlCraft$setupWithShipMounted(@NotNull BlockGetter level, @NotNull Entity renderViewEntity, boolean thirdPerson, boolean thirdPersonReverse, float partialTicks, @Nullable ClientShip shipMountedTo, @NotNull Vector3dc inShipPlayerPosition, boolean transformRotation) {
        ShipTransform renderTransform = Optional.ofNullable(shipMountedTo).map(ClientShip::getRenderTransform).orElse((ShipTransform)new ShipTransformImpl((Vector3dc)new Vector3d(), (Vector3dc)new Vector3d(), (Quaterniondc)new Quaterniond(), (Vector3dc)new Vector3d(1.0, 1.0, 1.0)));
        Vector3d playerBasePos = renderTransform.getShipToWorld().transformPosition(inShipPlayerPosition, new Vector3d());
        this.m_90584_(playerBasePos.x(), playerBasePos.y(), playerBasePos.z());
        this.f_90549_ = true;
        this.f_90550_ = level;
        this.f_90551_ = renderViewEntity;
        this.f_90560_ = thirdPerson;
        if (transformRotation) {
            this.controlCraft$setRotationWithShipTransform(renderViewEntity.m_5675_(partialTicks), renderViewEntity.m_5686_(partialTicks), renderTransform);
        } else {
            this.controlCraft$setRotationWithoutShipTransform(renderViewEntity.m_5675_(partialTicks), renderViewEntity.m_5686_(partialTicks));
            if (thirdPerson && shipMountedTo != null) {
                AABBi boundingBox = Optional.ofNullable((AABBi)shipMountedTo.getShipVoxelAABB()).orElse(new AABBi());
                double dist = (double)(boundingBox.lengthX() + boundingBox.lengthY() + boundingBox.lengthZ()) / 3.0 * 1.5;
                dist = dist > 4.0 ? dist : 4.0;
                playerBasePos = renderTransform.getShipToWorld().transformPosition(inShipPlayerPosition, new Vector3d());
                this.m_90584_(playerBasePos.x(), playerBasePos.y(), playerBasePos.z());
                if (this.f_90550_ instanceof Level) {
                    double zom = this.controlCraft$getMaxZoomIgnoringMountedShip((Level)this.f_90550_, 4.0 * (dist / 4.0), shipMountedTo);
                    this.m_90568_(-zom, zom / 3.0, 0.0);
                } else {
                    this.m_90568_(-this.m_90566_(4.0 * (dist / 4.0)), 0.0, 0.0);
                }
            }
        }
    }

    @Unique
    private double controlCraft$getMaxZoomIgnoringMountedShip(Level level, double maxZoom, @NotNull ClientShip toIgnore) {
        for (int i = 0; i < 8; ++i) {
            double e;
            Vec3 vec32;
            BlockHitResult hitResult;
            float f = (i & 1) * 2 - 1;
            float g = (i >> 1 & 1) * 2 - 1;
            float h = (i >> 2 & 1) * 2 - 1;
            Vec3 vec3 = this.f_90552_.m_82520_((double)(f *= 0.1f), (double)(g *= 0.1f), (double)(h *= 0.1f));
            if ((hitResult = RaycastUtilsKt.vanillaClip((BlockGetter)level, (ClipContext)new ClipContext(vec3, vec32 = new Vec3(this.f_90552_.f_82479_ - (double)this.f_90554_.x() * maxZoom + (double)f + (double)h, this.f_90552_.f_82480_ - (double)this.f_90554_.y() * maxZoom + (double)g, this.f_90552_.f_82481_ - (double)this.f_90554_.z() * maxZoom + (double)h), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, this.f_90551_))).m_6662_() == HitResult.Type.MISS || !((e = hitResult.m_82450_().m_82554_(this.f_90552_)) < maxZoom)) continue;
            maxZoom = e;
        }
        return maxZoom;
    }

    @Unique
    public void controlCraft$setRotationWithShipTransform(float yaw, float pitch, ShipTransform renderTransform) {
        Quaterniond originalRotation = new Quaterniond().rotateY(Math.toRadians(-yaw)).rotateX(Math.toRadians(pitch)).normalize();
        Quaterniond newRotation = renderTransform.getShipToWorldRotation().mul((Quaterniondc)originalRotation, new Quaterniond());
        this.f_90557_ = pitch;
        this.f_90558_ = yaw;
        this.f_90559_.set((Quaterniondc)newRotation);
        this.f_90554_.set(0.0f, 0.0f, 1.0f);
        this.f_90559_.transform(this.f_90554_);
        this.f_90555_.set(0.0f, 1.0f, 0.0f);
        this.f_90559_.transform(this.f_90555_);
        this.f_90556_.set(1.0f, 0.0f, 0.0f);
        this.f_90559_.transform(this.f_90556_);
    }

    @Unique
    public void controlCraft$setRotationWithoutShipTransform(float yaw, float pitch) {
        Quaterniond originalRotation = new Quaterniond().rotateY(Math.toRadians(-yaw)).rotateX(Math.toRadians(pitch)).normalize();
        this.f_90557_ = pitch;
        this.f_90558_ = yaw;
        this.f_90559_.set((Quaterniondc)originalRotation);
        this.f_90554_.set(0.0f, 0.0f, 1.0f);
        this.f_90559_.transform(this.f_90554_);
        this.f_90555_.set(0.0f, 1.0f, 0.0f);
        this.f_90559_.transform(this.f_90555_);
        this.f_90556_.set(1.0f, 0.0f, 0.0f);
        this.f_90559_.transform(this.f_90556_);
    }

    @Override
    @Unique
    public void controlCraft$setDetached(boolean detached) {
        this.f_90560_ = detached;
    }
}

