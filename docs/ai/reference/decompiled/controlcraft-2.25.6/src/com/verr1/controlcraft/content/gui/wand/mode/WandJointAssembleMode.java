package com.verr1.controlcraft.content.gui.wand.mode;

import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractMultipleSelectionMode;
import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractTripleSelectionMode;
import com.verr1.controlcraft.foundation.api.IWandMode;
import com.verr1.controlcraft.foundation.api.operatable.IBruteConnectable;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.network.packets.GenericServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.type.WandModesType;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import java.awt.Color;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class WandJointAssembleMode extends WandAbstractTripleSelectionMode {
   public static final String ID = "joint_assemble";
   public static WandJointAssembleMode instance;

   @Override
   public IWandMode getInstance() {
      return instance;
   }

   public static void createInstance() {
      instance = new WandJointAssembleMode();
   }

   @Override
   public void onSelection(WandSelection selection) {
      if (this.state == WandAbstractMultipleSelectionMode.State.TO_SELECT_X) {
         BlockEntity be = Minecraft.m_91087_().f_91074_.m_9236_().getExistingBlockEntity(selection.pos());
         if (!(be instanceof IBruteConnectable)) {
            return;
         }
      }

      if (this.state != WandAbstractMultipleSelectionMode.State.TO_SELECT_Y || !selection.pos().equals(this.x.pos())) {
         if (this.state != WandAbstractMultipleSelectionMode.State.TO_SELECT_Z
            || selection.face() != this.y.face() && selection.face() != this.y.face().m_122424_()) {
            super.onSelection(selection);
         }
      }
   }

   @Override
   protected void confirm(WandSelection x, WandSelection y, WandSelection z) {
      BlockPos jointPos = x.pos();
      BlockPos compPos = y.pos();
      Direction compAlign = y.face();
      Direction compForward = z.face();
      Optional.ofNullable(Minecraft.m_91087_().f_91074_)
         .<Level>map(Entity::m_9236_)
         .map(level -> level.m_7702_(jointPos))
         .filter(be -> be instanceof IBruteConnectable)
         .map(IBruteConnectable.class::cast)
         .ifPresent(
            joint -> {
               Direction jointAlign = joint.getAlign();
               Direction jointForward = joint.getForward();
               GenericServerPacket p = new GenericServerPacket.builder(RegisteredPacketType.CONNECT)
                  .withLong(jointPos.m_121878_())
                  .withLong((long)jointAlign.ordinal())
                  .withLong((long)jointForward.ordinal())
                  .withLong(compPos.m_121878_())
                  .withLong((long)compAlign.ordinal())
                  .withLong((long)compForward.ordinal())
                  .withLong((long)compAlign.ordinal())
                  .withLong((long)compForward.m_122424_().ordinal())
                  .build();
               ControlCraftPackets.getChannel().sendToServer(p);
            }
         );
   }

   @Override
   public void tick() {
      Player player = Minecraft.m_91087_().f_91074_;
      if (player != null) {
         if (this.x != WandSelection.NULL) {
            if (Minecraft.m_91087_().f_91074_.m_9236_().getExistingBlockEntity(this.x.pos()) instanceof IBruteConnectable joint) {
               Direction align = joint.getAlign();
               Direction forward = joint.getForward().m_122424_();
               ClientOutliner.drawOutline(this.x.pos(), align, Color.RED.getRGB(), "x1");
               ClientOutliner.drawOutline(this.x.pos(), forward, Color.YELLOW.getRGB(), "x2");
               if (this.y != WandSelection.NULL) {
                  ClientOutliner.drawOutline(this.y.pos(), this.y.face(), Color.RED.getRGB(), "y");
               }

               if (this.z != WandSelection.NULL) {
                  ClientOutliner.drawOutline(this.z.pos(), this.z.face(), Color.YELLOW.getRGB(), "z");
               }
            }
         }
      }
   }

   @Override
   public String tickCallBackInfo() {
      return WandModesType.JOINT.tickCallBackInfo(this.state).getString();
   }

   @Override
   public String getID() {
      return "joint_assemble";
   }
}
