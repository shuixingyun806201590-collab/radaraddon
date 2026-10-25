package com.verr1.taov.blocks.cannon_control.big_cannon;

import com.simibubi.create.foundation.item.SmartInventory;
import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.mixinducks.IEntityDuck;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.cannon_control.BallisticCalculator;
import com.verr1.taov.blocks.cannon_control.CannonControllerBlockEntity;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.type.descriptive.FireMode;
import com.verr1.taov.foundation.type.descriptive.ReloadMode;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovTargetingUtils;
import com.verr1.taov.util.VariableTicker;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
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

public class AIBigCannonControllerBlockEntity extends CannonControllerBlockEntity {
   protected final VariableTicker searchWorker = new VariableTicker(this::scheduleSearch);
   protected final VariableTicker aimWorker = new VariableTicker(this::scheduleAim);
   protected final VariableTicker fireWorker = new VariableTicker(this::scheduleFire);
   protected BigCannonFlatProperty flat = BigCannonFlatProperty.EMPTY;
   protected BigCannonDropProperty drop = BigCannonDropProperty.EMPTY;
   public SmartInventory inventory = new SmartInventory(2, this);
   protected FireMode mode = FireMode.FLAT;
   protected ReloadMode reloadMode = ReloadMode.FIXED_TIME;
   protected double shootRange = 550.0;
   protected double rangeLeft = 60.0;
   protected double rangeRight = 60.0;
   protected double rangeLockLeft = 0.0;
   protected double rangeLockRight = 0.0;
   protected double rangeUp = 60.0;
   protected double rangeDown = -7.0;
   protected double aimYOffset = -3.0;
   protected double baseReloadTime = 7.0;
   protected double maxReloadTime = 14.0;
   protected double maxReloadDistance = 50.0;
   protected double minReloadDistance = 350.0;
   protected double sigma = 1.3;
   protected double spreadCoefficient = 4.2;
   protected double spreadConstant = 1.9;
   protected double gravity = 0.05;
   protected double cd = 0.99;
   protected double charge = 4.0;
   public double buffLevel = 1.0;
   public double accuracyModifier = 1.0;
   protected final AITarget selected = new AITarget();
   protected double currentAimYaw = 0.0;
   protected double currentAimPitch = 0.0;
   protected double currentAimDist = 10.0;
   protected double shots = 0.2;
   protected double randy = 0.0;
   protected double randh = 0.0;
   protected double[] targetVelX = new double[]{0.0, 0.0, 0.0, 0.0, 0.0, 0.0};
   protected double[] targetVelY = new double[]{0.0, 0.0, 0.0, 0.0, 0.0, 0.0};
   protected double[] targetVelZ = new double[]{0.0, 0.0, 0.0, 0.0, 0.0, 0.0};
   protected double[] velocityPredictFilter = new double[]{0.25, 0.22, 0.18, 0.14, 0.12, 0.09};

