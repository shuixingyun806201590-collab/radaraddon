package com.verr1.taov.foundation.client.hud.objects;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.TaovClient;
import com.verr1.taov.foundation.ai.air.AttackAirAction;
import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.ai.numeric.results.Vector3dcAndDoubleResult;
import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.foundation.client.api.IAimProvider;
import com.verr1.taov.foundation.client.api.ILocalAimProvider;
import com.verr1.taov.foundation.client.api.IProjectionConfig;
import com.verr1.taov.foundation.client.api.IProjector;
import com.verr1.taov.foundation.client.api.IWorldGuiObject;
import com.verr1.taov.foundation.client.api.ProjectionResult;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.util.TaovGUIUtil;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovMinecraftUtils;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniondc;
import org.joml.Quaternionfc;
import org.joml.Vector2dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.Ship;

public class GunCrosshairGuiObject implements IWorldGuiObject {
   private long fireShipId = -1L;
   private double c = 0.0025;
   private double g = -0.01;
   private double muzzle = 180.0;
   private final Vector3d tossOffset = new Vector3d();
   private Direction muzzleDirection = Direction.SOUTH;
   private IAimProvider aim = null;
   private final List<Vector3dc> computedDirections = new CopyOnWriteArrayList<>();
   private boolean active = true;

   public boolean active() {
      return this.active;
   }

   public void setActive(boolean active) {
      this.active = active;
   }

   private IAimProvider fireFrom() {
      if (this.aim == null) {
         this.aim = this.refreshAim();
      }

      return this.aim;
   }

   @NotNull
   private IAimProvider refreshAim() {
      ClientShipTracker ship = ClientShipTracker.computeIfAbsent(this.fireShipId);
      Level world = Minecraft.m_91087_().f_91073_;
      if (this.fireShipId != -1L && world != null) {
         Vector3dc position = ship.getTransform().getPositionInShip().add(this.tossOffset, new Vector3d());
         BlockPos blockPosition = BlockPos.m_274446_(ValkyrienSkies.toMinecraft(position));
         ILocalAimProvider aimer = ILocalAimProvider.cannonMount(world, blockPosition);
         return aimer == null ? IAimProvider.shipWithOffset(this.tossOffset, this.muzzleDirection, ship) : IAimProvider.shipWithAim(aimer, ship);
      } else {
         return IAimProvider.shipWithOffset(this.tossOffset, this.muzzleDirection, ship);
      }
   }

   public void fireFrom(long id) {
      this.fireShipId = id;
   }

   public Direction getLeft() {
      return TaovMinecraftUtils.left(this.muzzleDirection);
   }

   public void setBallistics(double c, double g, double muzzle, Direction muzzleDirection, Vector3dc tossOffset) {
      this.c = c;
      this.g = g;
      this.muzzle = muzzle;
      this.muzzleDirection = muzzleDirection;
      this.tossOffset.set(tossOffset);
   }

   private static Stream<ClientShip> inViewOf(Vector3dc ps, Vector3dc view, float fov, long client) {
      return ClientShipTracker.allShips()
         .stream()
         .filter(ClientShipTracker::isPresent)
         .filter(s -> s.getId() != client)
         .filter(s -> inCone(s.getRenderTransform().getPositionInWorld().sub(ps, new Vector3d()), view, Math.toRadians((double)fov)))
         .map(ClientShip.class::cast);
   }

   private static List<ClientShip> inViewClusterOf(Vector3dc ps, Vector3dc view, float fov, long client) {
      Stream<Long> dominant = TaovClient.CLUSTER_PROXY
         .partition(inViewOf(ps, view, fov, client).<Long>map(Ship::getId).toList())
         .stream()
         .flatMap(ls -> ls.stream().max(Comparator.comparingDouble(GunCrosshairGuiObject::longToAABB)).stream());
      return dominant.map(ClientShipTracker::computeIfAbsent).map(ClientShip.class::cast).toList();
   }

   private static double longToAABB(long id) {
      AABBic aabb = ClientShipTracker.computeIfAbsent(id).getShipAABB();
      return aabb == null ? 0.0 : TaovMathUtils.volume(aabb);
   }

   private static boolean inCone(Vector3dc v0, Vector3dc v1, double angle) {
      return v0.angle(v1) < angle;
   }

   private static Vector3d playerView() {
      Player p = Minecraft.m_91087_().f_91074_;
      return p == null ? new Vector3d() : ValkyrienSkies.toJOML(p.m_20252_(1.0F));
   }

