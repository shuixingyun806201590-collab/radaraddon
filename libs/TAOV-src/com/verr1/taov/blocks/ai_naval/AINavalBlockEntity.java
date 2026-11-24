package com.verr1.taov.blocks.ai_naval;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.TaovAIBase;
import com.verr1.taov.blocks.ai_helm.AIHelmBlockEntity;
import com.verr1.taov.foundation.ai.context.naval.INavalControlContext;
import com.verr1.taov.foundation.ai.context.naval.INavalParams;
import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.foundation.ai.naval.NavalCruiseAction;
import com.verr1.taov.foundation.ai.naval.low_level.NavalCruiseCooldownAction;
import com.verr1.taov.foundation.ai.naval.low_level.NavalCruiseMonitorAction;
import com.verr1.taov.foundation.ai.naval.low_level.NavalPivotAction;
import com.verr1.taov.foundation.ai.naval.target_select.DualTargetingTypeCondition;
import com.verr1.taov.foundation.ai.naval.target_select.NavalFollowAction;
import com.verr1.taov.foundation.ai.naval.target_select.NavalMoveToPointAction;
import com.verr1.taov.foundation.ai.naval.target_select.NavalPatrolWanderAction;
import com.verr1.taov.foundation.ai.naval.target_select.NavalReselectAimAction;
import com.verr1.taov.foundation.ai.naval.target_select.NavalStopAction;
import com.verr1.taov.foundation.ai.naval.target_select.NavalUpdateAimAction;
import com.verr1.taov.foundation.ai.naval.target_select.TargetingTypeCondition;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.peripherals.AINavalPlant;
import com.verr1.taov.unstable.ai.core.BehaviorTree;
import com.verr1.taov.unstable.ai.core.nodes.Always;
import com.verr1.taov.unstable.ai.core.nodes.Node;
import com.verr1.taov.unstable.ai.core.nodes.Parallel;
import com.verr1.taov.unstable.ai.core.nodes.ParallelPolicy;
import com.verr1.taov.unstable.ai.core.nodes.Selector;
import com.verr1.taov.unstable.ai.core.nodes.Sequence;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;

public class AINavalBlockEntity extends TaovAIBase implements INavalControlContext, INavalParams, IPlant {
   private final TaovNavalAwareness awareness = new TaovNavalAwareness(this);
   protected double shootRange = 400.0;
   protected double cruiseMaxVelocity = 12.0;
   protected double cruiseMaxAngularVelocity = 0.3;
   protected int clearanceInflate = 1;
   protected double frontDistanceExtra = 10.0;
   protected int depthTolerant = 5;
   protected double minDistanceToTarget = 50.0;
   protected double tryMinDistanceToTarget = 100.0;
   protected double tryMaxDistanceToTarget = 350.0;
   protected double safeCollideDistance = 100.0;
   protected Vector3d front = new Vector3d(0.0, 0.0, 1.0);
   protected Vector3d left = new Vector3d(1.0, 0.0, 0.0);
   protected double fwdCoupledRatio = 1.0;
   protected double fwdDrive = 1.0;
   protected double currentThrust = 0.0;
   protected double currentRudder = 0.0;
   protected double actualThrust = 0.0;
   protected double actualRudder = 0.0;
   protected double cruiseMaxAcceleration = 0.0;
   protected double cruiseMaxAngularAcceleration = 0.0;
   protected double cruiseAccelerationRate = 0.0;
   protected double cruiseAngularAccelerationRate = 0.0;
   public double view_x = 0.0;
   public double view_z = 0.0;
   public double th = 0.0;
   public AINavalPlant plant = new AINavalPlant(this);

