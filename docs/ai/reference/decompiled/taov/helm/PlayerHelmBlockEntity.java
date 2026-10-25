package com.verr1.taov.blocks.player_helm;

import com.cainiao1053.cbcmoreshells.index.CBCMSSoundEvents;
import com.simibubi.create.foundation.item.SmartInventory;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.blocks.player_helm.PlayerHelmBlockEntity.1;
import com.verr1.taov.foundation.ai.context.naval.v1.INavalControlContext;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.peripherals.PlayerHelmPlant;
import com.verr1.taov.foundation.vs.attachments.FloaterAttachment;
import com.verr1.taov.foundation.vs.attachments.PlayerHelmForceInducer;
import com.verr1.taov.foundation.vs.contexts.LogicalPlayerHelm;
import com.verr1.taov.items.player_helm.PlayerHelmUpdateItem;
import com.verr1.taov.util.VariableTicker;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;

public class PlayerHelmBlockEntity extends TaovBlockEntityBase implements IPlant, INavalControlContext {
   public static final Consumer<Double> EMPTY = (d) -> {
   };
   protected final VariableTicker updateWorker = new VariableTicker(this::scheduleUpdate);
   protected double thrust = (double)0.0F;
   protected double pivot = (double)0.0F;
   protected double maxThrust = (double)0.0F;
   protected double maxPivot = (double)0.0F;
   protected boolean thrustShiftMode = false;
   protected int gear = 0;
   protected final PlayerHelmControlProperty property = new PlayerHelmControlProperty();
   protected final PlayerHelmPlant plant = new PlayerHelmPlant(this);
   protected SmartInventory upgrade = new SmartInventory(1, this);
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
      this.registerInt(this::gear, this::setGear, TaovNetKeys.GEAR);
      this.panel().registerUnit(TaovNetKeys.UPDATE_SHIP_STATS, this::updateShipStats);
      this.buildRegistry(TaovNetKeys.UPGRADE).withBasic(SerializePort.of(this::getUpgrade, this::setUpgrade, SerializeUtils.UNIT)).withClient((ClientBuffer)ClientBuffer.UNIT.get()).register();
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
      ++currentGear;
      if (currentGear > 4) {
         currentGear = 4;
      } else {
         this.level().m_5594_((Player)null, this.m_58899_(), SoundEvents.f_11669_, SoundSource.NEUTRAL, 2.0F, 0.8F + (float)currentGear * 0.1F);
      }

