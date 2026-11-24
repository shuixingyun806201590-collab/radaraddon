package com.verr1.taov.events;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.simibubi.create.foundation.render.SuperRenderTypeBuffer;
import com.simibubi.create.foundation.utility.AnimationTickHolder;
import com.verr1.taov.TaovClient;
import com.verr1.taov.entities.npcs.TaovBaseNpc;
import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.foundation.client.forbes_aa.ForbesAAGunClientHandler;
import com.verr1.taov.foundation.debug.DebugRenderTaskQueue;
import com.verr1.taov.items.AirHybridPlannerDebugItem;
import com.verr1.taov.items.binder_tool.BinderToolItem;
import com.verr1.taov.items.npc_tool.NPCToolItem;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.AirHybridPlannerDebugLeftClickPacket;
import com.verr1.taov.workers.TimeCache;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource.BufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered;
import net.minecraftforge.client.event.RenderLevelStageEvent.Stage;
import net.minecraftforge.client.event.RenderPlayerEvent.Post;
import net.minecraftforge.client.event.RenderPlayerEvent.Pre;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.joml.Matrix3f;
import org.joml.Matrix4dc;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

@EventBusSubscriber(
   value = {Dist.CLIENT},
   modid = "taov_core"
)
public class TaovClientEvents {
   private static final Map<Player, TaovClientEvents.RiderRotationBackup> FORBES_RIDER_ROTATION_BACKUPS = new IdentityHashMap<>();

