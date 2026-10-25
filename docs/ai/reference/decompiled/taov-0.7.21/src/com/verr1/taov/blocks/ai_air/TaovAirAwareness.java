package com.verr1.taov.blocks.ai_air;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.ai_air_weapon.AIWeaponBlockEntity;
import com.verr1.taov.blocks.ai_air_weapon.MetricPolicy;
import com.verr1.taov.blocks.ai_air_weapon.TriggerPolicy;
import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.foundation.ai.air.pivots.CollideContext3d;
import com.verr1.taov.foundation.ai.collision.CollisionAvoidance;
import com.verr1.taov.foundation.ai.collision.CollisionObject;
import com.verr1.taov.foundation.ai.collision.CollisionTTC;
import com.verr1.taov.foundation.ai.context.IWorldContext;
import com.verr1.taov.foundation.ai.context.air.IAIClock;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.context.air.IAirTargeter;
import com.verr1.taov.foundation.ai.context.weapon.IAIWeapon;
import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.ai.numeric.results.Result;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.valkyrienskies.controls.AIControlUtils;
import com.verr1.taov.util.VariableTicker;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

public class TaovAirAwareness implements IAirAwareness {
   public static boolean AVOID_PROJECTILES = false;
   private static volatile boolean ONNX_DISABLED = true;
   private final AIAirBlockEntity delegate;
   private final TaovAirTargeter targeter;
   private final AIClock clock = new AIClock();
   private final VariableTicker viewObstacleWorker = new VariableTicker(this::scheduleSee);
   private double maxObstacleDistance = 100.0;
   private double cachedObstacleDistance = 100.0;

   public TaovAirAwareness(AIAirBlockEntity delegate) {
      this.delegate = delegate;
      this.targeter = new TaovAirTargeter(delegate);
   }

   public void tick() {
      this.targeter.tick();
   }

   public void scheduleSee(VariableTicker.TickCallback callback) {
      this.cachedObstacleDistance = this.seeObstacle(this.maxObstacleDistance());
      callback.setCooldownTicks(this.cachedObstacleDistance > this.maxObstacleDistance * 0.95 ? 10 : 0);
   }

   protected List<CollisionObject> getCollisionShipInBound(double radius) {
      Vector3dc ps_wc = this.currentPosition();
      long id = this.delegate.getShipOrGroundID();
      return AIServer.MANAGER
         .getAllShips()
         .stream()
         .filter(s -> s.getId() != id)
         .filter(s -> s.getTransform().getPositionInWorld().distance(ps_wc) < radius)
         .flatMap(s -> CollisionObject.ofSplit(s).stream())
         .toList();
   }

   protected List<CollisionObject> getCollisionProjectileInBound(double radius) {
      Vector3dc ps_wc = this.currentPosition();
      AABB space = AABB.m_165882_(VectorConversionsMCKt.toMinecraft(ps_wc), radius, radius, radius);
      return this.delegate
         .level()
         .m_142425_(EntityTypeTest.m_156916_(Entity.class), space, e -> e instanceof Projectile || e instanceof AbstractContraptionEntity)
         .stream()
         .filter(s -> !(s instanceof AbstractAutocannonProjectile))
         .map(CollisionObject::ofEntity)
         .toList();
   }

   protected CollisionObject intendedCollisionObject(Vector3dc intended) {
      LoadedServerShip ship = this.delegate.getLoadedServerShip();
      Vector3dc intendedVelocity = MathUtils.safeNormalize(intended, this.currentFront()).mul(this.currentVelocity().length());
      return ship == null ? CollisionObject.EMPTY : CollisionObject.ofIntendedVelocity(intendedVelocity, ship);
   }

   protected List<CollisionObject> avoidanceTarget(Vector3dc intended) {
      CollisionObject co = this.intendedCollisionObject(intended);
      if (co == CollisionObject.EMPTY) {
         return List.of();
      } else {
         List<CollisionObject> avoid0 = CollisionTTC.selectKMostUrgentTarget(co, this.getCollisionShipInBound(200.0), 1);
         return avoid0.isEmpty() && AVOID_PROJECTILES ? CollisionTTC.selectKMostUrgentTarget(co, this.getCollisionProjectileInBound(200.0), 1) : avoid0;
      }
   }

