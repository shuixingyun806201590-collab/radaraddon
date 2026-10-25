package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.data.ShipHitResult;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.CCUtils;
import com.verr1.controlcraft.utils.MinecraftUtils;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

public class CameraPeripheral extends AbstractAttachedPeripheral<CameraBlockEntity> {
   public CameraPeripheral(CameraBlockEntity target) {
      super(target);
   }

   @Override
   public String getType() {
      return "camera";
   }

   @Override
   public boolean equals(@Nullable IPeripheral iPeripheral) {
      return iPeripheral instanceof CameraPeripheral p ? this.getTarget().m_58899_() == p.getTarget().m_58899_() : false;
   }

   @LuaFunction
   public final Map<String, Double> getAbsViewTransform() {
      return CCUtils.dumpVec4(this.getTarget().getAbsViewTransform());
   }

   @LuaFunction
   public final boolean isBeingUsed() {
      return this.getTarget().isLinkedCamera();
   }

   @LuaFunction
   public final String getDirection() {
      return this.getTarget().getDirection().m_122433_();
   }

   @LuaFunction
   public final Map<String, Double> getCameraPosition() {
      return CCUtils.dumpVec3(this.getTarget().getCameraPosition());
   }

   @LuaFunction
   public final Map<String, Double> getAbsViewForward() {
      return CCUtils.dumpVec3(this.getTarget().getAbsViewForward());
   }

   @LuaFunction
   public final Map<String, Double> getLocViewTransform() {
      return CCUtils.dumpVec4(this.getTarget().getLocViewTransform());
   }

   @LuaFunction
   public final Map<String, Double> getLocViewForward() {
      return CCUtils.dumpVec3(this.getTarget().getLocViewForward());
   }

   @LuaFunction
   public final void outlineToUser(double x, double y, double z, String direction, int color, String slot) {
      this.getTarget().outlineExtraToUser(new Vec3(x, y, z), Direction.valueOf(direction), slot, color);
   }

   @LuaFunction
   public final void forcePitchYaw(double pitch, double yaw) {
      this.getTarget().setPitchYawForceServer(pitch, yaw);
   }

   @LuaFunction(
      mainThread = true
   )
   public final Map<String, Object> clip() {
      BlockHitResult hitResult = this.getTarget().clipBlock(true);
      return hitResult == null ? null : CCUtils.parse(hitResult);
   }

   @LuaFunction(
      mainThread = true
   )
   public final Map<String, Object> clipEntity() {
      EntityHitResult hitResult = this.getTarget().clipEntity(Entity::m_6084_);
      return hitResult == null ? null : CCUtils.parse(hitResult);
   }

   @LuaFunction(
      mainThread = true
   )
   public final Map<String, Object> clipBlock() {
      BlockHitResult hitResult = this.getTarget().clipBlock(true);
      return hitResult == null ? null : CCUtils.parse(hitResult, this.getTarget().m_58904_());
   }

   @LuaFunction(
      mainThread = true
   )
   public final Map<String, Object> clipAllEntity() {
      EntityHitResult hitResult = this.getTarget().clipEntity(e -> true);
      return hitResult == null ? null : CCUtils.parse(hitResult);
   }

   @LuaFunction(
      mainThread = true
   )
   public final Map<String, Object> clipShip() {
      ShipHitResult hitResult = this.getTarget().clipShip();
      return hitResult == null ? null : CCUtils.parse(hitResult);
   }

   @LuaFunction(
      mainThread = true
   )
   public final Map<String, Object> clipPlayer() {
      EntityHitResult hitResult = this.getTarget().clipServerPlayer();
      return hitResult == null ? null : CCUtils.parse(hitResult);
   }

   @LuaFunction(
      mainThread = true
   )
   public final double getClipDistance() {
      return this.getTarget().getClipDistance();
   }

   @LuaFunction
   public final void setPitch(double degree) {
      this.getTarget().setPitch(degree);
   }

   @LuaFunction
   public final void reset() {
      this.getTarget().resetView();
   }

   @LuaFunction
   public final void setClipRange(double range) {
      this.getTarget().setClipRange(range);
   }

   @LuaFunction
   public final void setConeAngle(double angle) {
      this.getTarget().setConeAngle(angle);
   }

   @LuaFunction
   public final void setYaw(double degree) {
      this.getTarget().setYaw(degree);
   }

   @LuaFunction
   public final double getPitch() {
      return this.getTarget().getPitch();
   }

   @LuaFunction
   public final double getYaw() {
      return this.getTarget().getYaw();
   }

   @LuaFunction
   public final double getTransformedPitch() {
      return this.getTarget().getTransformedPitch();
   }

   @LuaFunction
   public final double getTransformedYaw() {
      return this.getTarget().getTransformedYaw();
   }

   @LuaFunction
   public final Map<String, Object> latestShip() {
      ShipHitResult hitResult = this.getTarget().latestShipHitResult;
      return hitResult == null ? null : CCUtils.parse(hitResult);
   }

   @LuaFunction
   public final Map<String, Object> latestPlayer() {
      EntityHitResult hitResult = this.getTarget().latestServerPlayerHitResult;
      return hitResult == null ? null : CCUtils.parse(hitResult);
   }

   @LuaFunction
   public final Map<String, Object> latestEntity() {
      EntityHitResult hitResult = this.getTarget().latestEntityHitResult;
      return hitResult == null ? null : CCUtils.parse(hitResult);
   }

   @LuaFunction
   public final Map<String, Object> latestBlock() {
      BlockHitResult hitResult = this.getTarget().latestBlockHitResult;
      return hitResult == null ? null : CCUtils.parse(hitResult);
   }

   @LuaFunction
   public final void clipNewShip() {
      this.getTarget().clipNewShip();
   }

   @LuaFunction
   public final void clipNewServerPlayer() {
      this.getTarget().clipNewServerPlayer();
   }

   @LuaFunction
   public final void clipNewEntity() {
      this.getTarget().clipNewEntity();
   }

   @LuaFunction
   public final void clipNewEntityInView() {
      this.getTarget().clipNewEntityInView();
   }

   @LuaFunction(
      mainThread = true
   )
   public final void clipNewBlock() {
      this.getTarget().clipNewBlock();
   }

   @LuaFunction(
      mainThread = true
   )
   public final Map<String, Object> raycast(double x_0, double y_0, double z_0, double x_1, double y_1, double z_1) {
      BlockHitResult p = this.getTarget().clipBlock(new Vector3d(x_0, y_0, z_0), new Vector3d(x_1, y_1, z_1));
      return p == null ? null : CCUtils.parse(p);
   }

   @LuaFunction(
      mainThread = true
   )
   public final List<Map<String, Object>> getEntities(double radius) {
      Level level = this.getTarget().m_58904_();
      return level == null
         ? List.of()
         : MinecraftUtils.getLivingEntities(ValkyrienSkies.toMinecraft(this.getTarget().getCameraPosition()), radius, level)
            .stream()
            .map(CCUtils::parse)
            .toList();
   }

   @LuaFunction(
      mainThread = true
   )
   public final List<Map<String, Object>> getMobs(double radius) {
      Level level = this.getTarget().m_58904_();
      return level == null
         ? List.of()
         : MinecraftUtils.getMobs(ValkyrienSkies.toMinecraft(this.getTarget().getCameraPosition()), radius, level).stream().map(CCUtils::parse).toList();
   }
}