   @SubscribeEvent
   public static void onInteractionKey(InteractionKeyMappingTriggered event) {
      if (event.isAttack()) {
         Minecraft minecraft = Minecraft.m_91087_();
         if (minecraft.f_91074_ != null) {
            if (ForbesAAGunClientHandler.isControlling(minecraft.f_91074_)) {
               event.setSwingHand(false);
               event.setCanceled(true);
            } else if (minecraft.f_91074_.m_21205_().m_41720_() instanceof AirHybridPlannerDebugItem) {
               TaovNetworks.CHANNEL.sendToServer(new AirHybridPlannerDebugLeftClickPacket());
               event.setSwingHand(false);
               event.setCanceled(true);
            }
         }
      }
   }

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
         TaovClient.SHIP_BLACKBOARD_VIEW.tick();
         TaovClient.WORLD_RENDERER.tick();
         TaovClient.IMPACT_RENDERER.tick();
         TaovClient.BALLISTIC_COMPASS.tick();
         TaovClient.BLOCK_INFO_DISPLAY.tick();
         TaovClient.SHIP_SCHEMATIC_HANDLER.tick();
         TaovClient.RELOAD_LOADER_OUTLINER.tick();
         TaovClient.MACHINE_GUN_VALUE_BOX_RENDERER.tick();
         ForbesAAGunClientHandler.tick();
         ClientShipTracker.allTick();
      }
   }

   @SubscribeEvent(
      priority = EventPriority.LOWEST
   )
   public static void onRenderPlayerPre(Pre event) {
      Player player = event.getEntity();
      Float yaw = ForbesAAGunClientHandler.riderModelYaw(player, event.getPartialTick());
      if (yaw != null) {
         FORBES_RIDER_ROTATION_BACKUPS.put(
            player,
            new TaovClientEvents.RiderRotationBackup(player.m_146908_(), player.f_19859_, player.f_20883_, player.f_20884_, player.f_20885_, player.f_20886_)
         );
         player.m_146922_(yaw);
         player.f_19859_ = yaw;
         player.f_20883_ = yaw;
         player.f_20884_ = yaw;
         player.f_20885_ = yaw;
         player.f_20886_ = yaw;
      }
   }

   @SubscribeEvent
   public static void onRenderPlayerPost(Post event) {
      Player player = event.getEntity();
      TaovClientEvents.RiderRotationBackup backup = FORBES_RIDER_ROTATION_BACKUPS.remove(player);
      if (backup != null) {
         player.m_146922_(backup.yRot());
         player.f_19859_ = backup.yRotO();
         player.f_20883_ = backup.yBodyRot();
         player.f_20884_ = backup.yBodyRotO();
         player.f_20885_ = backup.yHeadRot();
         player.f_20886_ = backup.yHeadRotO();
      }
   }

   @SubscribeEvent
   public static void onRenderGuiOverlay(net.minecraftforge.client.event.RenderGuiOverlayEvent.Post event) {
   }

   @SubscribeEvent
   public static void onRenderWorld(RenderLevelStageEvent event) {
      if (event.getStage() == Stage.AFTER_PARTICLES) {
         PoseStack ms = event.getPoseStack();
         ms.m_85836_();
         SuperRenderTypeBuffer buffer = SuperRenderTypeBuffer.getInstance();
         float partialTicks = AnimationTickHolder.getPartialTicks();
         Camera mainCamera = Minecraft.m_91087_().f_91063_.m_109153_();
         Vec3 camera = mainCamera.m_90583_();
         TaovClient.SHIP_SCHEMATIC_HANDLER.render(ms, buffer, camera);
         buffer.draw();
         RenderSystem.enableCull();
         ms.m_85849_();
      }
   }

   @SubscribeEvent
   public static void onRenderIcon(RenderLevelStageEvent event) {
      if (event.getStage() == Stage.AFTER_PARTICLES) {
         PoseStack ms = event.getPoseStack();
         ms.m_85836_();
         BufferSource buffer = Minecraft.m_91087_().m_91269_().m_110104_();
         float partialTicks = AnimationTickHolder.getPartialTicks();
         Camera mainCamera = Minecraft.m_91087_().f_91063_.m_109153_();
         renderNpcSelectionIcons(ms, buffer, mainCamera, partialTicks);
         renderBinderSelectionIcons(ms, buffer, mainCamera, partialTicks);
         buffer.m_109911_();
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

   private static void renderNpcSelectionIcons(PoseStack ms, MultiBufferSource buffer, Camera camera, float pt) {
      Minecraft mc = Minecraft.m_91087_();
      if (mc.f_91074_ != null && mc.f_91073_ != null) {
         ItemStack hand = mc.f_91074_.m_21205_();
         if (!(hand.m_41720_() instanceof NPCToolItem)) {
            hand = mc.f_91074_.m_21206_();
         }

         if (hand.m_41720_() instanceof NPCToolItem) {
            List<UUID> selected = new ArrayList<>(NPCToolItem.getUUIDs(hand));
            if (!selected.isEmpty()) {
               Vec3 cam = camera.m_90583_();

               for (Entity entity : mc.f_91073_.m_104735_()) {
                  if (entity instanceof TaovBaseNpc && selected.contains(entity.m_20148_())) {
                     Vec3 pos = entity.m_20318_(pt);
                     double iconY = pos.f_82480_ + (double)entity.m_20206_() + 0.4 + Math.sin((double)System.currentTimeMillis() / 500.0) * 0.12;
                     ms.m_85836_();
                     ms.m_85837_(pos.f_82479_ - cam.f_82479_, iconY - cam.f_82480_, pos.f_82481_ - cam.f_82481_);
                     ms.m_252781_(camera.m_253121_());
                     ms.m_85841_(0.5F, 0.5F, 0.5F);
                     renderIconQuad(ms, buffer, NPCToolItem.SELECTION_ICON);
                     ms.m_85849_();
                  }
               }
            }
         }
      }
   }

   private static void renderBinderSelectionIcons(PoseStack ms, MultiBufferSource buffer, Camera camera, float pt) {
      Minecraft mc = Minecraft.m_91087_();
      if (mc.f_91074_ != null && mc.f_91073_ != null) {
         ItemStack hand = mc.f_91074_.m_21205_();
         if (!(hand.m_41720_() instanceof BinderToolItem)) {
            hand = mc.f_91074_.m_21206_();
         }

         if (hand.m_41720_() instanceof BinderToolItem) {
            List<BlockPos> seats = new ArrayList<>(BinderToolItem.getSeatPos(hand));
            List<BlockPos> cannonMounts = new ArrayList<>(BinderToolItem.getCannonMounts(hand));
            Vec3 cam = camera.m_90583_();

            for (BlockPos pos : seats) {
               renderIconsOnPos(ms, buffer, camera, pt, pos, BinderToolItem.SEAT_ICON, cam);
            }

            for (BlockPos pos : cannonMounts) {
               renderIconsOnPos(ms, buffer, camera, pt, pos, BinderToolItem.MOUNT_ICON, cam);
            }
         }
      }
   }

   private static Vec3 shipSpaceToWorldPos(BlockPos pos) {
      Minecraft mc = Minecraft.m_91087_();
      if (mc.f_91073_ == null) {
         return Vec3.m_82512_(pos);
      } else {
         ClientShip ship = VSGameUtilsKt.getShipObjectManagingPos(mc.f_91073_, pos);
         if (ship == null) {
            return Vec3.m_82512_(pos);
         } else {
            Matrix4dc s2w = ship.getRenderTransform().getShipToWorld();
            Vector3d result = s2w.transformPosition(
               new Vector3d((double)pos.m_123341_() + 0.5, (double)pos.m_123342_() + 0.5, (double)pos.m_123343_() + 0.5), new Vector3d()
            );
            return new Vec3(result.x, result.y, result.z);
         }
      }
   }

   private static void renderIconsOnPos(PoseStack ms, MultiBufferSource buffer, Camera camera, float pt, BlockPos pos, ResourceLocation graph, Vec3 cam) {
      Vec3 worldPos = shipSpaceToWorldPos(pos);
      double iconY = worldPos.f_82480_ + 1.1 + Math.sin((double)System.currentTimeMillis() / 500.0) * 0.12;
      ms.m_85836_();
      ms.m_85837_(worldPos.f_82479_ - cam.f_82479_, iconY - cam.f_82480_, worldPos.f_82481_ - cam.f_82481_);
      ms.m_252781_(camera.m_253121_());
      ms.m_85841_(0.5F, 0.5F, 0.5F);
      renderIconQuad(ms, buffer, graph);
      ms.m_85849_();
   }

   private static void renderIconQuad(PoseStack ms, MultiBufferSource buffer, ResourceLocation texture) {
      VertexConsumer vc = buffer.m_6299_(RenderType.m_110473_(texture));
      Pose pose = ms.m_85850_();
      Matrix4f m = pose.m_252922_();
      Matrix3f n = pose.m_252943_();
      float s = 0.5F;
      vc.m_252986_(m, -s, s, 0.0F)
         .m_6122_(255, 255, 255, 220)
         .m_7421_(0.0F, 0.0F)
         .m_86008_(OverlayTexture.f_118083_)
         .m_85969_(15728880)
         .m_252939_(n, 0.0F, 0.0F, 1.0F)
         .m_5752_();
      vc.m_252986_(m, -s, -s, 0.0F)
         .m_6122_(255, 255, 255, 220)
         .m_7421_(0.0F, 1.0F)
         .m_86008_(OverlayTexture.f_118083_)
         .m_85969_(15728880)
         .m_252939_(n, 0.0F, 0.0F, 1.0F)
         .m_5752_();
      vc.m_252986_(m, s, -s, 0.0F)
         .m_6122_(255, 255, 255, 220)
         .m_7421_(1.0F, 1.0F)
         .m_86008_(OverlayTexture.f_118083_)
         .m_85969_(15728880)
         .m_252939_(n, 0.0F, 0.0F, 1.0F)
         .m_5752_();
      vc.m_252986_(m, s, s, 0.0F)
         .m_6122_(255, 255, 255, 220)
         .m_7421_(1.0F, 0.0F)
         .m_86008_(OverlayTexture.f_118083_)
         .m_85969_(15728880)
         .m_252939_(n, 0.0F, 0.0F, 1.0F)
         .m_5752_();
   }

   private static record RiderRotationBackup(float yRot, float yRotO, float yBodyRot, float yBodyRotO, float yHeadRot, float yHeadRotO) {
   }
}
