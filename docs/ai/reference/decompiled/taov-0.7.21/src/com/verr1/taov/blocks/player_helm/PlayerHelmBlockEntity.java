package com.verr1.taov.blocks.player_helm;

import com.cainiao1053.cbcmoreshells.index.CBCMSSoundEvents;
import com.simibubi.create.foundation.item.SmartInventory;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.Config;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.ai.context.naval.v1.INavalControlContext;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.peripherals.PlayerHelmPlant;
import com.verr1.taov.foundation.vs.attachments.AIManagerForceInducer;
import com.verr1.taov.foundation.vs.attachments.FloaterAttachment;
import com.verr1.taov.foundation.vs.attachments.PlayerHelmForceInducer;
import com.verr1.taov.foundation.vs.contexts.LogicalPlayerHelm;
import com.verr1.taov.items.player_helm.PlayerHelmCommandItem;
import com.verr1.taov.items.player_helm.PlayerHelmUpdateItem;
import com.verr1.taov.util.TaovBiomeUtil;
import com.verr1.taov.util.VariableTicker;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;

public class PlayerHelmBlockEntity extends TaovBlockEntityBase implements IPlant, INavalControlContext {
   public static final Consumer<Double> EMPTY = d -> {
   };
   protected final VariableTicker updateWorker = new VariableTicker(this::scheduleUpdate);
   protected final VariableTicker counterWorker = new VariableTicker(this::scheduleCount);
   protected double thrust = 0.0;
   protected double pivot = 0.0;
   protected double maxThrust = 0.0;
   protected double maxPivot = 0.0;
   protected boolean thrustShiftMode = false;
   protected int gear = 0;
   protected int commandCooldown = 18;
   protected int activationLeft = -1;
   protected final PlayerHelmControlProperty property = new PlayerHelmControlProperty();
   protected final PlayerHelmPlant plant = new PlayerHelmPlant(this);
   protected SmartInventory upgrade = new SmartInventory(2, this);
   protected final PlayerHelmControlContext context = new PlayerHelmControlContext();

