package com.verr1.taov.foundation.client.hud.objects;

import com.mojang.blaze3d.vertex.PoseStack;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.foundation.client.api.IProjectionConfig;
import com.verr1.taov.util.TaovMathUtils;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Quaternionfc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBd;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public class ShipBlackboardGuiObject extends AbstractWorldGuiObject {
   private final long id;
   private final Vector3d cachedPos = new Vector3d();
   private final AABBd cachedAABB = new AABBd();
   private double cachedDistance = 0.0;

   public ShipBlackboardGuiObject(long id) {
      this.id = id;
   }

   @Override
   protected Vector3dc worldPosition() {
      double height = this.cachedAABB.maxY - this.cachedAABB.minY;
      return new Vector3d(this.cachedPos).setComponent(1, this.cachedAABB.maxY + 0.1 * height);
   }

   @Override
   public IProjectionConfig config() {
      return () -> IProjectionConfig.Strategy.NEGLECT;
   }

   @Override
   protected void renderAt(
      int screenX,
      int screenY,
      ForgeGui gui,
      GuiGraphics graphics,
      int screenWidth,
      int screenHeight,
      float partialTick,
      double fov,
      Vector3dc cameraPosition,
      Quaternionfc cameraRotation
   ) {
      ClientShipTracker tracker = ClientShipTracker.get(this.id);
      if (tracker != null && tracker.hasBlackboard()) {
         float distScale = (float)MathUtils.lerp(MathUtils.clamp(this.cachedDistance / 700.0, 0.0, 1.0), 1.0, 0.3);
         float fovScale = (float)MathUtils.clamp(70.0 / fov, 0.5, 3.0);
         float scale = distScale * fovScale;
         if (!(scale < 0.15F)) {
            Font font = Minecraft.m_91087_().f_91062_;
            PoseStack pose = graphics.m_280168_();
            pose.m_85836_();
            pose.m_252880_((float)screenX, (float)screenY, 0.0F);
            pose.m_85841_(scale, scale, 1.0F);
            int nameColor = tracker.bbFriendly ? 3925819 : 16073289;
            int hpColor = tracker.bbFriendly ? -12851397 : -703927;
            Component nameText = Component.m_237110_(
               "gui.taov_core.2slots", new Object[]{tracker.bbElite ? "★ " : "", Component.m_237115_("ship." + tracker.bbNamespace + "." + tracker.bbName)}
            );
            int nameW = font.m_92852_(nameText);
            graphics.m_280614_(font, nameText, -nameW / 2, -32, nameColor, false);
            Component belongs = tracker.belongs;
            int belongsW = font.m_92852_(belongs);
            graphics.m_280614_(font, belongs, -belongsW / 2, -20, 8158591, false);
            int barW = 48;
            int barX = -barW / 2;
            int hpFill = (int)((float)barW * (float)MathUtils.clamp((double)tracker.bbHpRemain, 0.0, 1.0));
            graphics.m_280509_(barX, -11, barX + barW, -8, -13421773);
            graphics.m_280509_(barX, -11, barX + hpFill, -8, hpColor);
            pose.m_85836_();
            pose.m_85841_(0.7F, 0.7F, 1.0F);
            pose.m_85849_();
            pose.m_85849_();
         }
      }
   }

   @Override
   public void tick() {
      ClientShipTracker tracker = ClientShipTracker.computeIfAbsent(this.id);
      this.cachedAABB.set(TaovMathUtils.nonNan(tracker.getRenderAABB()));
      this.cachedPos.set(tracker.getTransform().getPositionInWorld());
      this.cachedDistance = this.cachedPos.distance(clientPosition());
   }

   @Override
   public boolean isRemoved() {
      return ClientShipTracker.computeIfAbsent(this.id).removed();
   }

   private static Vector3dc clientPosition() {
      return (Vector3dc)Optional.ofNullable(Minecraft.m_91087_().f_91074_)
         .<Vec3>map(Entity::m_20182_)
         .map(p -> VectorConversionsMCKt.toJOML(p))
         .orElse(new Vector3d());
   }
}