   protected List<CollisionObject> environmentTargets(Vector3dc v_intended) {
      Vector3dc start = this.currentPosition();
      double checkDistance = 100.0;
      new ArrayList();
      Vector3dc up = this.delegate.up();
      Vector3dc front = this.currentFront();
      int db_index = 0;
      CollisionObject min_co = null;
      double min_d = Double.MAX_VALUE;

      for (Double a : sampleDetectionAngles()) {
         for (Double b : sampleRoundAngles()) {
            Vector3dc dir_wc = new Vector3d(front)
               .rotateAxis(Math.toRadians(a), up.x(), up.y(), up.z())
               .rotateAxis(Math.toRadians(b), front.x(), front.y(), front.z());
            Vector3dc end = start.fma(checkDistance, dir_wc, new Vector3d());
            double d = CollideContext3d.collideDistance(this.cachedWorld(), start, end, 3);
            Vector3dc center = start.fma(d, dir_wc, new Vector3d());
            if (d < checkDistance - 1.0 && d < min_d) {
               min_d = d;
               min_co = CollisionObject.ofFixed(center, 5.0);
            }
         }
      }

      return min_co == null ? List.of() : List.of(min_co);
   }

   protected static List<Double> sampleDetectionAngles() {
      return List.of(-20.0, 5.0, -5.0, 20.0);
   }

   protected static List<Double> sampleRoundAngles() {
      return List.of(0.0, 45.0, 90.0, 135.0, 180.0);
   }

   public Vector3d computeAvoidance(Vector3dc ps, Vector3dc vs, Vector3dc vi, double r, List<CollisionObject> obstacles) {
      Result<Vector3dc> res = CollisionAvoidance.avoid(ps, vs, vi, r, obstacles);
      return !res.valid() ? new Vector3d(vi) : res.value().normalize(new Vector3d());
   }

   public Vector3dc computeCollisionAvoidanceV1(Vector3dc v_intended) {
      IAirParamsContext params = this.params().orElse(null);
      if (params == null) {
         return new Vector3d();
      } else {
         Vector3dc p_wc = this.currentPosition();
         Vector3dc v_wc = this.currentVelocity();
         Vector3dc w_wc = this.currentAngularVelocity();
         Vector3dc h_wc = this.currentFront();
         Quaterniondc s2w = this.currentQuaternion();
         double height = this.currentHeight();
         double h = p_wc.y() - height;
         Vector3dc v_blended = new Vector3d(v_wc).lerp(v_intended, 0.7);
         CollisionObject se = this.intendedCollisionObject(v_intended);
         double rm = 10.0;
         double Rs = se.radius();
         double Rg = Math.max(Rs, v_wc.length() * 0.5);
         List<CollisionObject> avoid = this.avoidanceTarget(v_blended);

         for (int i = 0; i < avoid.size(); i++) {
            CollisionObject co = avoid.get(i);
            double Rt = co.radius();
            TaovDebugUtils.safeRenderBox(co.position(), Rt, this.hashToken(3 + 1117 * i), Color.RED, 2);
         }

         Vector3dc avoidance_obs = this.computeAvoidance(se.position(), v_wc, v_intended, se.radius(), avoid);
         this.renderDirection(avoidance_obs, avoidance_obs.length() * 12.0, 3.0, 8, Color.MAGENTA.darker());
         return avoidance_obs;
      }
   }