   public AIBigCannonControllerBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerDouble(this::rangeLeft, this::setRangeLeft, TaovNetKeys.RANGE_LEFT);
      this.registerDouble(this::rangeRight, this::setRangeRight, TaovNetKeys.RANGE_RIGHT);
      this.registerDouble(this::rangeLockLeft, this::setRangeLockLeft, TaovNetKeys.RANGE_LOCK_LEFT);
      this.registerDouble(this::rangeLockRight, this::setRangeLockRight, TaovNetKeys.RANGE_LOCK_RIGHT);
      this.registerDouble(this::getGravity, this::setGravity, TaovNetKeys.GRAVITY);
      this.registerDouble(this::getCharge, this::setCharge, TaovNetKeys.CHARGES);
      this.registerDouble(this::getCd, this::setCd, TaovNetKeys.CD);
      this.registerDouble(this::shootRange, this::setShootRange, TaovNetKeys.SHOOT_RANGE);
      this.registerDouble(this::baseReloadTime, this::setBaseReloadTime, TaovNetKeys.BASE_RELOAD_TIME);
      this.registerDouble(this::maxReloadTime, this::setMaxReloadTime, TaovNetKeys.MAX_RELOAD_TIME);
      this.registerDouble(this::maxReloadDistance, this::setMaxReloadDistance, TaovNetKeys.MAX_RELOAD_RANGE);
      this.registerDouble(this::minReloadDistance, this::setMinReloadDistance, TaovNetKeys.MIN_RELOAD_RANGE);
      this.registerDouble(this::sigma, this::setSigma, TaovNetKeys.SIGMA);
      this.registerDouble(this::spreadCoefficient, this::setSpreadCoefficient, TaovNetKeys.SPREAD_COEFFICIENT);
      this.registerDouble(this::spreadConstant, this::setSpreadConstant, TaovNetKeys.SPREAD_CONSTANT);
      this.registerDouble(this::rangeUp, this::setRangeUp, TaovNetKeys.RANGE_UP);
      this.registerDouble(this::rangeDown, this::setRangeDown, TaovNetKeys.RANGE_DOWN);
      this.registerDouble(this::getAimYOffset, this::setAimYOffset, TaovNetKeys.AIM_Y_OFFSET);
      this.registerEnum(this::mode, this::setMode, FireMode.class, TaovNetKeys.FIRE_MODE);
      this.registerEnum(this::getReloadMode, this::setReloadMode, ReloadMode.class, TaovNetKeys.RELOAD_MODE);
      this.buildRegistry(TaovNetKeys.INVENTORY)
         .withBasic(SerializePort.of(this::getInventory, this::setInventory, SerializeUtils.UNIT))
         .withClient((ClientBuffer)ClientBuffer.UNIT.get())
         .register();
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
         if (AIServer.MANAGER.isInPool(s.getId())) {
            return false;
         } else {
            Vector3dc pt = this.readSelf().w2sTransform().transformPosition(pos, new Vector3d());
            double yaw = Math.toDegrees(Math.atan2(-(pt.x() - p.x()), pt.z() - p.z()));
            if (pt.distance(p) > this.shootRange) {
               return false;
            } else if (s.getId() == selfId) {
               return false;
            } else {
               return !this.safeYaw(clampYaw(yaw)) ? false : !(p.y() - 40.0 > pt.y());
            }
         }
      }).toList();
   }

   public void scheduleSearch(VariableTicker.TickCallback callback) {
      callback.setCooldownTicks(80);
      if (this.selected.status() == TargetStatus.NO_TARGET) {
         this.searchForTarget();
      } else if (!this.safeYaw(this.currentAimYaw)) {
         this.searchForTarget();
      }
   }

   public boolean searchForTarget() {
      List<ServerPlayer> players = new ArrayList<>(this.getTargetablePlayers());
      List<Ship> ships = new ArrayList<>(this.getTargetableShips());
      if (this.aiNetwork().isPresent()) {
         AIVehicleBlackboard data = this.aiNetwork().get().getAttachedData().get(TaovAISpawningUtils.AI_INFO);
         if (data != null) {
            if (data.hasBelonging) {
               ships.removeIf(s -> {
                  AIBlockNetwork targetNetwork = AIBlockNetwork.get((ServerShip)s);
                  if (targetNetwork == null) {
                     return false;
                  } else {
                     AIVehicleBlackboard targetData = targetNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                     return targetData == null ? false : TaovTargetingUtils.isFromSameIsland(targetData, data);
                  }
               });
            }

            switch (data.targetingType) {
               case ARTILLERY_SUPPORT:
                  return false;
               case NORMAL:
                  ships.removeIf(s -> {
                     if (AIServer.MANAGER.isAI(s.getId())) {
                        AIBlockNetwork targetNetwork = AIBlockNetwork.get((ServerShip)s);
                        if (targetNetwork != null) {
                           AIVehicleBlackboard targetBlackboard = targetNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                           if (targetBlackboard != null && targetBlackboard.hired) {
                              return false;
                           }
                        }

                        return true;
                     } else {
                        return false;
                     }
                  });
                  break;
               case HIRED:
                  ships.removeIf(s -> {
                     AIBlockNetwork targetNetwork = AIBlockNetwork.get((ServerShip)s);
                     AIVehicleBlackboard targetData = targetNetwork != null ? targetNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO) : null;
                     return TaovTargetingUtils.isAllyShip((ServerShip)s, targetData, data, this.level());
                  });
                  players.removeIf(p -> TaovTargetingUtils.isAllyPlayer(data, this.level(), p));
                  break;
               case MANUAL:
               case PATROL_POINT:
               case MOVE_TO_POINT:
               case STOP:
               case FOLLOW:
                  ships.removeIf(s -> {
                     AIBlockNetwork targetNetwork = AIBlockNetwork.get((ServerShip)s);
                     AIVehicleBlackboard targetData = targetNetwork != null ? targetNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO) : null;
                     return TaovTargetingUtils.isAllyShip((ServerShip)s, targetData, data, this.level());
                  });
                  players.removeIf(p -> TaovTargetingUtils.isAllyPlayer(data, this.level(), p));
                  break;
               default:
                  ships.removeIf(s -> {
                     if (AIServer.MANAGER.isAI(s.getId())) {
                        AIBlockNetwork targetNetwork = AIBlockNetwork.get((ServerShip)s);
                        if (targetNetwork != null) {
                           AIVehicleBlackboard targetBlackboard = targetNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                           if (targetBlackboard != null && targetBlackboard.hired) {
                              return false;
                           }
                        }

                        return true;
                     } else {
                        return false;
                     }
                  });
            }
         }
      }

      this.accuracyModifier = 1.0;
      boolean skipShip = Math.random() < 0.1;
      if (!ships.isEmpty() && !skipShip) {
         if (this.mode == FireMode.ANTI_AIR) {
            List<Ship> aircrafts = new ArrayList<>();
            double selfY = this.position().y();
            ships.forEach(s -> {
               if (s.getTransform().getPositionInWorld().y() > selfY + 25.0) {
                  aircrafts.add(s);
               }
            });
            if (!aircrafts.isEmpty()) {
               Ship ship = aircrafts.get((int)((double)aircrafts.size() * Math.random()));
               this.selected.setAsShip(ship);
               return true;
            }
         }

         Ship ship = ships.get((int)((double)ships.size() * Math.random()));
         if (AIServer.MANAGER.isAI(ship.getId())) {
            this.accuracyModifier = 0.6;
         }

         TaovMod.LOGGER.debug("Cannon at {} acquired ship target {}", this.f_58858_, ship.getId());
         this.selected.setAsShip(ship);
         return true;
      } else {
         if (!players.isEmpty()) {
            ServerPlayer player = players.get((int)((double)players.size() * Math.random()));
            TaovMod.LOGGER.debug("Cannon at {} acquired player target {}", this.f_58858_, player.m_7755_().getString());
            this.selected.setAsPlayer(player);
         } else {
            TaovMod.LOGGER.debug("Cannon at {} found no target", this.f_58858_);
         }

         return false;
      }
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
         pt.x() - p.x(),
         pt.z() - p.z(),
         pt.y() - p.y() + this.aimYOffset + this.randy,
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

   protected double[] drop() {
      Vector3dc p = this.positionModel();
      Vector3dc pt = this.targetPositionLocal();
      Vector3dc vt = this.targetVelocityLocal();
      return BallisticCalculator.drop(
         0.0,
         0.0,
         0.0,
         pt.x() - p.x(),
         pt.z() - p.z(),
         pt.y() - p.y(),
         this.drop.C0d(),
         this.drop.C1d(),
         this.drop.C0f(),
         this.drop.C1f(),
         this.drop.minF(),
         this.drop.maxF(),
         this.drop.minD(),
         this.drop.maxD(),
         0.0,
         vt.x(),
         vt.z()
      );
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

         this.currentAimYaw = clampYaw(pyt[1] + this.randh);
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

   public static double rangedReloadTimeDist(double innerRange, double outerRange, double w, double minReloadTime, double maxReloadTime) {
      if (w < innerRange) {
         return minReloadTime;
      } else if (w < outerRange) {
         double factor = (w - innerRange) / (outerRange - innerRange);
         return MathUtils.lerp(factor, minReloadTime, maxReloadTime);
      } else {
         return maxReloadTime;
      }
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
            || !(Math.abs(MathUtils.angleReset(currentPitch - this.currentAimPitch)) < 3.0)) {
            callback.setCooldownTicks(20);
            return;
         }

         if (this.allyOnFireLine()) {
            callback.setCooldownTicks(10);
            return;
         }

         this.scheduleReload();
         this.triggerFire();
         TaovMod.LOGGER.debug("Cannon at {} fired", this.f_58858_);
         this.shots = this.shots < 2.0 ? this.shots + 0.1 : this.shots;
         double reloadTime;
         if (this.reloadMode == ReloadMode.RANGE_VARY) {
            reloadTime = rangedReloadTimeDist(this.maxReloadDistance, this.minReloadDistance, this.currentAimDist, this.baseReloadTime, this.maxReloadTime)
               / this.buffLevel;
         } else {
            reloadTime = this.baseReloadTime / this.buffLevel;
         }

         double spreadCoeff = (2.0 / Math.exp(this.shots) + 1.0)
            * (this.spreadCoefficient / 2.0 + this.spreadConstant * 50.0 / this.currentAimDist)
            / (0.6 + 0.4 * this.buffLevel);
         this.randh = spreadCoeff * this.accuracyModifier * (0.5 - TaovMathUtils.nextGaussian(this.sigma));
         this.randy = spreadCoeff * this.accuracyModifier * (0.5 - TaovMathUtils.nextGaussian(this.sigma)) / 6.0;
         callback.setCooldownTicks((int)(reloadTime * 20.0));
      }
   }

   private boolean allyOnFireLine() {
      if (!this.aiNetwork().isPresent()) {
         return false;
      } else {
         AIVehicleBlackboard data = this.aiNetwork().get().getAttachedData().get(TaovAISpawningUtils.AI_INFO);
         if (data == null) {
            return false;
         } else {
            this.buffLevel = data.buffLevel;
            double yawRad = Math.toRadians(this.currentAimYaw);
            double pitchRad = Math.toRadians(this.currentAimPitch);
            double cosPitch = Math.cos(pitchRad);
            Vector3d dirShip = new Vector3d(-Math.sin(yawRad) * cosPitch, Math.sin(pitchRad), Math.cos(yawRad) * cosPitch);
            Vector3d dirWorld = this.readSelf().s2wTransform().transformDirection(dirShip, new Vector3d());
            Vector3dc origin = this.position();
            Vec3 start = new Vec3(origin.x(), origin.y(), origin.z());
            Vec3 end = start.m_82520_(dirWorld.x * this.shootRange, dirWorld.y * this.shootRange, dirWorld.z * this.shootRange);
            long selfId = this.getShipOrGroundID();
            long targetId = this.selected.latestSelectedShip();

            for (Ship ship : VSGameUtilsKt.getAllShips(this.level())) {
               if (ship.getId() != selfId && ship.getId() != targetId) {
                  AIBlockNetwork targetNetwork = AIBlockNetwork.get((ServerShip)ship);
                  AIVehicleBlackboard targetData = targetNetwork != null ? targetNetwork.getAttachedData().get(TaovAISpawningUtils.AI_INFO) : null;
                  if (TaovTargetingUtils.isAllyShip((ServerShip)ship, targetData, data, this.level())) {
                     AABB allyBox = TaovMathUtils.toAABB(ship.getWorldAABB());
                     if (TaovMathUtils.segmentIntersectsAABB(allyBox, start, end)) {
                        return true;
                     }
                  }
               }
            }

            return false;
         }
      }
   }

   public void validateTarget() {
      if (this.selected.isRemoved() || this.selected.position().distance(this.position()) > this.shootRange) {
         this.selected.clear();
      }
   }

   public void scheduleReload() {
      ItemStack slot0 = this.inventory.m_8020_(0);
      ItemStack slot1 = this.inventory.m_8020_(1);
      if (!slot0.m_41619_()) {
         this.reloadCannon(slot0.m_41777_());
      }

      if (!slot1.m_41619_()) {
         this.reloadCannon(slot1.m_41777_());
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
      this.validateTarget();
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

   public double sigma() {
      return this.sigma;
   }

   public void setSigma(double sigma) {
      this.sigma = sigma;
   }

   public double spreadCoefficient() {
      return this.spreadCoefficient;
   }

   public void setSpreadCoefficient(double spreadCoefficient) {
      this.spreadCoefficient = spreadCoefficient;
   }

   public double spreadConstant() {
      return this.spreadConstant;
   }

   public void setSpreadConstant(double spreadConstant) {
      this.spreadConstant = spreadConstant;
   }

   public ReloadMode getReloadMode() {
      return this.reloadMode;
   }

   public void setReloadMode(ReloadMode reloadMode) {
      this.reloadMode = reloadMode;
   }

   public double baseReloadTime() {
      return this.baseReloadTime;
   }

   public void setBaseReloadTime(double baseReloadTime) {
      this.baseReloadTime = baseReloadTime;
   }

   public double maxReloadTime() {
      return this.maxReloadTime;
   }

   public void setMaxReloadTime(double maxReloadTime) {
      this.maxReloadTime = maxReloadTime;
   }

   public double maxReloadDistance() {
      return this.maxReloadDistance;
   }

   public void setMaxReloadDistance(double maxReloadDistance) {
      this.maxReloadDistance = maxReloadDistance;
   }

   public double minReloadDistance() {
      return this.minReloadDistance;
   }

   public void setMinReloadDistance(double minReloadDistance) {
      this.minReloadDistance = minReloadDistance;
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

   public void setInventory(CompoundTag inventory) {
      this.inventory.deserializeNBT(inventory);
   }

   public CompoundTag getInventory() {
      return this.inventory.serializeNBT();
   }

   public void insertItem(ItemStack stack, int slot) {
      this.inventory.setStackInSlot(slot, stack);
   }

   public void clearItem(int slot) {
      this.inventory.setStackInSlot(slot, ItemStack.f_41583_);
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

   public double getAimYOffset() {
      return this.aimYOffset;
   }

   public void setAimYOffset(double aimYOffset) {
      this.aimYOffset = aimYOffset;
   }
}