      this.setGear(currentGear);
      return (double)currentGear / (double)4.0F;
   }

   public double gearDown() {
      int currentGear = this.gear();
      --currentGear;
      if (currentGear < -1) {
         currentGear = -1;
      } else {
         this.level().m_5594_((Player)null, this.m_58899_(), SoundEvents.f_11669_, SoundSource.NEUTRAL, 2.0F, 0.8F + (float)currentGear * 0.1F);
      }

      if ((double)Math.abs(currentGear) < 0.05) {
         this.level().m_5594_((Player)null, this.m_58899_(), CBCMSSoundEvents.SERVICEBELL.getMainEvent(), SoundSource.NEUTRAL, 2.0F, 2.0F);
      }

      this.setGear(currentGear);
      return (double)currentGear / (double)4.0F;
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

   public void updateShipStats() {
      Ship selfShip = this.getShipOn();
      if (selfShip != null) {
         ServerShip ship = this.getLoadedServerShip();
         if (ship != null) {
            FloaterAttachment.getOrCreate(ship);
         }

         BlockEntity be = this.level().m_7702_(this.m_58899_().m_7495_());
         if (be instanceof PlayerHelmKineticPortalBlockEntity) {
            PlayerHelmKineticPortalBlockEntity phbe = (PlayerHelmKineticPortalBlockEntity)be;
            double mass = this.readSelf().mass() / (double)1000.0F;
            if (mass < (double)800.0F) {
               mass = (double)800.0F;
            }

            double stress = (double)Math.abs(phbe.calculateStressApplied() * phbe.getSpeed());
            if (stress < (double)4096.0F) {
               this.resetPower();
            } else {
               AABBic box = selfShip.getShipAABB();
               if (box != null) {
                  double xDiff = (double)(box.maxX() - box.minX());
                  double zDiff = (double)(box.maxZ() - box.minZ());
                  Direction facing = (Direction)this.m_58900_().m_61143_(BlockStateProperties.f_61374_);
                  double length;
                  double width;
                  switch (1.$SwitchMap$net$minecraft$core$Direction$Axis[facing.m_122434_().ordinal()]) {
                     case 1:
                        length = xDiff;
                        width = zDiff;
                        break;
                     case 2:
                        length = zDiff;
                        width = xDiff;
                        break;
                     default:
                        length = xDiff;
                        width = zDiff;
                  }

                  if (length < (double)32.0F) {
                     length = (double)32.0F;
                  }

                  if (width < (double)9.0F) {
                     width = (double)9.0F;
                  }

                  double powerFactor = Math.pow(stress / (double)2.0F, 0.8) / mass;
                  double lengthPenalty = Math.sqrt(length / (double)64.0F);
                  double widthPenalty = Math.sqrt(width / (double)15.0F);
                  double scaleRatio = length / width;
                  double scaleRatioPenalty = this.getScaleRatioPenalty(scaleRatio);
                  double thrustModifier = (double)1.0F;
                  double accelModifier = (double)1.0F;
                  double accelRateModifier = (double)1.0F;
                  double pivotSwitchTimeModifier = (double)1.0F;
                  if (!this.upgrade.getStackInSlot(0).m_41619_()) {
                     Item var38 = this.upgrade.getStackInSlot(0).m_41720_();
                     if (var38 instanceof PlayerHelmUpdateItem) {
                        PlayerHelmUpdateItem upgradeItem = (PlayerHelmUpdateItem)var38;
                        thrustModifier = upgradeItem.getThrustModifier();
                        accelModifier = upgradeItem.getAccelModifier();
                        accelRateModifier = upgradeItem.getAccelRateModifier();
                        pivotSwitchTimeModifier = upgradeItem.getPivotSwitchTimeModifier();
                     }
                  }

                  double thrustEval = 9.1 * powerFactor / ((widthPenalty - (double)1.0F) / 1.1 + (double)1.0F) / ((lengthPenalty - (double)1.0F) / (double)2.0F + (double)1.0F) * thrustModifier + (double)3.0F;
                  double pivotEval = 0.86 / ((widthPenalty - (double)1.0F) / 1.7 + (double)1.0F) / ((lengthPenalty - (double)1.0F) / 1.1 + (double)1.0F) * scaleRatioPenalty;
                  double accelEval = 0.45 * powerFactor / (widthPenalty - (double)1.0F + (double)1.0F) * accelModifier;
                  double accelRateEval = (double)2.0F * accelEval / thrustEval * accelRateModifier;
                  double pivotSwitchTime = (double)13.5F / powerFactor * pivotSwitchTimeModifier;
                  if (pivotSwitchTime < (double)2.5F) {
                     pivotSwitchTime = (double)2.5F;
                  }

                  if (thrustEval > (double)28.0F * thrustModifier) {
                     thrustEval = (double)28.0F * thrustModifier;
                  }

                  Vector3dc pos = this.position();
                  Vector3d posV3dc = new Vector3d();
                  selfShip.getShipToWorld().transformPosition(this.position(), posV3dc);
                  double height_penalty = (double)20.0F / ((double)20.0F + MathUtils.relu(this.height() - (double)120.0F));
                  thrustEval *= height_penalty;
                  accelEval *= height_penalty;
                  pivotSwitchTime /= height_penalty;
                  if (!this.level().m_6425_(new BlockPos((int)pos.x(), (int)pos.y(), (int)pos.z())).m_76178_()) {
                     thrustEval *= 0.33;
                     accelEval *= 0.33;
                     pivotSwitchTime *= (double)3.0F;
                  }

                  double pivotAccelEval = pivotEval / pivotSwitchTime;
                  this.setMaxThrust(thrustEval);
                  this.setMaxPivot(pivotEval);
                  this.setCruiseMaxAcceleration(accelEval);
                  this.setCruiseAccelerationRate(accelRateEval);
                  this.setCruiseMaxAngularAcceleration(pivotAccelEval);
               }
            }
         } else {
            this.resetPower();
         }
      }
   }

   public double getScaleRatioPenalty(double ratio) {
      if (ratio > (double)6.0F) {
         return (double)10.5F / ratio;
      } else {
         return ratio > (double)1.25F ? ratio / 3.43 : (double)0.0F;
      }
   }

   public boolean insertItem(ItemStack stack) {
      if (!this.upgrade.getStackInSlot(0).m_41619_()) {
         return false;
      } else {
         this.upgrade.insertItem(0, stack, false);
         this.m_6596_();
         Level var3 = this.f_58857_;
         if (var3 instanceof ServerLevel) {
            ServerLevel sl = (ServerLevel)var3;
            sl.m_7260_(this.f_58858_, this.m_58900_(), this.m_58900_(), 3);
         }

         return true;
      }
   }

   public ItemStack extractItem() {
      ItemStack out = this.upgrade.extractItem(0, 1, false);
      this.m_6596_();
      Level var3 = this.f_58857_;
      if (var3 instanceof ServerLevel sl) {
         sl.m_7260_(this.f_58858_, this.m_58900_(), this.m_58900_(), 3);
      }

      return out;
   }

   public void resetPower() {
      this.maxThrust = (double)0.0F;
      this.maxPivot = (double)0.0F;
      this.thrust = (double)0.0F;
      this.pivot = (double)0.0F;
      this.setCruiseMaxAcceleration((double)0.5F);
      this.setCruiseAccelerationRate(0.1);
   }

   public void lazyTickServer() {
      super.lazyTickServer();
      this.updateWorker.tick();
      this.syncInducer(PlayerHelmForceInducer::getOrCreate, this::getLogical);
   }

   public double thrust() {
      return this.thrust;
   }

   public void setThrust(double thrust) {
      this.thrust = thrust;
   }

   public double pivot() {
      return this.pivot;
   }

   public void setPivot(double pivot) {
      this.pivot = pivot;
   }

   public void setRotDamp(double val) {
      this.property.rotDamp = -Math.max((double)0.0F, val);
   }

   public double rotDamp() {
      return -this.property.rotDamp;
   }

   public void setPivotDrive(double val) {
      this.property.rotPivotDrive = Math.max((double)0.0F, val);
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
      this.property.rotStabDrive = Math.max((double)0.0F, val);
   }

   public double fwdDriveDrive() {
      return this.property.fwdThrustDrive;
   }

   public void setFwdDriveDrive(double val) {
      this.property.fwdThrustDrive = Math.max((double)0.0F, val);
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

   public @NotNull NamedComponent plant() {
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
   }

   public CompoundTag getUpgrade() {
      return this.upgrade.serializeNBT();
   }
}
