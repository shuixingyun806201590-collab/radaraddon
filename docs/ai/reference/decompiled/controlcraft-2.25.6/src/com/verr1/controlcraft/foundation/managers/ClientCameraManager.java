package com.verr1.controlcraft.foundation.managers;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftClient;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.api.operatable.Executable;
import com.verr1.controlcraft.foundation.camera.CameraClientChunkCacheExtension;
import com.verr1.controlcraft.foundation.executor.executables.ConditionExecutable;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MathUtils;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public class ClientCameraManager {
   private static BlockPos lastSuccessfulLinkCameraPos = null;
   private static BlockPos LinkCameraPos = null;
   private static Vec3 QueryPos = null;
   private static Vec3 latestCameraWorldPos = null;
   private static boolean lastBobViewOption = false;

   public static boolean shouldOverrideMountedCamera() {
      return getLinkedCamera() != null;
   }

   @Nullable
   public static CameraBlockEntity getLinkedCamera() {
      return Optional.ofNullable(LinkCameraPos)
         .flatMap(pos -> Optional.ofNullable(Minecraft.m_91087_().f_91073_).flatMap(level -> Optional.ofNullable(level.m_7702_(pos))))
         .filter(CameraBlockEntity.class::isInstance)
         .map(CameraBlockEntity.class::cast)
         .filter(be -> !be.m_58901_())
         .orElse(null);
   }

   public static boolean isLinked() {
      return LinkCameraPos != null;
   }

   @Nullable
   public static BlockPos getLinkCameraPos() {
      return LinkCameraPos;
   }

   @Nullable
   public static Vec3 getLinkOrQueryCameraWorldPosition() {
      return latestCameraWorldPos == null ? QueryPos : latestCameraWorldPos;
   }

   public static void setQueryPos(Vec3 queryPos) {
      ControlCraft.LOGGER.info("Setting QueryPos: {}", queryPos);
      QueryPos = queryPos;
   }

   public static void linkDirect(BlockPos cameraPos) {
      LinkCameraPos = cameraPos;
      lastSuccessfulLinkCameraPos = cameraPos;
      Optional.ofNullable(getLinkedCamera()).ifPresent(c -> {
         Player player = Minecraft.m_91087_().f_91074_;
         if (player != null) {
            player.m_146926_((float)c.getPitch());
            player.m_146922_((float)c.getYaw());
         }
      });
      lastBobViewOption = (Boolean)Minecraft.m_91087_().f_91066_.m_231830_().m_231551_();
      Minecraft.m_91087_().f_91066_.m_231830_().m_231514_(false);
   }

   public static void linkLast() {
      if (lastSuccessfulLinkCameraPos != null) {
         linkWithAck(lastSuccessfulLinkCameraPos);
      }
   }

   public static void linkWithAck(BlockPos cameraPos) {
      LocalPlayer player = Minecraft.m_91087_().f_91074_;
      if (player != null) {
         BlockBoundServerPacket p = new BlockBoundServerPacket.builder(cameraPos, RegisteredPacketType.EXTEND_1).build();
         ControlCraftPackets.getChannel().sendToServer(p);
         ConditionExecutable task = new ConditionExecutable.builder(() -> linkDirect(cameraPos))
            .withCondition(() -> BlockEntityGetter.getLevelBlockEntityAt(player.f_108545_, cameraPos, CameraBlockEntity.class).isPresent())
            .withExpirationTicks(40)
            .withOrElse(() -> {
               deLink();
               player.m_213846_(Component.m_237113_("Camera Failed To Load"));
            })
            .build();
         ControlCraftClient.CLIENT_EXECUTOR.execute((Executable)task);
      }
   }

   public static void deLink() {
      disconnectServerCamera();
      LinkCameraPos = null;
      QueryPos = null;
      Minecraft.m_91087_().f_91066_.m_231830_().m_231514_(lastBobViewOption);
      Minecraft.m_91087_().f_91066_.m_92157_(CameraType.FIRST_PERSON);
      CameraClientChunkCacheExtension.clear();
      setLatest(null);
   }

   private static void setLatest(Vec3 latest) {
      latestCameraWorldPos = latest;
   }

   public static Vec3 latestCameraWorldPos() {
      return latestCameraWorldPos;
   }

   public static void disconnectServerCamera() {
      if (LinkCameraPos != null) {
         BlockBoundServerPacket p = new BlockBoundServerPacket.builder(LinkCameraPos, RegisteredPacketType.EXTEND_0).build();

         try {
            ControlCraftPackets.getChannel().sendToServer(p);
         } catch (NullPointerException var2) {
         }
      }
   }

   public static void tick() {
      CameraBlockEntity camera = getLinkedCamera();
      if (camera == null && isLinked()) {
         deLink();
      }

      LocalPlayer player = Minecraft.m_91087_().f_91074_;
      if (player != null) {
         if (camera != null && isLinked()) {
            camera.setPitch((double)player.m_5686_(1.0F));
            camera.setYaw((double)MathUtils.angleReset(player.m_5675_(1.0F)));
            camera.syncServer(player.m_7755_().getString());
            setLatest(ValkyrienSkies.toMinecraft(camera.getCameraPosition()));
         }

         if (isLinked()) {
            Minecraft.m_91087_().f_91066_.m_92157_(CameraType.THIRD_PERSON_BACK);
         }

         if (player.f_108618_.f_108572_ && isLinked()) {
            deLink();
         }
      }
   }
}
