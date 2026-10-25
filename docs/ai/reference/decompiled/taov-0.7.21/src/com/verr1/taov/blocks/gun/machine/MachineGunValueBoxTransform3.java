package com.verr1.taov.blocks.gun.machine;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform.Dual;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class MachineGunValueBoxTransform3 extends Dual {
   private static final double FACE_OFFSET = 0.46875;
   private final MachineGunValueBoxTransform3.Slot slot;

   public MachineGunValueBoxTransform3(MachineGunValueBoxTransform3.Slot slot) {
      super(slot.first);
      this.slot = slot;
   }

   public Vec3 getLocalOffset(BlockState state) {
      Vec3 center = new Vec3(0.5, 0.5, 0.5);
      Vec3 face = MachineGunOrientation.frontVector(state).m_82490_(0.46875);
      Vec3 left = MachineGunOrientation.leftVector(state).m_82490_(this.slot.leftShift);
      Vec3 up = MachineGunOrientation.upVector(state).m_82490_(this.slot.upShift);
      return center.m_82549_(face).m_82549_(left).m_82549_(up);
   }

   public void rotate(BlockState state, PoseStack ms) {
      ms.m_252781_(MachineGunOrientation.valueBoxRotation(state));
   }

   public float getScale() {
      return 0.45F;
   }

   public static enum Slot {
      HORIZONTAL(true, -0.26, 0.0),
      VERTICAL(false, 0.0, 0.26);

      final boolean first;
      final double leftShift;
      final double upShift;

      private Slot(boolean first, double leftShift, double upShift) {
         this.first = first;
         this.leftShift = leftShift;
         this.upShift = upShift;
      }
   }
}
