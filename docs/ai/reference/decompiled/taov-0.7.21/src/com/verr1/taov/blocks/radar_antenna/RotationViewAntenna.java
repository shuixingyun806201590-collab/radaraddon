package com.verr1.taov.blocks.radar_antenna;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.radar.IAntenna;
import com.verr1.taov.blocks.radar.IAntennaViewProvider;
import com.verr1.taov.blocks.radar.LazyField;
import net.minecraft.nbt.CompoundTag;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class RotationViewAntenna implements IAntennaViewProvider {
   public static final String ID = "rotation";
   double angle = 0.0;
   LazyField<Double> omega = new LazyField<>(LazyField.DOUBLE_COMP.apply(0.1), SerializeUtils.DOUBLE, 0.0);
   LazyField<Vector3dc> left = new LazyField<>(LazyField.VEC_DIR_COMP.apply(1.0E-4), SerializeUtils.VECTOR3DC, new Vector3d(1.0, 0.0, 0.0));
   LazyField<Vector3dc> up = new LazyField<>(LazyField.VEC_DIR_COMP.apply(1.0E-4), SerializeUtils.VECTOR3DC, new Vector3d(0.0, 1.0, 0.0));

   @Override
   public void updateInternal(IAntenna antenna) {
      if (antenna instanceof AntennaBlockEntity ant) {
         this.angle = ant.angle;
         this.omega.update(ant.rotationSpeed);
         this.left.update(ant.leftLocal());
         this.up.update(ant.frontLocal());
      }
   }

   @Override
   public Vector3dc viewVector() {
      Vector3dc upv = this.up.peek();
      Vector3dc left_v = this.left.peek();
      return left_v.rotateAxis(this.angle, upv.x(), upv.y(), upv.z(), new Vector3d());
   }

   @Override
   public void tick() {
      this.angle = MathUtils.radianReset(this.angle + this.omega.peek() * 0.05);
   }

   @Override
   public boolean changed() {
      return this.omega.isDirty() || this.left.isDirty() || this.up.isDirty();
   }

   @Override
   public void unsetChange() {
      this.omega.unsetDirty();
      this.left.unsetDirty();
      this.up.unsetDirty();
   }

   @Override
   public CompoundTag writeChangesToNetwork() {
      CompoundTag tag = new CompoundTag();
      tag.m_128347_("a", this.angle);
      this.omega.writeToTag("w", tag);
      this.left.writeToTag("l", tag);
      this.up.writeToTag("u", tag);
      return tag;
   }

   @Override
   public void readChangesFromNetwork(CompoundTag tag) {
      this.angle = tag.m_128459_("a");
      this.omega.readFromTag("w", tag);
      this.left.readFromTag("l", tag);
      this.up.readFromTag("u", tag);
   }

   @Override
   public CompoundTag writeAllToNetwork() {
      CompoundTag tag = new CompoundTag();
      tag.m_128347_("a", this.angle);
      this.omega.writeAllToTag("w", tag);
      this.left.writeAllToTag("l", tag);
      this.up.writeAllToTag("u", tag);
      return tag;
   }

   @Override
   public void readAllFromNetwork(CompoundTag nbt) {
      this.readChangesFromNetwork(nbt);
   }

   @Override
   public CompoundTag serializeInternal() {
      return this.writeAllToNetwork();
   }

   public static RotationViewAntenna deserializeInternal(CompoundTag tag) {
      RotationViewAntenna ant = new RotationViewAntenna();
      ant.readAllFromNetwork(tag);
      return ant;
   }

   @Override
   public String type() {
      return "rotation";
   }
}
