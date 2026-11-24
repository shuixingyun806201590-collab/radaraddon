package com.verr1.taov.blocks.ai_naval;

import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.collision.CollisionObject;
import com.verr1.taov.foundation.ai.collision.CollisionTTC;
import com.verr1.taov.foundation.ai.context.naval.INavalAwareness;
import com.verr1.taov.foundation.ai.context.naval.INavalParams;
import com.verr1.taov.foundation.ai.context.naval.INavalTargeter;
import com.verr1.taov.foundation.ai.naval.low_level.CollideContext2d;
import com.verr1.taov.foundation.ai.numeric.Ballistics;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.VariableTicker;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public class TaovNavalAwareness implements INavalAwareness {
   private final AINavalBlockEntity delegate;
   private final TaovNavalTargeter targeter;
   private final VariableTicker obstacleWatcher = new VariableTicker(this::scheduleObstacleWatch);
   private CollideContext2d context = new CollideContext2d();

   public TaovNavalAwareness(AINavalBlockEntity delegate) {
      this.delegate = delegate;
      this.targeter = new TaovNavalTargeter(delegate);
   }

   public void tick() {
      this.targeter.tick();
      this.obstacleWatcher.tick();
   }

   @Override
   public Vector3dc currentVelocity() {
      return this.delegate.velocity();
   }

   @Override
   public Vector3dc currentPosition() {
      return this.currentGeometryPosition();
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
   public Level world() {
      return this.delegate.level();
   }

   public void scheduleObstacleWatch(VariableTicker.TickCallback callback) {
      this.context = this.collideTest();
      callback.setCooldownSeconds(2);
   }

   public static Vector3d decideRepulse(Vector3dc v_t, Vector3dc v_s, Vector3dc p_t) {
      Vector3d perp = new Vector3d(0.0, 1.0, 0.0).cross(p_t).normalize();
      Vector3dc v_rel = v_t.sub(v_s, new Vector3d());
      if (perp.dot(v_rel) > 0.0) {
         perp.negate();
      }

      Vector3d rpl = new Vector3d(p_t).negate().normalize();
      double angle = p_t.angle(v_rel);
      double ratio = angle / Math.PI;
      Vector3dc lerp = TaovMathUtils.slerp(perp, rpl, 0.0);
      return MathUtils.safeNormalize(lerp, new Vector3d(0.0, 0.0, 1.0));
   }

   protected List<CollisionObject> getCollisionShipInBound(double radius) {
      Vector3dc ps_wc = this.currentPosition();
      long id = this.delegate.getShipOrGroundID();
      return AIServer.MANAGER.getAllShips().stream().filter(s -> s.getId() != id).filter(s -> {
         Vector3dc pt = s.getTransform().getPositionInWorld();
         double dy = Math.abs(pt.y() - ps_wc.y());
         double dxz = Ballistics.lengthXZ(pt.sub(ps_wc, new Vector3d()));
         return dy < 15.0 && dxz < 100.0;
      }).flatMap(s -> CollisionObject.ofSplit(s).stream()).toList();
   }

   protected List<CollisionObject> getCollisionProjectileInBound(double radius) {
      Vector3dc ps_wc = this.currentPosition();
      AABB space = AABB.m_165882_(VectorConversionsMCKt.toMinecraft(ps_wc), radius, radius, radius);
      CollisionObject se = this.intendedCollisionObject(this.currentVelocity());
      return this.delegate.level().m_142425_(EntityTypeTest.m_156916_(Projectile.class), space, e -> true).stream().filter(s -> {
         CollisionObject co = CollisionObject.ofEntity(s);
         double ttc = CollisionTTC.computeTTC(co, se, 0.0);
         return ttc != Double.POSITIVE_INFINITY && ttc > 1.0;
      }).map(CollisionObject::ofEntity).toList();
   }

   protected List<CollisionObject> avoidanceTargets(Vector3dc v_intended) {
      CollisionObject co = this.intendedCollisionObject(v_intended);
      return co == CollisionObject.EMPTY
         ? List.of()
         : CollisionTTC.selectKMostUrgentTarget(
            co, ArrayUtils.flatten(new List[]{this.getCollisionShipInBound(200.0), this.getCollisionProjectileInBound(200.0)}), 15
         );
   }

   protected List<CollisionObject> environmentTargets(Vector3dc v_intended) {
      Vector3dc start = this.currentPosition();
      double checkDistance = 100.0;
      List<CollisionObject> result = new ArrayList<>();

      for (Double a : sampleDetectionAngles()) {
         Vector3dc dir_wc = this.currentFrontXZ().rotateY(Math.toRadians(a), new Vector3d());
         Vector3dc end = start.fma(checkDistance, dir_wc, new Vector3d());
         double d = CollideContext2d.collideDistance(this.cachedWorld(), start, end, this.delegate.clearanceInflate(), this.delegate.depthTolerant());
         if (d < checkDistance - 1.0) {
            Vector3dc center = start.fma(d, dir_wc, new Vector3d());
            CollisionObject co = CollisionObject.ofFixed(center, 10.0);
            result.add(co);
         }
      }

      return result;
   }

   protected CollisionObject intendedCollisionObject(Vector3dc intended) {
      LoadedServerShip ship = this.delegate.getLoadedServerShip();
      Vector3dc intendedVelocity = MathUtils.safeNormalize(intended, this.currentFront()).mul(this.currentVelocity().length());
      return ship == null ? CollisionObject.EMPTY : CollisionObject.ofIntendedVelocity(intendedVelocity, ship);
   }

   protected static List<Double> sampleDetectionAngles() {
      return List.of(-5.0, -10.0, -15.0, -20.0, -25.0, -30.0, 5.0, 10.0, 15.0, 20.0, 25.0, 30.0);
   }

   protected Vector3dc computeCollisionAvoidance(Vector3dc v_intended) {
      Vector3dc p_wc = this.currentPosition();
      Vector3dc v_wc = this.currentVelocity();
      CollisionObject se = this.intendedCollisionObject(v_wc);
      double rm = 10.0;
      double Rs = se.radius();
      Vector3d result = new Vector3d();
      int db_index = 0;
      List<CollisionObject> env = this.environmentTargets(v_wc);
      List<CollisionObject> obs = this.avoidanceTargets(v_wc);

      for (CollisionObject co : env) {
         double Rt = co.radius();
         Vector3dc p_t = co.position().sub(p_wc, new Vector3d());
         Vector3dc v_t = co.velocity();
         Vector3dc avd = this.computeAvoidance(v_t, v_wc, p_t, Rs, Rt, rm, 5.0, "env");
         this.renderDirection(avd, ++db_index, Color.YELLOW);
         TaovDebugUtils.safeRenderBox(co.position(), Rt, this.hashToken(db_index + 1000), Color.ORANGE, 1);
         result.add(avd.div((double)env.size(), new Vector3d()));
      }

      for (CollisionObject co : obs) {
         double Rt = co.radius();
         Vector3dc p_t = co.position().sub(p_wc, new Vector3d());
         Vector3dc v_t = co.velocity();
         Vector3dc avd = this.computeAvoidance(v_t, v_wc, p_t, Rs, Rt, rm, 10.0, "obs");
         this.renderDirection(avd, ++db_index, Color.GREEN);
         TaovDebugUtils.safeRenderBox(co.position(), Rt, this.hashToken(db_index + 1000), Color.MAGENTA, 1);
         result.add(avd.div((double)obs.size(), new Vector3d()));
      }

      this.renderDirection(result, (double)(++db_index), 20.0, 2, Color.YELLOW);
      return result;
   }

   protected Vector3dc computeAvoidance(Vector3dc v_t, Vector3dc v_s, Vector3dc p_t, double Rs, double Rt, double sR, double t_urge, String debug_msg) {
      double EPS = 0.01;
      double vs = v_s.length();
      Vector3dc relVel = v_t.sub(v_s, new Vector3d());
      double ttc = CollisionTTC.computeTTC(p_t, relVel, Rs + Rt + sR);
      double R = Rt + Rs + sR;
      Vector3d rel_vel = new Vector3d(v_t).sub(v_s);
      double rel_speed = rel_vel.length();
      double[] min_dt = CollisionTTC.minDT(rel_vel, p_t);
      double d_min = min_dt[0];
      double t_min = Math.abs(min_dt[1]);
      if (!(d_min > R) && !(t_min <= 0.0)) {
         Vector3dc v_dir = MathUtils.safeNormalize(v_s);
         Vector3dc perp_dir = decideRepulse(v_t, v_s, p_t);
         double urgency = t_urge / (t_min + 0.01);
         double proximity = R / (d_min + 0.01);
         double proximity_t = MathUtils.lerp(MathUtils.clamp(1.0 / urgency, 1.0), proximity, 0.0);
         double coup = urgency * proximity_t;
         Vector3dc rpl = perp_dir.mul(0.5 * proximity, new Vector3d());
         Vector3dc avd = new Vector3d(rpl);
         double weight = Math.min(coup, 1.0);
         return avd.mul(weight, new Vector3d());
      } else {
         return new Vector3d();
      }
   }

   private INavalParams params() {
      return this.delegate;
   }

   @Override
   public INavalTargeter targeter() {
      return this.targeter;
   }

   @Override
   public Vector3dc collisionAvoidanceControl(Vector3dc intended) {
      Vector3dc v_intended = MathUtils.safeNormalize(intended, this.currentFront()).mul(this.currentVelocity().length());
      return this.computeCollisionAvoidance(v_intended);
   }

   public CollideContext2d collideTest() {
      CollideContext2d mutableContext = new CollideContext2d();
      int checks = 8;
      double stepAngle = Math.toRadians(360.0 / (double)checks);

      for (int i = 0; i < checks; i++) {
         double angle = stepAngle * (double)i;
         Vector3dc dir = new Vector3d(Math.cos(angle), 0.0, Math.sin(angle));
         Vector3dc checkPos = this.currentPosition().add(dir.mul(this.params().safeCollideDistance(), new Vector3d()), new Vector3d());
         double collideDistance = CollideContext2d.collideDistance(
            this.cachedWorld(), this.currentPosition(), checkPos, this.params().clearanceInflate(), this.params().depthTolerant()
         );
         mutableContext.receive(dir, collideDistance);
      }

      mutableContext.hasCollision = mutableContext.worstDistance < this.params().safeCollideDistance() - 20.0;
      return mutableContext;
   }

   @Override
   public boolean inNarrowArea() {
      return this.context.hasCollision;
   }
}
