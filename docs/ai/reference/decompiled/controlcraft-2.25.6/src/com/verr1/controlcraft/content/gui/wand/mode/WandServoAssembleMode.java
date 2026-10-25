package com.verr1.controlcraft.content.gui.wand.mode;

import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractDualSelectionMode;
import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractMultipleSelectionMode;
import com.verr1.controlcraft.foundation.api.operatable.IBruteConnectable;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.network.packets.GenericServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.type.WandModesType;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class WandServoAssembleMode extends WandAbstractDualSelectionMode {
   public static final String ID = "servo_assemble";
   public static WandServoAssembleMode instance;

   public static void createInstance() {
      instance = new WandServoAssembleMode();
   }

   public WandServoAssembleMode getInstance() {
      return instance;
   }

   @Override
   public String getID() {
      return "servo_assemble";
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
         super.onSelection(selection);
      }
   }

   @Override
   public void tick() {
      Player player = Minecraft.m_91087_().f_91074_;
      if (player != null) {
         if (this.x != WandSelection.NULL) {
            if (Minecraft.m_91087_().f_91074_.m_9236_().getExistingBlockEntity(this.x.pos()) instanceof IBruteConnectable servo) {
               Direction face = servo.getForward();
               ClientOutliner.drawOutline(this.x.pos(), face, Color.RED.getRGB(), "source");
               if (this.y != WandSelection.NULL) {
                  ClientOutliner.drawOutline(this.y.pos(), this.y.face(), Color.YELLOW.getRGB(), "deploy");
               }
            }
         }
      }
   }

   @Override
   public String tickCallBackInfo() {
      return WandModesType.SERVO.tickCallBackInfo(this.state).getString();
   }

   @Override
   protected void confirm(WandSelection x, WandSelection y) {
      if (x != WandSelection.NULL) {
         if (Minecraft.m_91087_().f_91074_.m_9236_().getExistingBlockEntity(x.pos()) instanceof IBruteConnectable servo) {
            Direction face = servo.getForward();
            GenericServerPacket p = new GenericServerPacket.builder(RegisteredPacketType.CONNECT)
               .withLong(x.pos().m_121878_())
               .withLong((long)servo.getForward().ordinal())
               .withLong((long)servo.getAlign().ordinal())
               .withLong(y.pos().m_121878_())
               .withLong((long)MinecraftUtils.getVerticalDirectionSimple(y.face()).ordinal())
               .withLong((long)y.face().ordinal())
               .withLong((long)y.face().ordinal())
               .withLong((long)MinecraftUtils.getVerticalDirectionSimple(y.face()).ordinal())
               .build();
            ControlCraftPackets.getChannel().sendToServer(p);
         }
      }
   }
}