   private void computePoint() {
      IAimProvider ship = this.fireFrom();
      if (ship.isValid()) {
         Quaterniondc s2w = ship.getRotation();
         Vector3dc r = ship.getOffsetLocal();
         Vector3dc vs_wc = ship.getVelocity();
         Vector3dc ws_wc = ship.getAngularVelocity();
         Vector3dc ps_wc = ship.getPosition();
         Vector3dc ps_t = s2w.transform(new Vector3d(r)).add(ps_wc);
         Vector3dc view = s2w.transform(ship.getAimLocal(), new Vector3d());
         long id = ProjectileTracker.info(Minecraft.m_91087_().f_91074_);
         List<ClientShip> viewed = inViewClusterOf(ps_t, view, 40.0F, id);
         ArrayList<Vector3dc> temp = new ArrayList<>();

         for (ClientShip tar : viewed) {
            Vector3dc vt_wc = tar.getVelocity();
            Vector3dc pt_wc = tar.getTransform().getPositionInWorld();
            Vector3dc dir = pt_wc.sub(ps_wc, new Vector3d());
            Vector3dc aim_wc = AttackAirAction.standardAimPredictLM(this.muzzle, pt_wc, ps_wc, vt_wc, vs_wc, ws_wc, dir, s2w, r, this.c, this.g);
            temp.add(aim_wc);
         }

         this.computedDirections.clear();
         this.computedDirections.addAll(temp);
      }
   }

   public List<Vector3d> convertToAbsolute() {
      double radiusInflate = 300.0;
      IAimProvider ship = this.fireFrom();
      Vector3dc r = new Vector3d(this.tossOffset);
      Quaterniondc s2w = ship.getRotation();
      Vector3dc ps_wc = ship.getPosition();
      Vector3dc ps_t = s2w.transform(new Vector3d(r)).add(ps_wc);
      return this.computedDirections.stream().map(v -> new Vector3d(ps_t).fma(300.0, v)).toList();
   }

   @Override
   public void tick() {
      this.aim = this.refreshAim();
      this.computePoint();
   }

   @Override
   public boolean isRemoved() {
      return false;
   }

   @Override
   public IProjectionConfig config() {
      return () -> IProjectionConfig.Strategy.NEGLECT;
   }

   private boolean shouldRender() {
      return this.fireShipId != -1L && this.fireFrom().isValid() && this.active;
   }

   @Override
   public void renderAt(
      IProjector projector,
      ForgeGui gui,
      GuiGraphics graphics,
      int screenWidth,
      int screenHeight,
      float partialTick,
      double fov,
      Vector3dc cameraPosition,
      Quaternionfc cameraRotation
   ) {
      if (this.shouldRender()) {
         List<Vector3d> predicts = this.convertToAbsolute();

         for (int i = 0; i < predicts.size(); i++) {
            Vector3dc p = (Vector3dc)predicts.get(i);
            ProjectionResult res = projector.project(p, this.config());
            if (!res.invalid()) {
               Vector2dc screen = res.value();
               int screenX = (int)screen.x();
               int screenY = (int)screen.y();
               Color color = Color.YELLOW;
               TaovGUIUtil.drawCircle(screenX, screenY, 6, 1, 6, color, graphics);
            }
         }

         Vector3dc r = new Vector3d(this.tossOffset);
         Quaterniondc s2w = this.fireFrom().getRotation();
         Vector3dc ps_wc = this.aim.getPosition();
         Vector3dc ps_t = s2w.transform(new Vector3d(r)).add(ps_wc);
         Vector3dc aimLocal = this.aim.getAimLocal(partialTick);
         Vector3dc aimGlobal = s2w.transform(aimLocal, new Vector3d());
         Vector3dc p = new Vector3d(ps_t).fma(80.0, aimGlobal);
         ProjectionResult res = projector.project(p, this.config());
         if (!res.invalid()) {
            Vector2dc screen = res.value();
            int screenX = (int)screen.x();
            int screenY = (int)screen.y();
            TaovGUIUtil.drawCircle(screenX, screenY, 4, 1, 6, Color.RED, graphics);
         }
      }
   }

   public static double standardAimPredictLM(
      double vb,
      Vector3dc pt_wc,
      Vector3dc ps_wc,
      Vector3dc vt_wc,
      Vector3dc vs_wc,
      Vector3dc ws_wc,
      Vector3dc initial_guess,
      Quaterniondc s2w,
      Vector3dc off_sc,
      double c,
      double g
   ) {
      Vector3dc off_wc = s2w.transform(off_sc, new Vector3d());
      Vector3dc p_b = ps_wc.add(off_wc, new Vector3d());
      Vector3dc v_extra = vs_wc.add(ws_wc.cross(off_wc, new Vector3d()), new Vector3d());
      Vector3dcAndDoubleResult offset_n_t = Ballistics.standardAimPredictLM(v_extra, initial_guess, p_b, pt_wc, vt_wc, vb, c, g, 20, 0.1, 0.1, 1.0E-6);
      return !offset_n_t.status().equals("valid") ? 0.0 : offset_n_t.value();
   }
}