   public Vector3dc computeCollisionAvoidanceV0(Vector3dc v_intended) {
      IAirParamsContext params = this.params().orElse(null);
      if (params == null) {
         return new Vector3d();
      } else {
         Vector3dc p_wc = this.currentPosition();
         Vector3dc v_wc = this.currentVelocity();
         Vector3dc w_wc = this.currentAngularVelocity();
         Vector3dc h_wc = this.currentFront();
         Quaterniondc s2w = this.currentQuaternion();
         double height = this.currentHeight();
         double h = p_wc.y() - height;
         Vector3dc v_blended = new Vector3d(v_wc).lerp(v_intended, 0.7);
         CollisionObject se = this.intendedCollisionObject(v_intended);
         double rm = 30.0;
         double Rs = se.radius();
         double Rg = Math.max(Rs, v_wc.length() * 0.5);
         int db_index = 0;
         List<CollisionObject> obs = this.avoidanceTarget(v_blended);
         Vector3d avoidance_obs = new Vector3d();

         for (CollisionObject co : obs) {
            double Rt = co.radius();
            Vector3dc p_r = co.position().sub(p_wc, new Vector3d());
            TaovDebugUtils.safeRenderBox(co.position(), Rt, this.hashToken(++db_index + 3), Color.RED, 2);
            Vector3dc v = computeAvoidance(co.velocity(), v_wc, v_wc, p_r, Rs, Rt, 30.0, 1.5, "obs");
            avoidance_obs.add(v.div((double)obs.size(), new Vector3d()));
         }

         List<CollisionObject> env = this.environmentTargets(v_blended);
         Vector3d avoidance_env = new Vector3d();

         for (CollisionObject co : env) {
            double Rt = co.radius();
            Vector3dc p_r = co.position().sub(p_wc, new Vector3d());
            TaovDebugUtils.safeRenderBox(co.position(), Rt, this.hashToken(++db_index + 3), Color.YELLOW, 2);
            Vector3dc v = computeAvoidance(co.velocity(), v_wc, v_wc, p_r, Rs, Rt, 10.0, 1.0, "env");
            avoidance_env.add(v.div((double)env.size(), new Vector3d()));
         }

         double tht = MathUtils.clamp(Math.abs(tangent(v_wc)), 0.001, 1.0E8);
         double dxz = h / tht;
         Vector3dc v_xz_dir = Ballistics.lengthXZ(v_wc) < 1.0E-5 ? new Vector3d(0.0, 0.0, 1.0) : xzDir(v_wc);
         Vector3dc p_g_wc = new Vector3d(p_wc).setComponent(1, height - Rg + 10.0).fma(dxz, v_xz_dir);
         Vector3dc p_g = p_g_wc.sub(p_wc, new Vector3d());
         Vector3dc avoidance_gnd = computeAvoidance(new Vector3d(), v_wc, v_wc, p_g, Rg, Rg, 30.0, 1.5, "gnd");
         TaovDebugUtils.safeRenderBox(p_g_wc, Rg, this.hashToken(4), Color.RED.brighter().brighter(), 2);
         Vector3dc avoidance = new Vector3d(avoidance_gnd).add(avoidance_obs).add(avoidance_env);
         this.renderDirection(avoidance_env, avoidance_obs.length() * 12.0, 3.0, 9, Color.CYAN.darker());
         this.renderDirection(avoidance_obs, avoidance_obs.length() * 12.0, 3.0, 8, Color.MAGENTA.darker());
         this.renderDirection(avoidance_gnd, avoidance_gnd.length() * 12.0, 3.0, 7, Color.YELLOW.darker());
         return avoidance;
      }
   }

   public Vector3dc computeCollisionAvoidanceOnnx(Vector3dc v_intended) {
      if (ONNX_DISABLED) {
         return this.computeCollisionAvoidanceV0(v_intended);
      } else {
         try {
            Optional<Vector3d> onnxAvoidance = TaovAirOnnxAvoidance.computeAvoidance(this, v_intended);
            if (onnxAvoidance.isEmpty()) {
               return this.computeCollisionAvoidanceV0(v_intended);
            } else {
               Vector3d avoidance = onnxAvoidance.get();
               this.renderDirection(avoidance, Math.max(avoidance.length() * 12.0, 1.0), 3.0, 6, Color.GREEN.darker());
               return avoidance;
            }
         } catch (Throwable var4) {
            ONNX_DISABLED = true;
            TaovMod.LOGGER.warn("Air ONNX disabled due to runtime error, fallback to V0: {}", var4.toString());
            return this.computeCollisionAvoidanceV0(v_intended);
         }
      }
   }

   public static Vector3d xzDir(Vector3dc v) {
      return MathUtils.safeNormalize(new Vector3d(v.x(), 0.0, v.z()));
   }

   public static double tangent(Vector3dc v) {
      double dist_xz = Ballistics.lengthXZ(v);
      return MathUtils.safeDiv(v.y(), dist_xz);
   }

   public static Vector3d decidePerpendicular(Vector3dc v_dir_s, Vector3dc p_dir_t) {
      if (v_dir_s.dot(p_dir_t) < 1.0E-5) {
         return v_dir_s.dot(0.0, 1.0, 0.0) < 1.0E-5 ? new Vector3d(1.0, 0.0, 0.0) : v_dir_s.cross(0.0, 1.0, 0.0, new Vector3d()).cross(v_dir_s).normalize();
      } else {
         return p_dir_t.cross(v_dir_s, new Vector3d()).cross(v_dir_s).normalize();
      }
   }

   public static Vector3d decidePerpendicular(Vector3dc v_t, Vector3dc v_s, Vector3dc p_t) {
      Vector3dc v_dir_t = MathUtils.safeNormalize(v_t);
      Vector3dc p_dir_t = MathUtils.safeNormalize(p_t, new Vector3d(0.0, 0.0, 1.0));
      Vector3dc v_dir_s = MathUtils.safeNormalize(v_s, new Vector3d(0.0, 0.0, 1.0));
      Vector3dc n = v_dir_t.cross(p_dir_t, new Vector3d());
      boolean too_small = n.dot(n) < 1.0E-5;
      if (too_small) {
         return decidePerpendicular(v_dir_s, p_dir_t);
      } else {
         Vector3dc proj = MathUtils.safeNormalize(AIControlUtils.projection(v_dir_s, p_dir_t, v_dir_t), p_dir_t);
         return decidePerpendicular(v_dir_s, proj);
      }
   }

