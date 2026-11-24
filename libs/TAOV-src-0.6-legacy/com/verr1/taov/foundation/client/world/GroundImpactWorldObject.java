package com.verr1.taov.foundation.client.world;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.ai.numeric.results.ImpactResult;
import com.verr1.taov.foundation.client.api.IWorldRenderObject;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.verr1.taov.util.TaovClientUtils;
import com.verr1.taov.util.TaovMinecraftUtils;
import java.awt.Color;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector4f;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public class GroundImpactWorldObject implements IWorldRenderObject {
   private double trackedYaw = 0.0;
   private double trackedPitch = 0.0;
   private Vector3dc trackedOffset = new Vector3d();
   private double targetY = 0.0;
   private double trackedLength = 2.0;
   private double muzzle = 160.0;
   private double c = 0.0;
   private double g = 0.0;
   private double tht = 0.0;
   private double vss = 0.0;
   private boolean rocket = false;
   private BlockPos trackedPosition = BlockPos.f_121853_;
   private double dropTime = 0.0;
   private Vector3dc impactWorld = new Vector3d();
   private Vector3dc impactShip = new Vector3d();
   private boolean shouldRender = false;

   public BlockPos trackedPosition() {
      return this.trackedPosition;
   }

   public void track(BlockPos trackedPosition) {
      this.trackedPosition = trackedPosition;
   }

   public Optional<ClientShip> ship() {
      return Optional.ofNullable(VSGameUtilsKt.getShipManagingPos(TaovClientUtils.level(), this.trackedPosition))
         .filter(ClientShip.class::isInstance)
         .map(ClientShip.class::cast);
   }

   public static Vector3d toView(double yaw, double pitch) {
      return new Vector3d(Math.cos(pitch) * Math.sin(yaw), Math.sin(pitch), Math.cos(pitch) * Math.cos(yaw));
   }

   public Vector3dc velocity() {
      Vector3dc vel = toView(this.trackedYaw, this.trackedPitch).mul(this.muzzle);
      TaovMod.LOGGER.debug("y: {}, p : {}", this.trackedYaw, this.trackedPitch);
      ClientShip ship = this.ship().orElse(null);
      if (ship == null) {
         return vel;
      } else {
         Vector3dc center = ship.getTransform().getPositionInShip();
         Matrix4dc s2w = ship.getShipToWorld();
         Vector3dc pos = VectorConversionsMCKt.toJOML(Vec3.m_82512_(this.trackedPosition));
         Vector3dc omg = ship.getOmega();
         Vector3dc rel_sc = pos.sub(center, new Vector3d());
         Vector3dc rel_wc = s2w.transformDirection(rel_sc, new Vector3d());
         Vector3dc wv = omg.cross(rel_wc, new Vector3d());
         Vector3dc vv = ship.getVelocity();
         Vector3dc sv = s2w.transformDirection(vel, new Vector3d());
         return new Vector3d(sv).add(vv).add(wv);
      }
   }

   public void setTargetY(double targetY) {
      this.targetY = targetY;
   }

   public Matrix4dc s2w() {
      return this.ship().map(s -> s.getRenderTransform().getShipToWorld()).orElseGet(Matrix4d::new);
   }

   public Matrix4dc w2s() {
      return this.ship().map(s -> s.getRenderTransform().getWorldToShip()).orElseGet(Matrix4d::new);
   }

   public Vector3dc offset() {
      return (Vector3dc)this.cannon().map(ic -> TaovMinecraftUtils.toJOML(ic.taovmod$facing()).mul(ic.taovmod$offset())).orElse(new Vector3d());
   }

   public Vector3dc position() {
      Vector3d p = VectorConversionsMCKt.toJOML(Vec3.m_82512_(this.trackedPosition)).add(this.trackedOffset);
      return (Vector3dc)this.ship()
         .map(ClientShip::getRenderTransform)
         .<Matrix4dc>map(ShipTransform::getShipToWorld)
         .map(t -> t.transformPosition(p, new Vector3d()))
         .orElse(p);
   }

   public ImpactResult computeImpact(Vector3dc p_toss, Vector3dc v_toss) {
      return this.rocket
         ? Ballistics.rocketImpactNumeric(v_toss, p_toss, this.targetY, this.c, this.g, 0.12, (int)this.tht, this.vss)
         : Ballistics.bombImpact(v_toss, p_toss, this.targetY, this.c, this.g);
   }

   public void computeImpact() {
      if (!this.cannon().isEmpty()) {
         Vector3dc v_toss = this.velocity();
         Vector3dc p_toss = this.position();
         ImpactResult res = this.computeImpact(p_toss, v_toss);
         if (Objects.equals(res.status(), "valid")) {
            this.dropTime = Double.isNaN(res.t()) ? 0.0 : res.t();
            this.impactWorld = MathUtils.nonNan(res.impact());
            this.impactShip = this.w2s().transformPosition(this.impactWorld, new Vector3d());
         }
      }
   }

   public void setBallistics(double c, double g, double muzzle, double vss, double tht, boolean rocket) {
      this.c = c;
      this.g = g;
      this.muzzle = muzzle;
      this.vss = vss;
      this.tht = tht;
      this.rocket = rocket;
   }

   public Optional<ICannonAccess> cannon() {
      return BlockEntityGetter.getLevelBlockEntityAt(TaovClientUtils.level(), this.trackedPosition, ICannonAccess.class);
   }

   public void fetchAngles() {
      this.cannon().ifPresent(c -> {
         Direction dir = c.taov$getInitialDirection();
         boolean flag = dir.m_122421_() == AxisDirection.POSITIVE == (dir.m_122434_() == Axis.X);
         double sgn = flag ? 1.0 : -1.0;
         this.trackedYaw = Math.toRadians((double)c.taov$getYaw() * sgn);
         this.trackedPitch = Math.toRadians((double)c.taov$getPitch());
         this.trackedOffset = TaovMinecraftUtils.toJOML(c.taovmod$facing()).mul(c.taovmod$offset());
      });
   }

   @Override
   public boolean isRemoved() {
      return false;
   }

   @Override
   public void tick() {
      this.shouldRender = this.cannon().isPresent();
      this.computeImpact();
      this.fetchAngles();
   }

   public void debugRenderBox() {
      AABB impact = new AABB(-5.0, -5.0, -5.0, 5.0, 5.0, 5.0).m_82383_(VectorConversionsMCKt.toMinecraft(this.impactWorld));
      ClientOutliner.drawOutline(impact, Color.GREEN.getRGB(), "client_impact", 1.0, 1.0);
   }

   protected Vector3dc renderImpact() {
      return this.s2w().transformPosition(this.impactShip, new Vector3d());
   }

   @Override
   public void render(PoseStack ms, MultiBufferSource buffer, Vec3 camera, float pt) {
      if (this.shouldRender) {
         Level level = Minecraft.m_91087_().f_91073_;
         Minecraft mc = Minecraft.m_91087_();
         if (level != null) {
            Vector3dc renderImpact = this.renderImpact();
            ms.m_85836_();
            Vec3 camPos = mc.f_91063_.m_109153_().m_90583_();
            double dx = renderImpact.x() - camPos.f_82479_;
            double dy = renderImpact.y() - camPos.f_82480_;
            double dz = renderImpact.z() - camPos.f_82481_;
            ms.m_85837_(dx, dy, dz);
            long gameTime = level.m_46467_();
            float[] color = new float[]{1.0F, 1.0F, 1.0F};
            BeaconRenderer.m_112184_(ms, buffer, BeaconRenderer.f_112102_, pt, 1.0F, gameTime, 0, 1024, color, 0.2F, 0.25F);
            ms.m_85849_();
         }
      }
   }

   private static void drawBeamQuad2(VertexConsumer buffer, PoseStack poseStack, float y, float scale, float alpha, Vec3 color) {
      Pose pose = poseStack.m_85850_();
      Matrix4f matrix = pose.m_252922_();
      Matrix3f normalMat = pose.m_252943_();
      float r = (float)color.f_82479_;
      float g = (float)color.f_82480_;
      float b = (float)color.f_82481_;
      int light = 15728880;
      float u0 = 0.0F;
      float v0 = 0.0F;
      float u1 = 1.0F;
      float v1 = 1.0F;
      buffer.m_252986_(matrix, -scale, y, -scale)
         .m_85950_(r, g, b, alpha)
         .m_7421_(u0, v1)
         .m_86008_(OverlayTexture.f_118083_)
         .m_85969_(light)
         .m_252939_(normalMat, 0.0F, 1.0F, 0.0F)
         .m_5752_();
      buffer.m_252986_(matrix, -scale, y, scale)
         .m_85950_(r, g, b, alpha)
         .m_7421_(u0, v0)
         .m_86008_(OverlayTexture.f_118083_)
         .m_85969_(light)
         .m_252939_(normalMat, 0.0F, 1.0F, 0.0F)
         .m_5752_();
      buffer.m_252986_(matrix, scale, y, scale)
         .m_85950_(r, g, b, alpha)
         .m_7421_(u1, v0)
         .m_86008_(OverlayTexture.f_118083_)
         .m_85969_(light)
         .m_252939_(normalMat, 0.0F, 1.0F, 0.0F)
         .m_5752_();
      buffer.m_252986_(matrix, scale, y, -scale)
         .m_85950_(r, g, b, alpha)
         .m_7421_(u1, v1)
         .m_86008_(OverlayTexture.f_118083_)
         .m_85969_(light)
         .m_252939_(normalMat, 0.0F, 1.0F, 0.0F)
         .m_5752_();
   }

   private static void drawBeamQuad(VertexConsumer buffer, PoseStack poseStack, float y, float scale, float alpha, Vec3 color) {
      Pose pose = poseStack.m_85850_();
      Vector4f pos0 = new Vector4f(-scale, y, -scale, 1.0F);
      Vector4f pos1 = new Vector4f(-scale, y + 1.0F, -scale, 1.0F);
      Vector4f pos2 = new Vector4f(scale, y + 1.0F, -scale, 1.0F);
      Vector4f pos3 = new Vector4f(scale, y, -scale, 1.0F);
      pos0.mulTranspose(pose.m_252922_());
      pos1.mulTranspose(pose.m_252922_());
      pos2.mulTranspose(pose.m_252922_());
      pos3.mulTranspose(pose.m_252922_());
      float uvV = y / 256.0F;
      buffer.m_5483_((double)pos0.x(), (double)pos0.y(), (double)pos0.z())
         .m_85950_((float)color.f_82479_, (float)color.f_82480_, (float)color.f_82481_, alpha)
         .m_7421_(0.0F, uvV)
         .m_7120_(240, 240)
         .m_5752_();
      buffer.m_5483_((double)pos1.x(), (double)pos1.y(), (double)pos1.z())
         .m_85950_((float)color.f_82479_, (float)color.f_82480_, (float)color.f_82481_, alpha)
         .m_7421_(1.0F, uvV)
         .m_7120_(240, 240)
         .m_5752_();
      buffer.m_5483_((double)pos2.x(), (double)pos2.y(), (double)pos2.z())
         .m_85950_((float)color.f_82479_, (float)color.f_82480_, (float)color.f_82481_, alpha)
         .m_7421_(1.0F, uvV + 0.125F)
         .m_7120_(240, 240)
         .m_5752_();
      buffer.m_5483_((double)pos3.x(), (double)pos3.y(), (double)pos3.z())
         .m_85950_((float)color.f_82479_, (float)color.f_82480_, (float)color.f_82481_, alpha)
         .m_7421_(0.0F, uvV + 0.125F)
         .m_7120_(240, 240)
         .m_5752_();
   }
}
