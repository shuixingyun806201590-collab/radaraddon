package com.verr1.taov.blocks.gun.machine;

import com.verr1.taov.blocks.FullRotationBlock;
import com.verr1.taov.util.TaovMinecraftUtils;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

public final class MachineGunOrientation {
   private MachineGunOrientation() {
   }

   public static Direction leftDirection(BlockState state) {
      Direction direction = (Direction)state.m_61143_(BlockStateProperties.f_61372_);
      if (!state.m_61138_(FullRotationBlock.AXIS_ALONG_FIRST_COORDINATE)) {
         return TaovMinecraftUtils.left(direction);
      } else {
         boolean alignFirst = (Boolean)state.m_61143_(FullRotationBlock.AXIS_ALONG_FIRST_COORDINATE);
         boolean flipped = state.m_61138_(FullRotationBlock.FLIPPED) && (Boolean)state.m_61143_(FullRotationBlock.FLIPPED);

         Direction left = switch (direction) {
            case SOUTH, NORTH -> alignFirst ? Direction.WEST : Direction.UP;
            case EAST -> alignFirst ? Direction.UP : Direction.SOUTH;
            case WEST -> alignFirst ? Direction.UP : Direction.NORTH;
            case UP, DOWN -> alignFirst ? Direction.WEST : Direction.NORTH;
            default -> throw new IncompatibleClassChangeError();
         };
         return flipped ? left.m_122424_() : left;
      }
   }

   public static Vec3 frontVector(BlockState state) {
      return Vec3.m_82528_(((Direction)state.m_61143_(BlockStateProperties.f_61372_)).m_122436_());
   }

   public static Vec3 leftVector(BlockState state) {
      return Vec3.m_82528_(leftDirection(state).m_122436_());
   }

   public static Vec3 rightVector(BlockState state) {
      Vec3 left = leftVector(state);
      return new Vec3(-left.f_82479_, -left.f_82480_, -left.f_82481_);
   }

   public static Vec3 upVector(BlockState state) {
      return frontVector(state).m_82537_(leftVector(state));
   }

   public static Quaternionf modelRotation(BlockState state) {
      return quaternion(rightVector(state), upVector(state), frontVector(state));
   }

   public static Quaternionf valueBoxRotation(BlockState state) {
      return modelRotation(state);
   }

   private static Quaternionf quaternion(Vec3 right, Vec3 up, Vec3 forward) {
      Matrix3f matrix = new Matrix3f(
         (float)right.f_82479_,
         (float)up.f_82479_,
         (float)forward.f_82479_,
         (float)right.f_82480_,
         (float)up.f_82480_,
         (float)forward.f_82480_,
         (float)right.f_82481_,
         (float)up.f_82481_,
         (float)forward.f_82481_
      );
      return new Quaternionf().setFromNormalized(matrix);
   }
}
