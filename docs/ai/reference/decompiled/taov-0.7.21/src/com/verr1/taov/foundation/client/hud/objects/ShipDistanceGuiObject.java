package com.verr1.taov.foundation.client.hud.objects;

import com.mojang.blaze3d.vertex.PoseStack;
import com.verr1.controlcraft.utils.LatchBoolean;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovClient;
import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.foundation.client.api.IProjectionConfig;
import com.verr1.taov.foundation.client.hud.ClientRadarView;
import com.verr1.taov.util.TaovMathUtils;
import java.awt.Color;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Quaternionfc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBd;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public class ShipDistanceGuiObject extends AbstractWorldGuiObject {
   final long id;
   private final Vector3d cachedPosition = new Vector3d(0.0, 0.0, 0.0);
   private final AABBd cachedAABB = new AABBd();
   private double cachedDistance = 0.0;
   private Style textStyle = Style.f_131099_;
   private LatchBoolean active = new LatchBoolean(true, 2);

   public ShipDistanceGuiObject(long id) {
      this.id = id;
   }

   public ShipDistanceGuiObject withStyle(Style style) {
      this.textStyle = style;
      return this;
   }

   @Override
   protected Vector3dc worldPosition() {
      return new Vector3d(this.cachedPosition).setComponent(1, this.yTop());
   }

   @Override
   public IProjectionConfig config() {
      return () -> IProjectionConfig.Strategy.NEGLECT;
   }

   public List<Component> makeComponent(String text) {
      return List.of(Component.m_237113_(text).m_130948_(this.textStyle));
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
      float scale = (float)MathUtils.lerp(MathUtils.clamp(this.cachedDistance / 700.0, 0.0, 1.0), 1.0, 0.3);
      float baseFov = 70.0F;
      float fovScaleFactor = (float)MathUtils.clamp((double)baseFov / fov, 0.5, 3.0);
      float finalScale = scale * fovScaleFactor;
      Font font = Minecraft.m_91087_().f_91062_;
      String text = String.format("▼%.2f m", this.cachedDistance);
      int color = this.textStyle == ClientRadarView.HOSTILE ? Color.RED.getRGB() : Color.GREEN.getRGB();
      int textWidth = font.m_92895_(text);
      PoseStack pose = graphics.m_280168_();
      pose.m_85836_();
      pose.m_252880_((float)screenX, (float)screenY, 0.0F);
      if ((double)finalScale < 0.4) {
         pose.m_85841_(0.5F, 0.5F, 1.0F);
         int textWidth2 = font.m_92895_("^");
         graphics.drawString(font, "^", (float)(-textWidth2) / 2.0F, 0.0F, color, true);
      } else {
         pose.m_85841_(finalScale, finalScale, 1.0F);
         graphics.drawString(font, text, (float)(-textWidth) / 2.0F, 0.0F, color, true);
      }

      pose.m_85849_();
   }

   private ClientShip track() {
      return ClientShipTracker.computeIfAbsent(this.id);
   }

   private double yTop() {
      return this.cachedAABB.maxY + 0.1 * (this.cachedAABB.maxY - this.cachedAABB.minY);
   }

   public static Vector3dc clientPosition() {
      return Optional.ofNullable(Minecraft.m_91087_().f_91074_)
         .map(Entity::m_20182_)
         .<Vector3dc>map(VectorConversionsMCKt::toJOML)
         .orElse(new Vector3d(0.0, 0.0, 0.0));
   }

   @Override
   public void tick() {
      this.active.tick();
      if (this.active()) {
         this.cachedPosition.set(this.track().getTransform().getPositionInWorld());
         this.cachedAABB.set(TaovMathUtils.nonNan(this.track().getRenderAABB()));
         this.cachedDistance = this.cachedPosition.distance(clientPosition());
      }
   }

   public boolean active() {
      return this.active.peek();
   }

   public void activate() {
      this.active.latch();
   }

   @Override
   public boolean isRemoved() {
      return ClientShipTracker.computeIfAbsent(this.id).removed();
   }

   public static void test() {
      ClientShipTracker.vsWorld().getAllShips().forEach(s -> TaovClient.WORLD_OBJECT_HUD.activateObject(s.getId(), new ShipDistanceGuiObject(s.getId()), 1));
   }
}