   public PlayerHelmBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerDouble(this::thrust, this::setThrust, TaovNetKeys.THRUST);
      this.registerDouble(this::pivot, this::setPivot, TaovNetKeys.PIVOT);
      this.registerDouble(this::actualDrive, EMPTY, TaovNetKeys.LERPED_THRUST);
      this.registerDouble(this::actualPivot, EMPTY, TaovNetKeys.LERPED_PIVOT);
      this.registerDouble(() -> this.context.lerpedCoupledPivot(this.property.fwdCoupleRatio), EMPTY, TaovNetKeys.COUPLED_PIVOT);
      this.registerDouble(this::actualFwdVel, EMPTY, TaovNetKeys.FWD);
      this.registerDouble(this::actualPvtOmg, EMPTY, TaovNetKeys.PVT);
      this.registerDouble(this::rotDamp, this::setRotDamp, TaovNetKeys.ROT_DAMP);
      this.registerDouble(this::pivotDrive, this::setPivotDrive, TaovNetKeys.ROT_PIVOT_DRIVE);
      this.registerDouble(this::rotStabDrive, this::setRotStabDrive, TaovNetKeys.ROT_STAB_DRIVE);
      this.registerDouble(this::fwdDriveDrive, this::setFwdDriveDrive, TaovNetKeys.FWD_DRIVE_DRIVE);
      this.registerDouble(this::fwdDamp, this::setFwdDamp, TaovNetKeys.FWD_DAMP);
      this.registerDouble(this::fwdCoupleRatio, this::setFwdCoupleRatio, TaovNetKeys.FWD_COUPLE_RATIO);
      this.registerDouble(this::cruiseMaxAcceleration, this::setCruiseMaxAcceleration, TaovNetKeys.CRUISE_MAX_ACC);
      this.registerDouble(this::cruiseMaxAngularAcceleration, this::setCruiseMaxAngularAcceleration, TaovNetKeys.CRUISE_MAX_OMEGA);
      this.registerDouble(this::cruiseAccelerationRate, this::setCruiseAccelerationRate, TaovNetKeys.CRUISE_ACC_RATE);
      this.registerDouble(this::cruiseAngularAccelerationRate, this::setCruiseAngularAccelerationRate, TaovNetKeys.CRUISE_OMEGA_RATE);
      this.registerDouble(this::maxThrust, this::setMaxThrust, TaovNetKeys.MAX_THRUST);
      this.registerDouble(this::maxPivot, this::setMaxPivot, TaovNetKeys.MAX_PIVOT);
      this.registerBoolean(this::thrustShiftMode, this::setThrustShiftMode, TaovNetKeys.THRUST_SHIFT_MODE);
      this.registerSynchronizable(this::gear, this::setGear, SerializeUtils.INT, TaovNetKeys.GEAR);
      this.registerSynchronizable(this::getCommandCooldown, this::setCommandCooldown, SerializeUtils.INT, TaovNetKeys.COMMAND_COOLDOWN);
      this.registerSynchronizable(this::getUpgrade, this::setUpgrade, SerializeUtils.UNIT, TaovNetKeys.UPGRADE);
      this.panel().registerUnit(TaovNetKeys.UPDATE_SHIP_STATS, this::updateShipStats);
      this.lazyTickRate = 6;
   }

   protected double actualFwdVel() {
      return this.readSelf().velocity().dot(this.front());
   }

   protected double actualPvtOmg() {
      return this.readSelf().omega().dot(this.up());
   }

   public LogicalPlayerHelm getLogical() {
      return new LogicalPlayerHelm(this.frontLocal(), this.thrust(), this.pivot(), this.maxThrust(), this.maxPivot(), this.context, this.property);
   }

   public void setHelmThrustOutput(double thrust) {
      this.setThrust(thrust * this.maxThrust());
   }

   public void setHelmPivotOutput(double pivot) {
      this.setPivot(pivot * this.maxPivot());
   }

   public double gearUp() {
      int currentGear = this.gear();
      if (++currentGear > 4) {
         currentGear = 4;
      } else {
         this.level().m_5594_(null, this.m_58899_(), SoundEvents.f_11669_, SoundSource.NEUTRAL, 2.0F, 0.8F + (float)currentGear * 0.1F);
      }

      this.setGear(currentGear);
      return (double)currentGear / 4.0;
   }

   public double gearDown() {
      int currentGear = this.gear();
      if (--currentGear < -1) {
         currentGear = -1;
      } else {
         this.level().m_5594_(null, this.m_58899_(), SoundEvents.f_11669_, SoundSource.NEUTRAL, 2.0F, 0.8F + (float)currentGear * 0.1F);
      }

      if ((double)Math.abs(currentGear) < 0.05) {
         this.level().m_5594_(null, this.m_58899_(), CBCMSSoundEvents.SERVICEBELL.getMainEvent(), SoundSource.NEUTRAL, 2.0F, 2.0F);
      }

      this.setGear(currentGear);
      return (double)currentGear / 4.0;
   }

   public void onLoad() {
      super.onLoad();
      if (!this.f_58857_.f_46443_) {
         ServerShip lsShip = this.getLoadedServerShip();
         if (lsShip != null) {
            FloaterAttachment attachment = FloaterAttachment.getOrCreate(lsShip);
            attachment.refresh();
         }
      }
   }

   public void scheduleUpdate(VariableTicker.TickCallback callback) {
      callback.setCooldownTicks(100);
      this.updateShipStats();
   }

   protected double[] lengthAndWidth(AABBic box) {
      double xDiff = (double)(box.maxX() - box.minX());
      double zDiff = (double)(box.maxZ() - box.minZ());
      Direction facing = (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_);
      return facing.m_122434_() == Axis.Z ? new double[]{zDiff, xDiff} : new double[]{xDiff, zDiff};
   }

   protected void updateRollStats(Ship selfShip) {
      if (!(Boolean)Config.DO_PENDULUM.get()) {
         this.setRollAmplitude(0.0);
         this.property.rollPeriod = 20.0;
      } else {
         AABBic box = selfShip.getShipAABB();
         if (box != null) {
            double[] lengthWidth = this.lengthAndWidth(box);
            double length = Math.max(lengthWidth[0], 4.0);
            double width = Math.max(lengthWidth[1], 3.0);
            double height = (double)Math.max(box.maxY() - box.minY(), 1);
            double comY = selfShip.getTransform().getPositionInShip().y();
            double kgAbs = MathUtils.clamp(comY - (double)box.minY(), 0.5, height);
            double kgRel = kgAbs / width;
            Vector3dc posW = selfShip.getTransform().getPositionInWorld();
            BlockPos bottomBp = new BlockPos((int)posW.x(), (int)(posW.y() - kgAbs), (int)posW.z());
            if (this.level().m_6425_(bottomBp).m_76178_()) {
               this.setRollAmplitude(0.0);
               this.property.rollPeriod = 20.0;
            } else {
               double draft = Math.max(this.readSelf().mass() / (1000.0 * length * width * 0.85), 0.2);
               double tau = MathUtils.clamp(0.22 * Math.sqrt(draft / 1.8), 0.12, 0.45);
               double stability = Math.max(0.5 * tau + 1.0 / (12.0 * tau) - 0.75 * kgRel, 0.015);
               double damping = this.computeRollDamping(length, width, tau, kgRel);
               double dampingFactor = MathUtils.clamp(this.property.refRollDamping / damping, 0.6, 1.5);
               double stiffnessFactor = MathUtils.clamp(Math.pow(this.property.refStability / stability, 0.6), 0.35, 2.5);
               double amplitude = this.property.refRollAmplitude * stiffnessFactor * dampingFactor * this.getEnvironmentalCoef(this.level(), this.position());
               double gyradius = Math.hypot(0.34 * width, 0.45 * kgAbs);
               double period = 2.0071 * gyradius / Math.sqrt(stability * width);
               this.property.rollPeriod = MathUtils.clamp(period, 4.0, 20.0);
               this.setRollAmplitude(MathUtils.clamp(amplitude, 0.5, 15.0));
            }
         }
      }
   }

   protected double computeRollDamping(double length, double width, double tau, double kgRel) {
      double hull = 0.045 * Math.sqrt(tau / 0.22);
      double eddy = 0.03 * Math.min(length / (width * 6.0), 1.5);
      double gravity = 0.025 * (1.0 - Math.min(kgRel / 0.9, 1.0));
      return MathUtils.clamp(hull + eddy + gravity, 0.04, 0.22);
   }

   public void updateShipStats() {
      Ship selfShip = this.getShipOn();
      if (selfShip != null) {
         ServerShip ship = this.getLoadedServerShip();
         if (ship != null) {
            FloaterAttachment.getOrCreate(ship);
         }

         this.updateRollStats(selfShip);
         if (!(this.level().m_7702_(this.m_58899_().m_7495_()) instanceof PlayerHelmKineticPortalBlockEntity phbe)) {
            this.resetPower();
         } else {
            double mass = this.readSelf().mass() / 1000.0;
            if (mass < 800.0) {
               mass = 800.0;
            }

            double stress = (double)Math.abs(phbe.calculateStressApplied() * phbe.getSpeed());
            if (stress < 4096.0) {
               this.resetPower();
            } else {
               AABBic box = selfShip.getShipAABB();
               if (box != null) {
                  double[] lengthWidth = this.lengthAndWidth(box);
                  double length = lengthWidth[0];
                  double width = lengthWidth[1];
                  if (length < 32.0) {
                     length = 32.0;
                  }

                  if (width < 9.0) {
                     width = 9.0;
                  }

                  double powerFactor = Math.pow(stress / 2.0, 0.8) / mass;
                  double lengthPenalty = Math.sqrt(length / 64.0);
                  double widthPenalty = Math.sqrt(width / 15.0);
                  double scaleRatio = length / width;
                  double scaleRatioPenalty = this.getScaleRatioPenalty(scaleRatio);
                  double thrustModifier = 1.0;
                  double accelModifier = 1.0;
                  double accelRateModifier = 1.0;
                  double pivotSwitchTimeModifier = 1.0;
                  if (!this.upgrade.getStackInSlot(0).m_41619_() && this.upgrade.getStackInSlot(0).m_41720_() instanceof PlayerHelmUpdateItem upgradeItem) {
                     thrustModifier = upgradeItem.getThrustModifier();
                     accelModifier = upgradeItem.getAccelModifier();
                     accelRateModifier = upgradeItem.getAccelRateModifier();
                     pivotSwitchTimeModifier = upgradeItem.getPivotSwitchTimeModifier();
                  }

                  if (this.activationLeft > 0 && this.upgrade.getStackInSlot(1).m_41720_() instanceof PlayerHelmCommandItem phci) {
                     thrustModifier += phci.getThrustModifier();
                     accelModifier += phci.getAccelModifier();
                     accelRateModifier += phci.getAccelRateModifier();
                     pivotSwitchTimeModifier += phci.getPivotSwitchTimeModifier();
                  } else {
                     AIManagerForceInducer inducer = AIManagerForceInducer.getOrCreate(ship);
                     inducer.setExplosionResistanceNerf(1.0);
                  }

                  double thrustEval = 9.6 * powerFactor / ((widthPenalty - 1.0) / 1.1 + 1.0) / ((lengthPenalty - 1.0) / 2.0 + 1.0) * thrustModifier + 3.0;
                  double pivotEval = 0.86 / ((widthPenalty - 1.0) / 1.7 + 1.0) / ((lengthPenalty - 1.0) / 1.1 + 1.0) * scaleRatioPenalty;
                  double accelEval = 0.45 * powerFactor / (widthPenalty - 1.0 + 1.0) * accelModifier;
                  double accelRateEval = 2.0 * accelEval / thrustEval * accelRateModifier;
                  double pivotSwitchTime = 13.5 / powerFactor * pivotSwitchTimeModifier;
                  if (pivotSwitchTime < 2.5) {
                     pivotSwitchTime = 2.5;
                  }

                  if (thrustEval > 28.0 * thrustModifier) {
                     thrustEval = 28.0 * thrustModifier;
                  }

                  Vector3dc pos = this.position();
                  Vector3d posV3dc = new Vector3d();
                  selfShip.getShipToWorld().transformPosition(this.position(), posV3dc);
                  double height_penalty = 20.0 / (20.0 + MathUtils.relu(this.height() - 120.0));
                  thrustEval *= height_penalty;
                  accelEval *= height_penalty;
                  pivotSwitchTime /= height_penalty;
                  if (!this.level().m_6425_(new BlockPos((int)pos.x(), (int)pos.y(), (int)pos.z())).m_76178_()) {
                     thrustEval *= 0.33;
                     accelEval *= 0.33;
                     pivotSwitchTime *= 3.0;
                  }

                  double pivotAccelEval = pivotEval / pivotSwitchTime;
                  this.setMaxThrust(thrustEval);
                  this.setMaxPivot(pivotEval);
                  this.setCruiseMaxAcceleration(accelEval);
                  this.setCruiseAccelerationRate(accelRateEval);
                  this.setCruiseMaxAngularAcceleration(pivotAccelEval);
                  if (this.gear > 0) {
                     this.setThrust((double)this.gear / 4.0 * this.maxThrust());
                  }
               }
            }
         }
      }
   }

   public double getEnvironmentalCoef(ServerLevel level, Vector3d pos) {
      BlockPos bp = new BlockPos((int)pos.x, (int)pos.y, (int)pos.z);
      float continentless = Math.max(-TaovBiomeUtil.getContinentalness(level, bp), 0.0F);
      double coef = 1.3 * (double)continentless + 0.05;
      if (level.m_46470_()) {
         coef *= 1.45;
      } else if (level.m_46471_()) {
         coef *= 1.2;
      }

      return coef;
   }

   public double getScaleRatioPenalty(double ratio) {
      if (ratio > 6.0) {
         return 10.5 / ratio;
      } else {
         return ratio > 1.25 ? ratio / 3.43 : 0.0;
      }
   }

   public void scheduleCount(VariableTicker.TickCallback callback) {
      callback.setCooldownTicks(100);
      if (this.activationLeft > 0) {
         this.activationLeft--;
         if (this.activationLeft == 0) {
            this.updateShipStats();
            ServerShip ship = (ServerShip)this.getShipOn();
            if (ship != null) {
               AIManagerForceInducer inducer = AIManagerForceInducer.getOrCreate(ship);
               inducer.setExplosionResistanceNerf(1.0);
            }
         }
      }

      if (this.commandCooldown > 0) {
         this.commandCooldown--;
      }
   }

   public boolean insertItem(ItemStack stack) {
      return this.insertItem(stack, 0);
   }

   public ItemStack extractItem() {
      return this.extractItem(0);
   }

   public boolean insertItem(ItemStack stack, int slot) {
      if (!this.upgrade.getStackInSlot(slot).m_41619_()) {
         return false;
      } else {
         this.upgrade.insertItem(slot, stack, false);
         this.m_6596_();
         if (this.f_58857_ instanceof ServerLevel sl) {
            sl.m_7260_(this.f_58858_, this.m_58900_(), this.m_58900_(), 3);
         }

         return true;
      }
   }

   public ItemStack extractItem(int slot) {
      ItemStack out = this.upgrade.extractItem(slot, 1, false);
      this.m_6596_();
      if (this.f_58857_ instanceof ServerLevel sl) {
         sl.m_7260_(this.f_58858_, this.m_58900_(), this.m_58900_(), 3);
      }

      return out;
   }

   public void activateCommand() {
      if (this.commandCooldown <= 0 && this.activationLeft <= 0) {
         ItemStack stack = this.upgrade.getStackInSlot(1);
         if (stack.m_41720_() instanceof PlayerHelmCommandItem phci) {
            this.activationLeft = phci.getActivationTime();
            this.commandCooldown = phci.getCooldownTime() + phci.getActivationTime();
            this.updateShipStats();
            ServerShip ship = (ServerShip)this.getShipOn();
            if (ship != null) {
               AIManagerForceInducer inducer = AIManagerForceInducer.getOrCreate(ship);
               inducer.setExplosionResistanceNerf(phci.getExplosionResistanceModifier());
            }

            this.level().m_5594_(null, this.m_58899_(), SoundEvents.f_11705_, SoundSource.AMBIENT, 4.0F, 0.7F);
         }
      }
   }

   public void refreshFloater() {
      if (!this.level().f_46443_) {
         Ship ship = this.getShipOn();
         if (ship != null) {
            FloaterAttachment attachment = FloaterAttachment.getOrCreate((ServerShip)ship);
            int floaters = 0;
            AABBic aabb = ship.getShipAABB();
            if (aabb != null) {
               int minCX = aabb.minX() >> 4;
               int maxCX = aabb.maxX() >> 4;
               int minCZ = aabb.minZ() >> 4;
               int maxCZ = aabb.maxZ() >> 4;
               int minSY = aabb.minY() >> 4;
               int maxSY = aabb.maxY() >> 4;

               for (int cx = minCX; cx <= maxCX; cx++) {
                  for (int cz = minCZ; cz <= maxCZ; cz++) {
                     LevelChunk chunk = this.f_58857_.m_6325_(cx, cz);
                     int blockMinX = Math.max(cx << 4, aabb.minX());
                     int blockMaxX = Math.min((cx << 4) + 15, aabb.maxX());
                     int blockMinZ = Math.max(cz << 4, aabb.minZ());
                     int blockMaxZ = Math.min((cz << 4) + 15, aabb.maxZ());

                     for (int sy = minSY; sy <= maxSY; sy++) {
                        LevelChunkSection section = chunk.m_183278_(chunk.m_151564_(sy << 4));
                        int blockMinY = Math.max(sy << 4, aabb.minY());
                        int blockMaxY = Math.min((sy << 4) + 15, aabb.maxY());

                        for (int x = blockMinX; x <= blockMaxX; x++) {
                           for (int z = blockMinZ; z <= blockMaxZ; z++) {
                              for (int y = blockMinY; y <= blockMaxY; y++) {
                                 BlockState state = section.m_62982_(x & 15, y & 15, z & 15);
                                 new BlockPos(x, y, z);
                                 if (!state.m_60795_() && state.m_60734_() instanceof PlayerHelmFloaterBlock) {
                                    floaters++;
                                 }
                              }
                           }
                        }
                     }
                  }
               }

               attachment.setFloater(floaters);
            }
         }
      }
   }

   public void resetPower() {
      this.maxThrust = 0.0;
      this.maxPivot = 0.0;
      this.thrust = 0.0;
      this.pivot = 0.0;
      this.setCruiseMaxAcceleration(0.5);
      this.setCruiseAccelerationRate(0.1);
   }

   public void executeOnRemove() {
      ServerShip ship = (ServerShip)this.getShipOn();
      if (ship != null) {
         AIManagerForceInducer inducer = AIManagerForceInducer.getOrCreate(ship);
         inducer.setExplosionResistanceNerf(1.0);
      }
   }

   public void tickServer() {
      super.tickServer();
      this.counterWorker.tick();
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.updateWorker.tick();
      this.syncInducer(PlayerHelmForceInducer::getOrCreate, this::getLogical);
   }

   public void setRollAmplitude(double amplitude) {
      this.context.rollAmplitude = amplitude;
   }

   public double rollAmplitude() {
      return this.context.rollAmplitude;
   }

   public double thrust() {
      return this.thrust;
   }

   @Override
   public void setThrust(double thrust) {
      this.thrust = thrust;
   }

   public double pivot() {
      return this.pivot;
   }

   @Override
   public void setPivot(double pivot) {
      this.pivot = pivot;
   }

   public void setRotDamp(double val) {
      this.property.rotDamp = -Math.max(0.0, val);
   }

   public double rotDamp() {
      return -this.property.rotDamp;
   }

   public void setPivotDrive(double val) {
      this.property.rotPivotDrive = Math.max(0.0, val);
   }

   public double pivotDrive() {
      return this.property.rotPivotDrive;
   }

   public double cruiseAccelerationRate() {
      return this.property.cruiseAccelerationRate;
   }

   public void setCruiseAccelerationRate(double cruiseAccelerationRate) {
      this.property.cruiseAccelerationRate = cruiseAccelerationRate;
   }

   public double cruiseMaxAcceleration() {
      return this.property.cruiseMaxAcceleration;
   }

   public void setCruiseMaxAcceleration(double cruiseMaxAcceleration) {
      this.property.cruiseMaxAcceleration = cruiseMaxAcceleration;
   }

   public double cruiseAngularAccelerationRate() {
      return this.property.cruiseAngularAccelerationRate;
   }

   public void setCruiseAngularAccelerationRate(double cruiseAngularAccelerationRate) {
      this.property.cruiseAngularAccelerationRate = cruiseAngularAccelerationRate;
   }

   public double cruiseMaxAngularAcceleration() {
      return this.property.cruiseMaxAngularAcceleration;
   }

   public void setCruiseMaxAngularAcceleration(double cruiseMaxAngularAcceleration) {
      this.property.cruiseMaxAngularAcceleration = cruiseMaxAngularAcceleration;
   }

   public double rotStabDrive() {
      return this.property.rotStabDrive;
   }

   public void setRotStabDrive(double val) {
      this.property.rotStabDrive = Math.max(0.0, val);
   }

   public double fwdDriveDrive() {
      return this.property.fwdThrustDrive;
   }

   public void setFwdDriveDrive(double val) {
      this.property.fwdThrustDrive = Math.max(0.0, val);
   }

   public double fwdDamp() {
      return -this.property.fwdDamp;
   }

   public void setFwdDamp(double val) {
      this.property.fwdDamp = -Math.abs(val);
   }

   public double fwdCoupleRatio() {
      return this.property.fwdCoupleRatio;
   }

   public void setFwdCoupleRatio(double val) {
      this.property.fwdCoupleRatio = val;
   }

   @NotNull
   public NamedComponent plant() {
      return this.plant;
   }

   public double actualDrive() {
      return this.context.lerpedThrust;
   }

   public double actualPivot() {
      return this.context.lerpedPivot;
   }

   public double maxThrust() {
      return this.maxThrust;
   }

   public void setMaxThrust(double thrust) {
      this.maxThrust = thrust;
   }

   public double maxPivot() {
      return this.maxPivot;
   }

   public void setMaxPivot(double pivot) {
      this.maxPivot = pivot;
   }

   public boolean thrustShiftMode() {
      return this.thrustShiftMode;
   }

   public void setThrustShiftMode(boolean thrustShiftMode) {
      this.thrustShiftMode = thrustShiftMode;
   }

   public int gear() {
      return this.gear;
   }

   public void setGear(int gear) {
      this.gear = gear;
   }

   public void setUpgrade(CompoundTag inventory) {
      this.upgrade.deserializeNBT(inventory);
      if (this.upgrade.getSlots() < 2) {
         SmartInventory newInv = new SmartInventory(2, this);
         newInv.setStackInSlot(0, this.upgrade.getStackInSlot(0));
         this.upgrade = newInv;
      }
   }

   public CompoundTag getUpgrade() {
      return this.upgrade.serializeNBT();
   }

   public int getCommandCooldown() {
      return this.commandCooldown;
   }

   public void setCommandCooldown(int commandCooldown) {
      this.commandCooldown = commandCooldown;
   }

   public double getActualSpeed() {
      return this.context.lerpedThrust;
   }
}