   public AINavalBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerDouble(this::cruiseMaxVelocity, this::setCruiseMaxVelocity, TaovNetKeys.CRUISE_MAX_VEL);
      this.registerDouble(this::cruiseMaxAngularVelocity, this::setCruiseMaxAngularVelocity, TaovNetKeys.CRUISE_MAX_ANG);
      this.registerDouble(this::shootRange, this::setShootRange, TaovNetKeys.SHOOT_RANGE);
      this.registerInt(this::clearanceInflate, this::setClearanceInflate, TaovNetKeys.CLEARANCE_INFLATE);
      this.registerInt(this::depthTolerant, this::setDepthTolerant, TaovNetKeys.DEPTH_TOL);
      this.registerDouble(this::minDistanceToTarget, this::setMinDistanceToTarget, TaovNetKeys.MIN_D_TO_TAR);
      this.registerDouble(this::tryMinDistanceToTarget, this::setTryMinDistanceToTarget, TaovNetKeys.TRY_MIN_D_TO_TAR);
      this.registerDouble(this::tryMaxDistanceToTarget, this::setTryMaxDistanceToTarget, TaovNetKeys.TRY_MAX_D_TO_TAR);
      this.registerDouble(this::safeCollideDistance, this::setSafeCollideDistance, TaovNetKeys.FRONTAL_CHECK_DISTANCE);
      this.registerDouble(this::frontDistance, this::setFrontDistance, TaovNetKeys.FRONT_DIST);
   }

   public void tickHelm() {
      this.aiNetwork().ifPresent(n -> n.forEachObject(AIHelmBlockEntity.class, helm -> {
            helm.setThrust(this.currentThrust);
            helm.setPivot(this.currentRudder);
            this.actualThrust = helm.actualDrive();
            this.actualRudder = helm.actualPivot();
            this.fwdCoupledRatio = helm.fwdCoupleRatio();
            this.fwdDrive = helm.fwdDriveDrive();
            this.cruiseMaxAcceleration = helm.cruiseMaxAcceleration();
            this.cruiseMaxAngularAcceleration = helm.cruiseMaxAngularAcceleration();
            this.cruiseAccelerationRate = helm.cruiseAccelerationRate();
            this.cruiseAngularAccelerationRate = helm.cruiseAngularAccelerationRate();
            this.front.set(helm.frontLocal());
            this.left.set(helm.leftLocal());
         }));
   }

   @Override
   protected void tickAI() {
      super.tickAI();
      this.tickHelm();
      this.awareness.tick();
   }

   @Override
   public void tickServer() {
      super.tickServer();
      this.tickDebugView();
   }

   public void tickDebugView() {
      Vector3d drive = MathUtils.safeNormalize(new Vector3d(this.view_x, 0.0, this.view_z)).mul(this.th, new Vector3d());
      this.storage.set(NavalAddresses.DRIVE, drive);
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.activeListenAI();
   }

   public void removeServer() {
      this.aiNetwork().ifPresent(n -> n.forEachObject(AIHelmBlockEntity.class, helm -> {
            helm.setThrust(0.0);
            helm.setPivot(0.0);
         }));
      super.removeServer();
   }

   @Override
   protected BehaviorTree constructAI() {
      Node direct = new NavalCruiseAction(this, this.awareness, this);
      Node control = new Selector()
         .addChild(
            new Node[]{
               new NavalPivotAction(this, this.awareness, this), new NavalCruiseCooldownAction(), new NavalCruiseMonitorAction(this, this.awareness, this)
            }
         );
      Node aim = new Selector()
         .addChild(
            new Node[]{
               new Sequence().addChild(new Node[]{new TargetingTypeCondition(AITargetingTypes.STOP), new NavalStopAction()}),
               new Sequence()
                  .addChild(
                     new Node[]{
                        new DualTargetingTypeCondition(AITargetingTypes.MOVE_TO_POINT, AITargetingTypes.ARTILLERY_SUPPORT),
                        new NavalMoveToPointAction(this.awareness, this)
                     }
                  ),
               new Sequence().addChild(new Node[]{new TargetingTypeCondition(AITargetingTypes.FOLLOW), new NavalFollowAction(this, this.awareness, this)}),
               new NavalUpdateAimAction(this, this.awareness, this),
               new Sequence()
                  .addChild(new Node[]{new TargetingTypeCondition(AITargetingTypes.PATROL_POINT), new NavalPatrolWanderAction(this, this.awareness, this)}),
               new NavalReselectAimAction(this, this.awareness, this)
            }
         );
      Node root = new Parallel(ParallelPolicy.SUCCEED_ON_ALL).addChild(new Node[]{new Always(direct), new Always(control), new Always(aim)});
      return new BehaviorTree(root);
   }

   public void setCruiseMaxVelocity(double cruiseMaxVelocity) {
      this.cruiseMaxVelocity = cruiseMaxVelocity;
   }

   public void setCruiseMaxAngularVelocity(double cruiseMaxAngularVelocity) {
      this.cruiseMaxAngularVelocity = cruiseMaxAngularVelocity;
   }

   public TaovNavalAwareness getAwareness() {
      return this.awareness;
   }

   public void commandPatrol(Vector3dc center) {
      this.storage.set(NavalAddresses.TARGETING, AITargetingTypes.PATROL_POINT);
      this.storage.set(NavalAddresses.PATROL_CENTER, new Vector3d(center));
      this.storage.remove(NavalAddresses.AIM_REL);
      this.awareness.targeter().setWaypoint(center);
   }

   public void commandMoveTo(Vector3dc point) {
      this.storage.set(NavalAddresses.TARGETING, AITargetingTypes.MOVE_TO_POINT);
      this.storage.set(NavalAddresses.PATROL_CENTER, new Vector3d(point));
      this.storage.remove(NavalAddresses.AIM_REL);
      this.awareness.targeter().setWaypoint(point);
   }

   public void commandArtilleryMoveTo(Vector3dc point) {
      this.storage.set(NavalAddresses.TARGETING, AITargetingTypes.ARTILLERY_SUPPORT);
      this.storage.set(NavalAddresses.PATROL_CENTER, new Vector3d(point));
      this.storage.remove(NavalAddresses.AIM_REL);
      this.awareness.targeter().setWaypoint(point);
   }

   public void setAsArtilleryMode() {
      if (this.storage.get(NavalAddresses.TARGETING) != AITargetingTypes.ARTILLERY_SUPPORT) {
         this.storage.set(NavalAddresses.AIM, new Vector3d());
         this.storage.set(NavalAddresses.SPEED, 0.0);
         this.storage.set(NavalAddresses.TARGETING, AITargetingTypes.ARTILLERY_SUPPORT);
      }
   }

   public void commandFollow(ServerShip leader, int slot) {
      Ship self = this.getShipOn();
      if (leader != null && (self == null || leader.getId() != self.getId())) {
         this.storage.set(NavalAddresses.TARGETING, AITargetingTypes.FOLLOW);
         this.storage.set(NavalAddresses.FOLLOW_SLOT, slot);
         this.storage.remove(NavalAddresses.PATROL_CENTER);
         this.storage.remove(NavalAddresses.AIM_REL);
         this.awareness.targeter().setTargetShip(leader);
      }
   }

   public void commandTargeting(AITargetingTypes type) {
      this.storage.set(NavalAddresses.TARGETING, type);
      this.storage.remove(NavalAddresses.PATROL_CENTER);
      this.storage.remove(NavalAddresses.AIM_REL);
   }

   public void commandStop() {
      if (this.storage.get(NavalAddresses.TARGETING) != AITargetingTypes.ARTILLERY_SUPPORT) {
         this.storage.set(NavalAddresses.TARGETING, AITargetingTypes.STOP);
      } else {
         this.storage.set(NavalAddresses.AIM, new Vector3d());
         this.storage.set(NavalAddresses.SPEED, 0.0);
      }

      this.storage.remove(NavalAddresses.PATROL_CENTER);
      this.storage.remove(NavalAddresses.AIM_REL);
   }

   @Override
   public void setThrust(double target) {
      this.currentThrust = target;
   }

   @Override
   public void setRudder(double target) {
      this.currentRudder = target;
   }

   @Override
   public double actualThrust() {
      return this.actualThrust;
   }

   @Override
   public double actualRudder() {
      return this.actualRudder;
   }

   @Override
   public double targetThrust() {
      return this.currentThrust;
   }

   @Override
   public double targetRudder() {
      return this.currentRudder;
   }

   @Override
   public double cruiseMaxVelocity() {
      return this.cruiseMaxVelocity;
   }

   @Override
   public double cruiseMaxAngularVelocity() {
      return this.cruiseMaxAngularVelocity;
   }

   @Override
   public double cruiseMaxAcceleration() {
      return this.cruiseMaxAcceleration;
   }

   @Override
   public double cruiseMaxAngularAcceleration() {
      return this.cruiseMaxAngularAcceleration;
   }

   @Override
   public double cruiseAccelerationRate() {
      return this.cruiseAccelerationRate;
   }

   @Override
   public double cruiseAngularAccelerationRate() {
      return this.cruiseAngularAccelerationRate;
   }

   @Override
   public double fwdCoupleRatio() {
      return this.fwdCoupledRatio;
   }

   @Override
   public int pathSamples() {
      return 3;
   }

   @Override
   public double sideInflate() {
      return 3.0;
   }

   @Override
   public int clearanceInflate() {
      return this.clearanceInflate;
   }

   @Override
   public int depthTolerant() {
      return this.depthTolerant;
   }

   @NotNull
   public NamedComponent plant() {
      return this.plant;
   }

   public double shootRange() {
      return this.shootRange;
   }

   public void setShootRange(double shootRange) {
      this.shootRange = shootRange;
   }

   @Override
   public double tryMinDistanceToTarget() {
      return this.tryMinDistanceToTarget;
   }

   public void setTryMinDistanceToTarget(double tryMinDistanceToTarget) {
      this.tryMinDistanceToTarget = tryMinDistanceToTarget;
   }

   @Override
   public double tryMaxDistanceToTarget() {
      return this.tryMaxDistanceToTarget;
   }

   public void setTryMaxDistanceToTarget(double tryMaxDistanceToTarget) {
      this.tryMaxDistanceToTarget = tryMaxDistanceToTarget;
   }

   @Override
   public double safeCollideDistance() {
      return this.safeCollideDistance;
   }

   public void setSafeCollideDistance(double safeCollideDistance) {
      this.safeCollideDistance = safeCollideDistance;
   }

   @Override
   public double minDistanceToTarget() {
      return this.minDistanceToTarget;
   }

   public void setMinDistanceToTarget(double minDistanceToTarget) {
      this.minDistanceToTarget = minDistanceToTarget;
   }

   public void setDepthTolerant(int depthTolerant) {
      this.depthTolerant = depthTolerant;
   }

   public void setClearanceInflate(int clearanceInflate) {
      this.clearanceInflate = clearanceInflate;
   }

   @Override
   public double frontDistance() {
      return this.computeFrontDistance() + 5.0;
   }

   public void setFrontDistance(double frontDistance) {
      this.frontDistanceExtra = frontDistance;
   }

   public double computeFrontDistance() {
      AABBic aabbic = this.aabbModel();
      if (aabbic == null) {
         return this.frontDistanceExtra;
      } else {
         Direction dir = this.getDirection();

         return switch (dir.m_122434_()) {
            case X -> (double)Math.abs(aabbic.maxX() - aabbic.minX()) / 2.0;
            case Z -> (double)Math.abs(aabbic.maxZ() - aabbic.minZ()) / 2.0;
            case Y -> (double)Math.abs(aabbic.maxY() - aabbic.minY()) / 2.0;
            default -> throw new IncompatibleClassChangeError();
         };
      }
   }
}
