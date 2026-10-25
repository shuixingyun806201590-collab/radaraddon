package com.verr1.controlcraft.events;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.render.SuperRenderTypeBuffer;
import com.simibubi.create.foundation.utility.AnimationTickHolder;
import com.verr1.controlcraft.ControlCraftClient;
import com.verr1.controlcraft.foundation.input.ControlChairGamepadManager;
import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import com.verr1.controlcraft.foundation.managers.ClientControlChairManager;
import com.verr1.controlcraft.registry.ControlCraftAllKeyBindings;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.minecraftforge.client.event.InputEvent.Key;
import net.minecraftforge.client.event.InputEvent.MouseScrollingEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent.Stage;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickEmpty;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock;
import net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickEmpty;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

@EventBusSubscriber({Dist.CLIENT})
public class ControlCraftClientEvents {
   @SubscribeEvent
   public static void onTick(ClientTickEvent event) {
      if (event.phase == Phase.START) {
         ControlCraftClient.CLIENT_EXECUTOR.tick();
         ControlCraftClient.CLIENT_LERPED_OUTLINER.tickOutlines();
         ControlCraftClient.CLIENT_CURVE_OUTLINER.tickOutlines();
         ControlCraftClient.CLIENT_WAND_HANDLER.tick();
         ControlChairGamepadManager.poll();
         ClientCameraManager.tick();
         ClientControlChairManager.captureViewFromMainCamera();
      }

      if (event.phase == Phase.END) {
         while (((KeyMapping)ControlCraftAllKeyBindings.LINK_LAST_CAMERA.get()).m_90859_()) {
            ClientCameraManager.linkLast();
         }

         ClientControlChairManager.tick();
      }
   }

   @SubscribeEvent
   public static void onRenderWorld(RenderLevelStageEvent event) {
      if (event.getStage() == Stage.AFTER_PARTICLES) {
         PoseStack ms = event.getPoseStack();
         ms.m_85836_();
         SuperRenderTypeBuffer buffer = SuperRenderTypeBuffer.getInstance();
         float partialTicks = AnimationTickHolder.getPartialTicks();
         Vec3 camera = Minecraft.m_91087_().f_91063_.m_109153_().m_90583_();
         ClientControlChairManager.captureViewFromMainCamera();
         ControlCraftClient.CLIENT_LERPED_OUTLINER.renderOutlines(ms, buffer, camera, partialTicks);
         ControlCraftClient.CLIENT_CURVE_OUTLINER.renderOutlines(ms, buffer, camera, partialTicks);
         buffer.draw();
         RenderSystem.enableCull();
         ms.m_85849_();
      }
   }

   @SubscribeEvent
   public static void onKeyInput(Key event) {
      if (Minecraft.m_91087_().f_91080_ == null) {
         int key = event.getKey();
         boolean pressed = event.getAction() != 0;
         ControlCraftClient.CLIENT_WAND_HANDLER.onKeyInput(key, pressed);
      }
   }

   @SubscribeEvent
   public static void onMouseScrolled(MouseScrollingEvent event) {
      ControlCraftClient.CLIENT_WAND_HANDLER.onMouseScroll(event);
   }

   @SubscribeEvent
   public static void onRightClick(RightClickBlock event) {
      ControlCraftClient.CLIENT_WAND_HANDLER.onRightClick(event);
   }

   @SubscribeEvent
   public static void onInteraction(InteractionKeyMappingTriggered event) {
      ControlCraftClient.CLIENT_WAND_HANDLER.onWandClick(event);
   }

   @SubscribeEvent
   public static void onRightClickEmpty(RightClickEmpty event) {
      ControlCraftClient.CLIENT_WAND_HANDLER.onRightClickEmpty(event.getEntity().m_6144_());
   }

   @SubscribeEvent
   public static void onLeftClickEmpty(LeftClickEmpty event) {
      ControlCraftClient.CLIENT_WAND_HANDLER.onLeftClickEmpty(event);
   }

   @EventBusSubscriber(
      value = {Dist.CLIENT},
      bus = Bus.MOD
   )
   public static class ModeBusEvents {
      @SubscribeEvent
      public static void registerGuiOverlays(RegisterGuiOverlaysEvent event) {
         event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "wand", ControlCraftClient.CLIENT_WAND_HANDLER);
      }
   }
}