   public static Vector3d computeAvoidance(
      Vector3dc v_t, Vector3dc v_intended, Vector3dc v_s, Vector3dc p_t, double Rs, double Rt, double sR, double t_urge, String debug_msg
   ) {
      double EPS = 0.01;
      double vs = v_intended.length();
      Vector3dc relVel = v_t.sub(v_intended, new Vector3d());
      double ttc = CollisionTTC.computeTTC(p_t, relVel, Rs + Rt + sR);
      double R = Rt + Rs + sR;
      Vector3d rel_vel = new Vector3d(v_t).sub(v_intended);
      double rel_speed = rel_vel.length();
      double[] min_dt = CollisionTTC.minDT(rel_vel, p_t);
      double d_min = min_dt[0];
      double t_0 = min_dt[1];
      double t_min = Math.min(ttc, t_0);
      if (!(d_min > R) && !(t_min <= 0.0)) {
         Vector3dc v_dir = MathUtils.safeNormalize(v_s);
         Vector3dc perp_dir = decidePerpendicular(v_t, v_s, p_t);
         double urgency = t_urge / (t_min + 0.01);
         double proximity = R / (d_min + 0.01);
         double proximity_t = MathUtils.lerp(MathUtils.clamp(1.0 / urgency, 1.0), proximity, 0.0);
         double coup = Math.min(urgency * proximity_t, 1.0);
         Vector3dc rpl = perp_dir.mul(0.75 * proximity, new Vector3d());
         Vector3dc avd = new Vector3d(v_dir).add(rpl).normalize();
         double weight = Math.pow(coup, 1.5);
         return avd.mul(weight, new Vector3d());
      } else {
         return new Vector3d();
      }
   }

   @Override
   public Level world() {
      return this.delegate.level();
   }

   @Override
   public Optional<IAirParamsContext> params() {
      return this.delegate.controlParams();
   }

   @Nullable
   @Override
   public <T extends IAIWeapon> T getWeapon(WeaponGroup group, Class<T> type, TriggerPolicy trigger, MetricPolicy metric) {
      if (group == null) {
         return null;
      } else {
         List<T> weapons = new ArrayList<>();
         this.delegate.aiNetwork().ifPresent(n -> n.forEachObject(AIWeaponBlockEntity.class, awb -> {
               if (awb.currentWeapon().group() == group) {
                  T weapon = awb.get(type);
                  if (weapon != null) {
                     weapons.add(weapon);
                  }
               }
            }));
         return weapons.isEmpty() ? null : weapons.get(0);
      }
   }

   @Override
   public IAirTargeter targeter() {
      return this.targeter;
   }

   @Override
   public IWorldContext worldContext() {
      return this.delegate;
   }

   @Override
   public double currentFrontClearance() {
      return this.cachedObstacleDistance;
   }

   @Override
   public Vector3dc currentVelocity() {
      return this.delegate.velocity();
   }

   @Override
   public Vector3dc currentPosition() {
      return this.delegate.position();
   }

   @Override
   public Vector3dc currentGeometryPosition() {
      return this.delegate.geometricPosition();
   }

   @Override
   public Vector3dc currentAngularVelocity() {
      return this.delegate.omega();
   }

   @Override
   public Vector3dc currentFront() {
      return this.delegate.front();
   }

   @Override
   public Quaterniondc currentQuaternion() {
      return this.delegate.readSelf().quaternion();
   }

   @Override
   public IAIClock clock() {
      return this.clock;
   }

   @Override
   public Vector3dc collisionAvoidanceControl(Vector3dc intended) {
      Vector3dc v_intended = MathUtils.safeNormalize(intended, this.currentFront()).mul(this.currentVelocity().length());
      return this.computeCollisionAvoidanceOnnx(v_intended);
   }

   public double maxObstacleDistance() {
      return this.maxObstacleDistance;
   }

   public void setMaxObstacleDistance(double maxObstacleDistance) {
      this.maxObstacleDistance = maxObstacleDistance;
   }

   public String debugTargetName() {
      return this.targeter.debugTargetName();
   }

   public void setDebugTargetName(String debugTargetName) {
      this.targeter.setDebugTargetName(debugTargetName);
   }
}
