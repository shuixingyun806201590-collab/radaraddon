package com.verr1.taov.events;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.render.SuperRenderTypeBuffer;
import com.simibubi.create.foundation.utility.AnimationTickHolder;
import com.verr1.taov.TaovClient;
import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.foundation.debug.DebugRenderTaskQueue;
import com.verr1.taov.workers.TimeCache;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent.Post;
import net.minecraftforge.client.event.RenderLevelStageEvent.Stage;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(
   value = {Dist.CLIENT},
   modid = "taov_core"
)
public class TaovClientEvents {
   @SubscribeEvent
   public static void onClientTick(ClientTickEvent event) {
      if (event.phase == Phase.END) {
         DebugRenderTaskQueue.flush();
         TimeCache.tick();
         TaovClient.PROJECTILE_TRACKER.tick();
         TaovClient.WORLD_OBJECT_HUD.tick();
         TaovClient.GOGGLE.tick();
         TaovClient.BLOCK_INFO_DISPLAY.tick();
         TaovClient.RADAR_VIEW.tick();
         TaovClient.WORLD_RENDERER.tick();
         TaovClient.IMPACT_RENDERER.tick();
         TaovClient.BALLISTIC_COMPASS.tick();
         TaovClient.BLOCK_INFO_DISPLAY.tick();
         TaovClient.SHIP_SCHEMATIC_HANDLER.tick();
         ClientShipTracker.allTick();
      }
   }

   @SubscribeEvent
   public static void onRenderGuiOverlay(Post event) {
   }

   @SubscribeEvent
   public static void onRenderWorld(RenderLevelStageEvent event) {
      if (event.getStage() == Stage.AFTER_PARTICLES) {
         PoseStack ms = event.getPoseStack();
         ms.m_85836_();
         SuperRenderTypeBuffer buffer = SuperRenderTypeBuffer.getInstance();
         float partialTicks = AnimationTickHolder.getPartialTicks();
         Vec3 camera = Minecraft.m_91087_().f_91063_.m_109153_().m_90583_();
         TaovClient.SHIP_SCHEMATIC_HANDLER.render(ms, buffer, camera);
         buffer.draw();
         RenderSystem.enableCull();
         ms.m_85849_();
      }
   }

   @SubscribeEvent
   public static void onRenderLevel(RenderLevelStageEvent event) {
      if (event.getStage() == Stage.AFTER_TRANSLUCENT_BLOCKS) {
         PoseStack poseStack = event.getPoseStack();
         MultiBufferSource multiBufferSource = SuperRenderTypeBuffer.getInstance();
         float partialTick = event.getPartialTick();
         Camera camera = event.getCamera();
         poseStack.m_85836_();
         TaovClient.WORLD_RENDERER.render(poseStack, multiBufferSource, camera.m_90583_(), partialTick);
         poseStack.m_85849_();
      }
   }
}
