package com.verr1.controlcraft.foundation.managers;

import com.simibubi.create.CreateClient;
import com.simibubi.create.foundation.outliner.Outline.OutlineParams;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

@OnlyIn(Dist.CLIENT)
public class ClientOutliner {
   public static Vec3 NWD = new Vec3(0.0, 0.0, 0.0);
   public static Vec3 NED = new Vec3(1.0, 0.0, 0.0);
   public static Vec3 SWD = new Vec3(0.0, 0.0, 1.0);
   public static Vec3 SED = new Vec3(1.0, 0.0, 1.0);
   public static Vec3 NWU = new Vec3(0.0, 1.0, 0.0);
   public static Vec3 NEU = new Vec3(1.0, 1.0, 0.0);
   public static Vec3 SWU = new Vec3(0.0, 1.0, 1.0);
   public static Vec3 SEU = new Vec3(1.0, 1.0, 1.0);

   public static ClientOutliner.FaceVec3 getFaceVec3(Vec3 pos, Direction face) {
      return switch (face) {
         case DOWN -> new ClientOutliner.FaceVec3(NWD, NED, SED, SWD).withRelative(pos);
         case UP -> new ClientOutliner.FaceVec3(NWU, NEU, SEU, SWU).withRelative(pos);
         case NORTH -> new ClientOutliner.FaceVec3(NWD, NED, NEU, NWU).withRelative(pos);
         case SOUTH -> new ClientOutliner.FaceVec3(SWD, SED, SEU, SWU).withRelative(pos);
         case WEST -> new ClientOutliner.FaceVec3(NWD, NWU, SWU, SWD).withRelative(pos);
         case EAST -> new ClientOutliner.FaceVec3(NED, SED, SEU, NEU).withRelative(pos);
         default -> throw new IncompatibleClassChangeError();
      };
   }

   public static ClientOutliner.FaceVec3 getFaceVec3(Vec3 pos, Direction face, double scale) {
      return switch (face) {
         case DOWN -> new ClientOutliner.FaceVec3(NWD, NED, SED, SWD).withRelative(pos).scale(scale);
         case UP -> new ClientOutliner.FaceVec3(NWU, NEU, SEU, SWU).withRelative(pos).scale(scale);
         case NORTH -> new ClientOutliner.FaceVec3(NWD, NED, NEU, NWU).withRelative(pos).scale(scale);
         case SOUTH -> new ClientOutliner.FaceVec3(SWD, SED, SEU, SWU).withRelative(pos).scale(scale);
         case WEST -> new ClientOutliner.FaceVec3(NWD, NWU, SWU, SWD).withRelative(pos).scale(scale);
         case EAST -> new ClientOutliner.FaceVec3(NED, SED, SEU, NEU).withRelative(pos).scale(scale);
         default -> throw new IncompatibleClassChangeError();
      };
   }

   @Nullable
   public static OutlineParams drawOutline(BlockPos selection, int color, String slot) {
      Level world = Minecraft.m_91087_().f_91073_;
      if (selection == null) {
         return null;
      } else if (world == null) {
         return null;
      } else {
         BlockState state = world.m_8055_(selection);
         VoxelShape shape = state.m_60808_(world, selection);
         AABB boundingBox = shape.m_83281_() ? new AABB(BlockPos.f_121853_) : shape.m_83215_();
         return CreateClient.OUTLINER.showAABB(slot, boundingBox.m_82338_(selection)).colored(color).lineWidth(0.0625F);
      }
   }

   public static OutlineParams drawOutline(Entity e) {
      return CreateClient.OUTLINER.showAABB(e.m_20148_(), e.m_20191_(), 1);
   }

   public static OutlineParams drawOutline(@NotNull AABB aabb, int color, String slot, double scale, double width) {
      return CreateClient.OUTLINER.showAABB(slot, aabb).colored(color).lineWidth((float)(width * (double)((float)scale) * 2.0));
   }

   public static void drawOutline(BlockPos selection, Direction face, int color, String slot) {
      Level world = Minecraft.m_91087_().f_91073_;
      if (selection != null) {
         if (world != null) {
            ClientOutliner.FaceVec3 faceVec3 = getFaceVec3(
               new Vec3((double)selection.m_123341_(), (double)selection.m_123342_(), (double)selection.m_123343_()), face
            );
            CreateClient.OUTLINER.showLine(slot + "selection_l1", faceVec3.f1, faceVec3.f2).colored(color).lineWidth(0.0625F);
            CreateClient.OUTLINER.showLine(slot + "selection_l2", faceVec3.f2, faceVec3.f3).colored(color).lineWidth(0.0625F);
            CreateClient.OUTLINER.showLine(slot + "selection_l3", faceVec3.f3, faceVec3.f4).colored(color).lineWidth(0.0625F);
            CreateClient.OUTLINER.showLine(slot + "selection_l4", faceVec3.f4, faceVec3.f1).colored(color).lineWidth(0.0625F);
         }
      }
   }

   public static void drawOutline(Vec3 center, Direction face, double scale, int color, String slot) {
      Level world = Minecraft.m_91087_().f_91073_;
      if (center != null) {
         if (world != null) {
            ClientOutliner.FaceVec3 faceVec3 = getFaceVec3(center, face, scale * 0.35);
            CreateClient.OUTLINER.showLine(slot + "selection_l1", faceVec3.f1, faceVec3.f2).colored(color).lineWidth(0.0625F * (float)scale * 2.0F);
            CreateClient.OUTLINER.showLine(slot + "selection_l2", faceVec3.f2, faceVec3.f3).colored(color).lineWidth(0.0625F * (float)scale * 2.0F);
            CreateClient.OUTLINER.showLine(slot + "selection_l3", faceVec3.f3, faceVec3.f4).colored(color).lineWidth(0.0625F * (float)scale * 2.0F);
            CreateClient.OUTLINER.showLine(slot + "selection_l4", faceVec3.f4, faceVec3.f1).colored(color).lineWidth(0.0625F * (float)scale * 2.0F);
         }
      }
   }

   public static record FaceVec3(Vec3 f1, Vec3 f2, Vec3 f3, Vec3 f4) {
      public ClientOutliner.FaceVec3 withRelative(Vec3 pos) {
         Vec3 _f1 = pos.m_82549_(this.f1);
         Vec3 _f2 = pos.m_82549_(this.f2);
         Vec3 _f3 = pos.m_82549_(this.f3);
         Vec3 _f4 = pos.m_82549_(this.f4);
         return new ClientOutliner.FaceVec3(_f1, _f2, _f3, _f4);
      }

      public ClientOutliner.FaceVec3 scale(double ratio) {
         Vec3 center = this.f1.m_82549_(this.f2).m_82549_(this.f3).m_82549_(this.f4).m_82490_(0.25);
         Vec3 _f1 = this.f1.m_82546_(center).m_82490_(ratio).m_82549_(center);
         Vec3 _f2 = this.f2.m_82546_(center).m_82490_(ratio).m_82549_(center);
         Vec3 _f3 = this.f3.m_82546_(center).m_82490_(ratio).m_82549_(center);
         Vec3 _f4 = this.f4.m_82546_(center).m_82490_(ratio).m_82549_(center);
         return new ClientOutliner.FaceVec3(_f1, _f2, _f3, _f4);
      }
   }
}
