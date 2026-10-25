package com.verr1.controlcraft.content.gui.wand;

import com.simibubi.create.AllItems;
import com.simibubi.create.AllKeys;
import com.verr1.controlcraft.content.blocks.joints.AbstractJointBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.AbstractMotor;
import com.verr1.controlcraft.content.blocks.motor.DynamicJointMotorBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.DynamicRevoluteMotorBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.KinematicJointMotorBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.KinematicRevoluteMotorBlockEntity;
import com.verr1.controlcraft.content.blocks.slider.DynamicSliderBlockEntity;
import com.verr1.controlcraft.content.blocks.slider.KinematicSliderBlockEntity;
import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.type.WandModesType;
import com.verr1.controlcraft.foundation.type.descriptive.WandGUIModesType;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftItems;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.awt.Color;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.minecraftforge.client.event.InputEvent.MouseScrollingEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickEmpty;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3dc;

@OnlyIn(Dist.CLIENT)
public class WandGUI implements IGuiOverlay {
   private final ModeSelectionScreen selectionScreen;
   public WandModesType currentType = WandModesType.DESTROY;
   private boolean shouldSetModeByLooking = false;
   private boolean isConnecting = false;

   public WandGUI() {
      this.selectionScreen = new ModeSelectionScreen(WandGUIModesType.getAllTypes(), this::setMode);
   }

   public void onMouseScroll(MouseScrollingEvent event) {
      if (Minecraft.m_91087_().f_91080_ == null) {
         if (this.selectionScreen.focused) {
            this.selectionScreen.cycle((int)event.getScrollDelta());
            event.setCanceled(true);
         }
      }
   }

   public void onKeyInput(int key, boolean pressed) {
      if (isClientWandInHand()) {
         if (key == AllKeys.TOOL_MENU.getBoundCode()) {
            if (pressed && !this.selectionScreen.focused) {
               this.selectionScreen.focused = true;
            }

            if (!pressed && this.selectionScreen.focused) {
               this.selectionScreen.focused = false;
               this.selectionScreen.m_7379_();
            }
         }
      }
   }

   public void render(ForgeGui gui, GuiGraphics graphics, float partialTicks, int width, int height) {
      if (!Minecraft.m_91087_().f_91066_.f_92062_) {
         if (isClientWandInHand()) {
            this.selectionScreen.renderPassive(graphics, partialTicks);
         }
      }
   }

   public static boolean isClientWandInHand() {
      return Optional.ofNullable(Minecraft.m_91087_().f_91074_)
         .map(player -> player.m_21205_().m_41720_() == ControlCraftItems.ALL_IN_WAND.get())
         .orElse(false);
   }

   public void setModeByLooking() {
      if (!WandModesType.modeOf(this.currentType).isRunning()) {
         Optional.ofNullable(MinecraftUtils.lookingAt()).ifPresent(blockEntity -> {
            if (this.isConnecting) {
               if (blockEntity instanceof DynamicRevoluteMotorBlockEntity || blockEntity instanceof KinematicRevoluteMotorBlockEntity) {
                  this.currentType = WandModesType.SERVO;
               }

               if (blockEntity instanceof DynamicJointMotorBlockEntity || blockEntity instanceof KinematicJointMotorBlockEntity) {
                  this.currentType = WandModesType.JOINT;
               }

               if (blockEntity instanceof DynamicSliderBlockEntity || blockEntity instanceof KinematicSliderBlockEntity) {
                  this.currentType = WandModesType.SLIDER;
               }

               if (blockEntity instanceof AbstractJointBlockEntity) {
                  this.currentType = WandModesType.HINGE;
               }
            } else {
               this.currentType = WandModesType.DESTROY;
            }

            if (blockEntity instanceof CimulinkBlockEntity) {
               if (this.isConnecting) {
                  this.currentType = WandModesType.LINK;
               } else {
                  this.currentType = WandModesType.DELINK;
               }
            }
         });
      }
   }

   public void renderOffset() {
      if (isClientWandInHand() || isWrenchInHand()) {
         Optional.ofNullable(MinecraftUtils.lookingAt()).filter(AbstractMotor.class::isInstance).map(AbstractMotor.class::cast).ifPresent(motor -> {
            Matrix4dc transform = Optional.ofNullable(motor.getShipOn()).map(s -> s.getTransform().getShipToWorld()).orElse(new Matrix4d());
            Vector3dc offsetCenter = transform.transformPosition(motor.getRotationCenterPosJOML());
            ClientOutliner.drawOutline(ValkyrienSkies.toMinecraft(MathUtils.centerWithRadius(offsetCenter, 0.05)), Color.RED.getRGB(), "portPos", 0.4, 0.0625);
         });
      }
   }

   public void tick() {
      if (isClientWandInHand()) {
         this.selectionScreen.update();
         if (this.shouldSetModeByLooking) {
            this.setModeByLooking();
         }

         WandModesType.modeOf(this.currentType).onTick();
         this.renderOffset();
      }
   }

   public void select(WandSelection selection) {
      WandModesType.modeOf(this.currentType).onSelection(selection);
   }

   public void deselect() {
      WandModesType.modeOf(this.currentType).onDeselect();
   }

   public void flush() {
      WandModesType.modeOf(this.currentType).onClear();
   }

   public void confirm() {
      WandModesType.modeOf(this.currentType).onConfirm();
   }

   public void setMode(WandGUIModesType mode) {
      switch (mode) {
         case DISCONNECT:
            this.currentType = WandModesType.DESTROY;
            break;
         case DISCONNECT_ALL:
            this.currentType = WandModesType.DESTROY_ALL;
            break;
         case COMPILE:
            this.currentType = WandModesType.COMPILE;
      }

      this.shouldSetModeByLooking = mode == WandGUIModesType.CONNECT || mode == WandGUIModesType.DISCONNECT;
      this.isConnecting = mode == WandGUIModesType.CONNECT;
   }

   public void onRightClick(RightClickBlock event) {
      if (event.getLevel().f_46443_) {
         if (event.getHand() == InteractionHand.MAIN_HAND) {
            if (isClientWandInHand()) {
               WandSelection selection = new WandSelection(event.getPos(), event.getFace(), event.getHitVec().m_82450_());
               this.select(selection);
            }
         }
      }
   }

   public void onWandClick(InteractionKeyMappingTriggered event) {
      if (isClientWandInHand()) {
         event.setSwingHand(false);
      }
   }

   public void onRightClickEmpty(boolean shiftDown) {
      if (!shiftDown) {
         this.confirm();
      }

      if (shiftDown) {
         this.flush();
      }
   }

   public void onLeftClickEmpty(LeftClickEmpty event) {
      if (event.getLevel().f_46443_) {
         if (isClientWandInHand()) {
            this.flush();
         }
      }
   }

   public static boolean isWrenchInHand() {
      return Minecraft.m_91087_().f_91074_ == null ? false : Minecraft.m_91087_().f_91074_.m_21205_().m_150930_(AllItems.WRENCH.m_5456_());
   }
}
