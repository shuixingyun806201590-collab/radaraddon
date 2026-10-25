package com.verr1.taov.blocks.cannon_control.auto_player_cannon;

import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.mixinducks.IEntityDuck;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.IWorkPos;
import com.verr1.taov.blocks.cannon_control.BallisticCalculator;
import com.verr1.taov.blocks.cannon_control.CannonControllerBlockEntity;
import com.verr1.taov.blocks.cannon_control.big_cannon.AITarget;
import com.verr1.taov.blocks.cannon_control.big_cannon.TargetStatus;
import com.verr1.taov.blocks.cannon_control.player_cannon_control.PlayerCannonControllerKineticPortalBlockEntity;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import com.verr1.taov.entities.npcs.crew.CrewProfession;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.type.descriptive.FireMode;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovCrewUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovTargetingUtils;
import com.verr1.taov.util.VariableTicker;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class AutoPlayerCannonControllerBlockEntity extends CannonControllerBlockEntity implements IWorkPos {
   protected final VariableTicker searchWorker = new VariableTicker(this::scheduleSearch);
   protected final VariableTicker aimWorker = new VariableTicker(this::scheduleAim);
   protected final VariableTicker fireWorker = new VariableTicker(this::scheduleFire);
   protected final VariableTicker stressWorker = new VariableTicker(this::updateStressValue);
   protected FireMode mode = FireMode.FLAT;
   protected double shootRange = 200.0;
   protected double rangeLeft = 60.0;
   protected double rangeRight = 60.0;
   protected double rangeLockLeft = 0.0;
   protected double rangeLockRight = 0.0;
   protected double rangeUp = 75.0;
   protected double rangeDown = -7.0;
   protected double reloadTime = 8.0;
   public double accuracyCoef = 3.0;
   protected double gravity = 0.04;
   protected double cd = 0.989;
   protected double charge = 4.0;
   protected final AITarget selected = new AITarget();
   protected double currentAimYaw = 0.0;
   protected double currentAimPitch = 0.0;
   protected double currentAimDist = 10.0;
   protected double aimYOffset = 0.0;
   protected double[] targetVelX = new double[]{0.0, 0.0, 0.0, 0.0, 0.0, 0.0};
   protected double[] targetVelY = new double[]{0.0, 0.0, 0.0, 0.0, 0.0, 0.0};
   protected double[] targetVelZ = new double[]{0.0, 0.0, 0.0, 0.0, 0.0, 0.0};
   protected double[] velocityPredictFilter = new double[]{0.167, 0.167, 0.167, 0.167, 0.167, 0.167};
   protected boolean antiairMode = false;
   protected int connections = 0;
   protected double axialOffsetX = 0.0;
   protected double axialOffsetZ = 0.0;
   public List<BlockPos> workerPos = new ArrayList<>();

   public AutoPlayerCannonControllerBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerDouble(this::rangeLeft, this::setRangeLeft, TaovNetKeys.RANGE_LEFT);
      this.registerDouble(this::rangeRight, this::setRangeRight, TaovNetKeys.RANGE_RIGHT);
      this.registerDouble(this::rangeLockLeft, this::setRangeLockLeft, TaovNetKeys.RANGE_LOCK_LEFT);
      this.registerDouble(this::rangeLockRight, this::setRangeLockRight, TaovNetKeys.RANGE_LOCK_RIGHT);
      this.registerDouble(this::getGravity, this::setGravity, TaovNetKeys.GRAVITY);
      this.registerDouble(this::getCharge, this::setCharge, TaovNetKeys.CHARGES);
      this.registerDouble(this::getCd, this::setCd, TaovNetKeys.CD);
      this.registerDouble(this::shootRange, this::setShootRange, TaovNetKeys.SHOOT_RANGE);
      this.registerDouble(this::getAimYOffset, this::setAimYOffset, TaovNetKeys.AIM_Y_OFFSET);
      this.registerDouble(this::rangeUp, this::setRangeUp, TaovNetKeys.RANGE_UP);
      this.registerDouble(this::rangeDown, this::setRangeDown, TaovNetKeys.RANGE_DOWN);
      this.registerInt(this::getConnections, this::setConnections, TaovNetKeys.CONNECTIONS);
      this.registerBoolean(this::getAntiairMode, this::setAntiairMode, TaovNetKeys.ANTIAIR_MODE);
      this.registerEnum(this::mode, this::setMode, FireMode.class, TaovNetKeys.FIRE_MODE);
      this.registerDouble(this::getReloadTime, this::setReloadTime, TaovNetKeys.RELOAD_COOLDOWN);
      this.registerDouble(this::getAxialOffsetX, this::setAxialOffsetX, TaovNetKeys.AXIAL_OFFSET_X);
      this.registerDouble(this::getAxialOffsetZ, this::setAxialOffsetZ, TaovNetKeys.AXIAL_OFFSET_Z);
      this.registerDouble(this::getAccuracy, this::setAccuracy, TaovNetKeys.ACCURACY);
      this.registerSynchronizable(this::getWorkPos, this::setWorkPos, SerializeUtils.ofList(SerializeUtils.BLOCK_POS), TaovNetKeys.WORKPOS_LIST);
   }

   public List<ServerPlayer> getTargetablePlayers() {
      Vector3dc pSelf = this.positionModel();
      return this.level().m_8795_(p -> {
         if (p instanceof FakePlayer) {
            return false;
         } else {
            Vec3 pos = p.m_20182_();
            Vector3dc posP = new Vector3d(pos.m_7096_(), pos.m_7098_(), pos.m_7094_());
            Vector3dc pt = this.readSelf().w2sTransform().transformPosition(posP, new Vector3d());
            double yaw = Math.toDegrees(Math.atan2(-(pt.x() - pSelf.x()), pt.z() - pSelf.z()));
            if (pt.distance(pSelf) > this.shootRange) {
               return false;
            } else if (pt.y() < pSelf.y() - 50.0) {
               return false;
            } else {
               return !this.safeYaw(clampYaw(yaw)) ? false : !p.m_5833_();
            }
         }
      }).stream().toList();
   }

   public List<Ship> getTargetableShips() {
      long selfId = this.getShipOrGroundID();
      Vector3dc p = this.positionModel();
      return VSGameUtilsKt.getAllShips(this.level()).stream().filter(s -> {
         Vector3dc pos = s.getTransform().getPositionInWorld();
         if (!AIServer.MANAGER.isAI(s.getId())) {
            return false;
         } else if (AIServer.MANAGER.isInPool(s.getId())) {
            return false;
         } else {
            Vector3dc pt = this.readSelf().w2sTransform().transformPosition(pos, new Vector3d());
            double yaw = Math.toDegrees(Math.atan2(-(pt.x() - p.x()), pt.z() - p.z()));
            if (pt.distance(p) > this.shootRange) {
               return false;
            } else {
               return s.getId() == selfId ? false : this.safeYaw(clampYaw(yaw));
            }
         }
      }).toList();
   }

   public void scheduleSearch(VariableTicker.TickCallback callback) {
      callback.setCooldownTicks(20);
      if (this.selected.status() == TargetStatus.NO_TARGET) {
         this.searchForTarget();
      } else if (!this.safeYaw(this.currentAimYaw)) {
         this.searchForTarget();
      }
   }

   public boolean searchForTarget() {
      List<Ship> ships = new ArrayList<>(this.getTargetableShips());
      ships.removeIf(
         s -> {
            AIBlockNetwork targetNetwork = AIBlockNetwork.get((ServerShip)s);
            return targetNetwork != null
               && TaovTargetingUtils.isAllyAiShip(this.readSelf().ID(), targetNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO), this.level());
         }
      );
      if (!ships.isEmpty()) {
         if (this.antiairMode) {
            Ship ship = this.antiairSelection(ships);
            if (ship != null) {
               this.selected.setAsShip(ship);
               return true;
            }
         }

         Ship ship = this.commonSelection(ships);
         TaovMod.LOGGER.debug("Cannon at {} acquired ship target {}", this.f_58858_, ship.getId());
         this.selected.setAsShip(ship);
         return true;
      } else {
         TaovMod.LOGGER.debug("Cannon at {} found no target", this.f_58858_);
         return false;
      }
   }

   public Ship commonSelection(List<Ship> ships) {
      double minScore = Double.MAX_VALUE;
      Ship selected = null;
      Vector3dc selfPos = this.position();

      for (Ship ship : ships) {
         Vector3dc shipPos = ship.getTransform().getPositionInWorld();
         double score = shipPos.distance(selfPos) + 5.0 * Math.abs(shipPos.y() - selfPos.y());
         if (score < minScore) {
            minScore = score;
            selected = ship;
         }
      }

      return selected;
   }

   public Ship antiairSelection(List<Ship> ships) {
      double minScore = Double.MAX_VALUE;
      Ship selected = null;
      Vector3dc selfPos = this.position();

      for (Ship ship : ships) {
         Vector3dc shipPos = ship.getTransform().getPositionInWorld();
         double score = shipPos.distance(selfPos) - 8.0 * (shipPos.y() - selfPos.y());
         if (score < minScore) {
            minScore = score;
            selected = ship;
         }
      }

      return selected;
   }

   public AITarget getAITarget() {
      return this.selected;
   }

   protected double[] flatSecant(double lastPitch, double g, double n, double cd) {
      Vector3dc p = this.positionModel();
      Vector3dc pt = this.targetPositionLocal();
      Vector3dc vt = this.targetVelocityLocal();
      this.targetVelX = this.pushArray(this.targetVelX, vt.x(), 6);
      this.targetVelY = this.pushArray(this.targetVelY, vt.y() - 3.0, 6);
      this.targetVelZ = this.pushArray(this.targetVelZ, vt.z(), 6);
      ShipPhysics self = this.readSelf();
      Vector3dc selfVelLocal = self.w2sTransform().transformDirection(self.velocity(), new Vector3d());
      return BallisticCalculator.flatSecant(
         0.0,
         0.0,
         0.0,
         pt.x() - p.x() - this.axialOffsetX,
         pt.z() - p.z() - this.axialOffsetZ,
         pt.y() - p.y() + this.aimYOffset,
         lastPitch,
         selfVelLocal,
         self.omega().y(),
         this.arrayDot(this.targetVelX, this.velocityPredictFilter, 6),
         this.arrayDot(this.targetVelZ, this.velocityPredictFilter, 6),
         this.arrayDot(this.targetVelY, this.velocityPredictFilter, 6),
         g,
         n,
         cd
      );
   }

   protected double[] torp() {
      Vector3dc p = this.positionModel();
      ShipPhysics self = this.readSelf();
      Vector3dc pt = this.targetPositionLocal();
      Vector3dc vt = this.targetVelocityLocal();
      this.targetVelX = this.pushArray(this.targetVelX, vt.x(), 6);
      this.targetVelZ = this.pushArray(this.targetVelZ, vt.z(), 6);
      return BallisticCalculator.torp(
         0.0,
         0.0,
         0.0,
         pt.x() - p.x(),
         pt.z() - p.z(),
         pt.y() - p.y(),
         16.0,
         0.0,
         0.0,
         self.omega().y(),
         this.arrayDot(this.targetVelX, this.velocityPredictFilter, 6),
         this.arrayDot(this.targetVelZ, this.velocityPredictFilter, 6)
      );
   }

   private double[] pushArray(double[] array, double first, int size) {
      for (int i = size - 1; i > 0; i--) {
         array[i] = array[i - 1];
      }

      array[0] = first;
      return array;
   }

   private double arrayDot(double[] array, double[] filter, int size) {
      double out = 0.0;

      for (int i = 0; i < size; i++) {
         out += array[i] * filter[i];
      }

      return out;
   }

   public void removeServer() {
      this.tryDisassembleAll();
   }

   protected Vector3dc targetPositionLocal() {
      return this.readSelf().w2sTransform().transformPosition(this.selected.position(), new Vector3d());
   }

   protected Vector3dc targetVelocityLocal() {
      return this.readSelf().w2sTransform().transformDirection(this.selected.velocity(), new Vector3d());
   }

   public Vector3d getSelfVelocityShip() {
      return ValkyrienSkies.toJOML(this.m_58899_().m_252807_());
   }

   private static double clampYaw(double y) {
      return y < 0.0 ? y + 360.0 : (y > 360.0 ? y - 360.0 : y);
   }

   public void scheduleAim(VariableTicker.TickCallback callback) {
      if (this.selected.status() == TargetStatus.NO_TARGET) {
         callback.setCooldownTicks(3);
      } else {
         double[] pyt;
         if (this.mode == FireMode.TORPEDO) {
            pyt = this.torp();
         } else {
            pyt = this.flatSecant(this.currentAimPitch, this.gravity, this.charge, this.cd);
         }

         this.currentAimYaw = clampYaw(pyt[1]);
         if (this.mode != FireMode.TORPEDO) {
            this.currentAimPitch = MathUtils.clamp(pyt[0], this.rangeDown, this.rangeUp);
         } else {
            this.currentAimPitch = MathUtils.clamp(pyt[0], this.rangeDown, this.rangeUp);
         }

         this.currentAimDist = pyt[2];
         this.setTargetYaw(TaovMathUtils.nonNan(this.currentAimYaw));
         this.setTargetPitch(TaovMathUtils.nonNan(this.currentAimPitch));
         callback.setCooldownTicks(2);
      }
   }

   protected double degreeOffset() {
      return switch (this.getDirection()) {
         case NORTH -> 180.0;
         case SOUTH -> 0.0;
         case WEST -> 90.0;
         case EAST -> 270.0;
         default -> throw new IllegalArgumentException("How can a direction has state non-horizontal state?");
      };
   }

   public void scheduleFire(VariableTicker.TickCallback callback) {
      if (this.selected.status() == TargetStatus.NO_TARGET) {
         callback.setCooldownTicks(10);
      } else {
         if (!this.safeYaw(this.currentAimYaw)) {
            callback.setCooldownTicks(10);
            return;
         }

         double currentYaw = this.getYaw();
         double currentPitch = this.getPitch();
         TaovMod.LOGGER.debug("Cannon at {} try fire", this.f_58858_);
         if (!(Math.abs(MathUtils.angleReset(currentYaw - this.currentAimYaw)) < 5.0)
            || !(Math.abs(MathUtils.angleReset(currentPitch - this.currentAimPitch)) < 1.5)) {
            callback.setCooldownTicks(20);
            return;
         }

         if (!this.setAdditionalSpread((float)this.getAccuracy())) {
            this.tryDisassembleAll();
            this.setRunning(false);
            return;
         }

         this.triggerFire();
         this.setAllowFireByRedstone(false);
         TaovMod.LOGGER.debug("Cannon at {} fired", this.f_58858_);
         callback.setCooldownTicks((int)(this.getReloadTime() * 20.0));
      }
   }

   public void updateStressValue(VariableTicker.TickCallback callback) {
      callback.setCooldownTicks(200);
      if (this.running) {
         this.setShootRange(this.getAutoFiringShootRange());
         if (!(this.level().m_7702_(this.m_58899_().m_7495_()) instanceof PlayerCannonControllerKineticPortalBlockEntity kbe)) {
            this.setRotationSpeed(0.0);
         } else {
            double stress = (double)Math.abs(kbe.calculateStressApplied() * kbe.getSpeed());
            if (stress < 8192.0) {
               this.setRotationSpeed(0.0);
            } else {
               double accumulatedDeltaAcc = 0.0;
               double accumulatedDeltaReload = 0.0;
               int workers = 0;
               BlockPos selfPos = this.m_58899_();

               for (BlockPos pos : this.workerPos) {
                  if (selfPos.m_123333_(pos) <= 64) {
                     if (workers >= 4) {
                        break;
                     }

                     AABB box = this.getAABBofPos(pos);
                     List<BaseCrewNpc> crews = this.level().m_45976_(BaseCrewNpc.class, box);
                     if (!crews.isEmpty()) {
                        BaseCrewNpc crew = crews.get(0);
                        if (crew.crewProperties.profession.equals(CrewProfession.GUNNER)) {
                           if (!crew.isWorking) {
                              crew.isWorking = true;
                              crew.workPos = pos;
                           }

                           if (pos.equals(crew.workPos)) {
                              workers++;
                              double workerLevel = TaovCrewUtils.getEvaluatedWorkLevel(crew.crewProperties);
                              accumulatedDeltaAcc += Math.max(0.0, workerLevel / 100.0 * 8.6);
                              accumulatedDeltaReload += Math.max(0.0, workerLevel / 100.0 * 1.6);
                           }
                        }
                     }
                  }
               }

               if (workers <= 0) {
                  this.setRotationSpeed(0.0);
               } else {
                  this.setAccuracy(Math.max(1.7, 1.7 + (4.3 - accumulatedDeltaAcc / (double)Math.max(2, this.connections))));
                  this.setReloadTime(
                     Math.max(1.2, 1.2 + (0.8 - accumulatedDeltaReload / (double)Math.max(2, this.connections))) * 2.5 * this.getMaxReloadTime()
                  );
                  int rotateSpeed = Math.min((int)(stress / 56.0 / (double)Math.max(2, this.getConnections())), 128);
                  this.setRotationSpeed((double)rotateSpeed);
               }
            }
         }
      }
   }

   public void validateTarget() {
      if (this.selected.isRemoved() || this.selected.position().distance(this.position()) > this.shootRange) {
         this.selected.clear();
      }
   }

   public boolean safeYaw(double yaw) {
      double phi = this.degreeOffset();
      double arg1 = Math.toRadians(yaw - (phi - this.rangeLeft));
      double arg2 = Math.toRadians(yaw - (phi + this.rangeRight));
      double arg3 = Math.toRadians(yaw - phi);
      double arg4 = Math.toRadians(yaw - (phi - this.rangeLockLeft));
      double arg5 = Math.toRadians(yaw - (phi + this.rangeLockRight));
      double sinAxis = Math.sin(arg3);
      return sinAxis < 0.0 && Math.sin(arg1) > 0.0 && Math.sin(arg4) < 0.0 || sinAxis > 0.0 && Math.sin(arg2) < 0.0 && Math.sin(arg5) > 0.0;
   }

   @Override
   protected void tickAI() {
      this.searchWorker.tick();
      this.aimWorker.tick();
      this.fireWorker.tick();
      this.stressWorker.tick();
      this.validateTarget();
   }

   @Override
   public void setRunning(boolean running) {
      if (running) {
         int cannons = this.getLinks().getLinkSize();
         this.setConnections(cannons);
         this.setRotationSpeed(0.0);
         if (cannons > 8) {
            return;
         }

         this.setAllowFireByRedstone(false);
      } else {
         this.setAllowFireByRedstone(true);
      }

      super.setRunning(running);
   }

   @Override
   public void updateConnections() {
      this.setConnections(this.getLinks().getLinkSize());
      if (this.connections > 8) {
         this.setRunning(false);
      }
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.activeJoinAI();
   }

   public double shootRange() {
      return this.shootRange;
   }

   public void setShootRange(double shootRange) {
      this.shootRange = shootRange;
   }

   public static Vec3 vel(Entity entity) {
      return entity instanceof IEntityDuck duck ? duck.controlCraft$velocityObserver() : entity.m_20184_().m_82490_(20.0);
   }

   public FireMode mode() {
      return this.mode;
   }

   public void setMode(FireMode mode) {
      this.mode = mode;
   }

   public double getGravity() {
      return this.gravity;
   }

   public void setGravity(double gravity) {
      this.gravity = gravity;
   }

   public double getCharge() {
      return this.charge;
   }

   public void setCharge(double charge) {
      this.charge = charge;
   }

   public double getCd() {
      return this.cd;
   }

   public void setCd(double cd) {
      this.cd = cd;
   }

   public double rangeRight() {
      return this.rangeRight;
   }

   public void setRangeRight(double rangeRight) {
      this.rangeRight = rangeRight;
   }

   public double rangeLeft() {
      return this.rangeLeft;
   }

   public void setRangeLeft(double rangeLeft) {
      this.rangeLeft = rangeLeft;
   }

   public double rangeLockLeft() {
      return this.rangeLockLeft;
   }

   public void setRangeLockLeft(double rangeLockLeft) {
      this.rangeLockLeft = rangeLockLeft;
   }

   public double rangeLockRight() {
      return this.rangeLockRight;
   }

   public void setRangeLockRight(double rangeLockRight) {
      this.rangeLockRight = rangeLockRight;
   }

   public double rangeUp() {
      return this.rangeUp;
   }

   public void setRangeUp(double rangeUp) {
      this.rangeUp = rangeUp;
   }

   public double rangeDown() {
      return this.rangeDown;
   }

   public void setRangeDown(double rangeDown) {
      this.rangeDown = rangeDown;
   }

   public boolean getAntiairMode() {
      return this.antiairMode;
   }

   public void setAntiairMode(boolean antiairMode) {
      this.antiairMode = antiairMode;
   }

   public double getAimYOffset() {
      return this.aimYOffset;
   }

   public void setAimYOffset(double aimYOffset) {
      this.aimYOffset = aimYOffset;
   }

   public int getConnections() {
      return this.connections;
   }

   public void setConnections(int connections) {
      this.connections = connections;
   }

   public double getReloadTime() {
      return this.reloadTime;
   }

   public void setReloadTime(double reloadTime) {
      this.reloadTime = reloadTime;
   }

   public double getAxialOffsetX() {
      return this.axialOffsetX;
   }

   public void setAxialOffsetX(double axialOffsetX) {
      this.axialOffsetX = axialOffsetX;
   }

   public double getAxialOffsetZ() {
      return this.axialOffsetZ;
   }

   public void setAxialOffsetZ(double axialOffsetZ) {
      this.axialOffsetZ = axialOffsetZ;
   }

   public List<BlockPos> getWorkPos() {
      return this.workerPos;
   }

   public void setWorkPos(List<BlockPos> workPos) {
      this.workerPos = workPos;
   }

   @Override
   public List<BlockPos> getAllWorkPos() {
      return this.getWorkPos();
   }

   @Override
   public void setAllWorkPos(List<BlockPos> allWorkPos) {
      this.workerPos = allWorkPos;
   }

   public double getAccuracy() {
      return this.accuracyCoef;
   }

   public void setAccuracy(double accuracy) {
      this.accuracyCoef = accuracy;
   }
}
