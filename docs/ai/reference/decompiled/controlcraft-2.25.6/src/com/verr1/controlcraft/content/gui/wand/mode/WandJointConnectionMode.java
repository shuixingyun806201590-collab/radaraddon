package com.verr1.controlcraft.content.gui.wand.mode;

import com.jozufozu.flywheel.util.Color;
import com.verr1.controlcraft.content.blocks.joints.RevoluteJointBlockEntity;
import com.verr1.controlcraft.content.gui.wand.WandGUI;
import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractDualSelectionMode;
import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractMultipleSelectionMode;
import com.verr1.controlcraft.foundation.api.operatable.IBruteConnectable;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.network.packets.GenericServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MinecraftUtils;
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
public class WandJointConnectionMode extends WandAbstractDualSelectionMode {
   public static final String ID = "hinge_connection";
   public static WandJointConnectionMode instance;

   public static void createInstance() {
      instance = new WandJointConnectionMode();
   }

   public WandJointConnectionMode getInstance() {
      return instance;
   }

   private WandJointConnectionMode() {
   }

   @Override
   public String getID() {
      return "hinge_connection";
   }

   @Override
   public String tickCallBackInfo() {
      if (this.state == WandAbstractMultipleSelectionMode.State.TO_SELECT_X) {
         return "please select Hinge X";
      } else if (this.state == WandAbstractMultipleSelectionMode.State.TO_SELECT_Y) {
         return "please select Hinge Y";
      } else {
         return this.state == WandAbstractMultipleSelectionMode.State.TO_CONFIRM ? "right click to confirm assembly" : "";
      }
   }

   private RevoluteJointBlockEntity EntityOrNull(WandSelection selection) {
      if (!this.isValid(selection)) {
         return null;
      } else {
         BlockEntity be = Minecraft.m_91087_().f_91074_.m_9236_().getExistingBlockEntity(selection.pos());
         return be instanceof RevoluteJointBlockEntity ? (RevoluteJointBlockEntity)be : null;
      }
   }

   @Override
   public void tick() {
      Player player = Minecraft.m_91087_().f_91074_;
      if (player != null) {
         if (WandGUI.isClientWandInHand() || WandGUI.isWrenchInHand()) {
            if (MinecraftUtils.lookingAt() instanceof RevoluteJointBlockEntity rvl) {
               ClientOutliner.drawOutline(rvl.m_58899_(), rvl.getJointDirection(), Color.RED.getRGB(), "rvl_joint_dir");
            }

            super.tick();
         }
      }
   }

   @Override
   protected void confirm(WandSelection x, WandSelection y) {
      BlockPos jointPos = x.pos();
      BlockPos compPos = y.pos();
      Optional.ofNullable(Minecraft.m_91087_().f_91074_)
         .<Level>map(Entity::m_9236_)
         .map(level -> level.m_7702_(jointPos))
         .filter(be -> be instanceof IBruteConnectable)
         .map(IBruteConnectable.class::cast)
         .ifPresent(
            joint -> {
               GenericServerPacket p = new GenericServerPacket.builder(RegisteredPacketType.BRUTE_CONNECT)
                  .withLong(jointPos.m_121878_())
                  .withLong((long)Direction.UP.ordinal())
                  .withLong((long)MinecraftUtils.getVerticalDirectionSimple(Direction.UP).ordinal())
                  .withLong(compPos.m_121878_())
                  .withLong((long)Direction.UP.ordinal())
                  .withLong((long)MinecraftUtils.getVerticalDirectionSimple(Direction.UP).ordinal())
                  .build();
               ControlCraftPackets.getChannel().sendToServer(p);
            }
         );
   }
}
