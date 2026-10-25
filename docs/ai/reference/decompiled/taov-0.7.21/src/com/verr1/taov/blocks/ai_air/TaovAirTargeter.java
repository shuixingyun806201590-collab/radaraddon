package com.verr1.taov.blocks.ai_air;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.receiver.PeripheralInterfaceBlockEntity;
import com.verr1.controlcraft.content.blocks.spinalyzer.SpinalyzerBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import com.verr1.controlcraft.content.cctweaked.peripheral.SpinalyzerPeripheral;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.managers.PeripheralNetwork.PeripheralKey;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.ai_air_weapon.MetricPolicy;
import com.verr1.taov.blocks.ai_air_weapon.TriggerPolicy;
import com.verr1.taov.blocks.ai_air_weapon.WeaponGroup;
import com.verr1.taov.blocks.cannon_control.big_cannon.AITarget;
import com.verr1.taov.blocks.cannon_control.big_cannon.TargetStatus;
import com.verr1.taov.foundation.ai.air.cycle.FlatArsenalAction;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirAwareness;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.context.air.IAirTargeter;
import com.verr1.taov.foundation.ai.context.weapon.IMultiTossableWeapon;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.VariableTicker;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.awt.Color;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;

public class TaovAirTargeter implements IAirTargeter {
   public static boolean SKIP_PLAYER = true;
   public static final Map<Long, Integer> LOCK_COUNT = new HashMap<>();
   public final AIAirBlockEntity delegate;
   private String debugTargetName = "target";
   private final AITarget selected = new AITarget();
   private boolean isGround = false;
   private boolean isSlow = false;
   private boolean isBig = false;
   private boolean isSea = false;
   private int lockRange = 1000;
   private final Vector3d currentAnchor = new Vector3d();
   private final VariableTicker searchWorker = new VariableTicker(this::scheduleSearch);
   private final VariableTicker researchWorker = new VariableTicker(this::scheduleResearch);
   private final VariableTicker evaluateWorker = new VariableTicker(this::scheduleEvaluation);
   private boolean airSelectable = true;

   public TaovAirTargeter(AIAirBlockEntity delegate) {
      this.delegate = delegate;
   }

   protected IAirAwareness awareness() {
      return this.delegate.awareness();
   }

   protected List<ServerShip> getTargetableShips() {
      Vector3dc ps_wc = this.delegate.awareness().currentPosition();
      long id = this.delegate.getShipOrGroundID();
      List<WeaponGroup> weapons = this.weapons();
      Set<Long> playerDraggedBy = ControlCraftServer.INSTANCE.m_6846_().m_11314_().stream().map(ProjectileTracker::info).collect(Collectors.toSet());
      return AIServer.MANAGER
         .getAllShips()
         .stream()
         .filter(s -> s.getId() != id)
         .filter(s -> !AIServer.MANAGER.isAI(s.getId()))
         .filter(s -> playerDraggedBy.contains(s.getId()))
         .filter(s -> s.getTransform().getPositionInWorld().distance(ps_wc) < (double)this.lockRange)
         .filter(s -> this.filterTarget(s, weapons))
         .toList();
   }

   protected List<WeaponGroup> weapons() {
      return Arrays.stream(WeaponGroup.values())
         .filter(g -> this.awareness().getWeapon(g, IMultiTossableWeapon.class, TriggerPolicy.SEQUENCE, MetricPolicy.EVEN) != null)
         .toList();
   }

   public List<ServerPlayer> getTargetablePlayers() {
      Vector3dc pSelf = this.delegate.positionModel();
      return this.delegate.level().m_8795_(p -> {
         if (p instanceof FakePlayer) {
            return false;
         } else {
            Vec3 pos = p.m_20182_();
            Vector3dc posP = new Vector3d(pos.m_7096_(), pos.m_7098_(), pos.m_7094_());
            Vector3dc pt = this.delegate.readSelf().w2sTransform().transformPosition(posP, new Vector3d());
            if (pt.distance(pSelf) > (double)this.lockRange) {
               return false;
            } else {
               return pt.y() < pSelf.y() - 50.0 ? false : !p.m_5833_();
            }
         }
      }).stream().toList();
   }

   public void scheduleSearch(VariableTicker.TickCallback callback) {
      callback.setCooldownMinutes(2);
      List<ServerPlayer> players = this.getTargetablePlayers();
      List<ServerShip> ships = this.getTargetableShips();
      Vector3dc nullable = this.debug_getTarget();
      boolean skipPlayer = Math.random() < 0.5;
      if (!this.debugTargetName.isEmpty() && nullable != null) {
         this.selected.setArbitrary(nullable, this.delegate.level(), TargetStatus.SHIP_LOCATION);
      } else if (!players.isEmpty() && !skipPlayer) {
         ServerPlayer player = players.get((int)((double)players.size() * Math.random()));
         TaovMod.LOGGER.info("ai air at {} acquired player target {}", this.delegate.m_58899_(), player.m_7755_().getString());
         this.selected.setAsPlayer(player);
      } else if (!ships.isEmpty()) {
         Ship ship = this.select(ships);
         TaovMod.LOGGER.info("ai air at {} acquired ship target {}", this.delegate.m_58899_(), ship.getId());
         this.selected.setAsShip(ship);
      } else {
         TaovMod.LOGGER.debug("ai air at {} found no target", this.delegate.m_58899_());
         this.selected.setAsWaypoint(this.locateAnchor());
         callback.setCooldownTicks(120);
      }

      this.scheduleEvaluation(VariableTicker.TickCallback.DUMMY);
   }

   public boolean filterTarget(ServerShip ship, List<WeaponGroup> weapons) {
      AITarget aiTarget = new AITarget();
      aiTarget.setAsShip(ship);
      return this.filterTarget(aiTarget, weapons);
   }

   public ServerShip select(List<ServerShip> ships) {
      List<ServerShip> singleLocked = ships.stream().filter(s -> SharedAIData.AIR.lockedByCount(s.getId()) == 1).toList();
      if (!singleLocked.isEmpty()) {
         TaovDebugUtils.LOGGER.info("Selecting single-locked target among {} candidates", singleLocked.size());
         return singleLocked.get((int)((double)singleLocked.size() * Math.random()));
      } else {
         return ships.get((int)((double)ships.size() * Math.random()));
      }
   }

   public boolean filterTarget(INonNullAITarget aiTarget, List<WeaponGroup> weapons) {
      boolean result = false;
      TaovAirTargeter.Evaluation evaluation = this.evaluate(aiTarget);

      for (WeaponGroup wg : weapons) {
         result |= FlatArsenalAction.capable(wg, evaluation);
      }

      return true;
   }

   public TaovAirTargeter.Evaluation evaluate(INonNullAITarget target) {
      IAirParamsContext params = this.delegate.controlParams().orElse(null);
      if (params != null && target.status() != TargetStatus.FIXED_WAYPOINT) {
         IAirAwareness awareness = this.awareness();
         Vector3dc pt_wc = target.position();
         Vector3dc vt_wc = target.velocity();
         double ht_wc = pt_wc.y() - (double)awareness.heightAt(pt_wc.x(), pt_wc.z());
         TargetStatus status = target.status();
         Vector3dc ps_wc = awareness.currentPosition();
         boolean isBig = false;
         boolean isSlow = false;
         boolean isGround = false;
         boolean isSea = false;
         if (status == TargetStatus.PLAYER) {
            boolean xz_sea = awareness.isSeaXZ(ps_wc.x(), ps_wc.z(), 3, 3.0);
            boolean air = ht_wc > 20.0;
            boolean slow = vt_wc.length() < params.idealSpeed() * 0.5;
            isBig = false;
            isSlow = slow;
            isGround = !air;
            isSea = xz_sea;
         }

         if (status == TargetStatus.SHIP || status == TargetStatus.SHIP_LOCATION) {
            boolean xz_sea = awareness.isSeaXZ(ps_wc.x(), ps_wc.z(), 3, 3.0);
            boolean air = ht_wc > 40.0;
            boolean slow = vt_wc.length() < params.idealSpeed() * 0.5;
            isBig = slow;
            isSlow = slow;
            isGround = !air;
            isSea = xz_sea;
         }

         return new TaovAirTargeter.Evaluation(!isGround, isSea, isGround, isSlow, isBig);
      } else {
         return TaovAirTargeter.Evaluation.FIXED;
      }
   }

   public void scheduleEvaluation(VariableTicker.TickCallback callback) {
      if (!this.filterTarget(this.selected, this.weapons())) {
         TaovDebugUtils.LOGGER.info("Target at {} no longer valid after evaluation, searching new target", this.delegate.m_58899_());
         this.searchWorker.setCooldown(5);
      } else {
         this.acceptEvaluation(this.evaluate(this.selected));
      }

      callback.setCooldownSeconds(15);
   }

   protected void acceptEvaluation(TaovAirTargeter.Evaluation evaluation) {
      this.isSlow = evaluation.isSlow;
      this.isBig = evaluation.isBig;
      this.isGround = evaluation.isGround;
      this.isSea = evaluation.isSea;
      TaovDebugUtils.LOGGER
         .info(
            "accepted target evaluation at {}: isGround={}, isSea={}, isSlow={}, isBig={}",
            this.delegate.m_58899_(),
            this.isGround,
            this.isSea,
            this.isSlow,
            this.isBig
         );
   }

   public Vector3dc locateAnchor() {
      Vector3dc p_wc = this.delegate.awareness().currentPosition();
      if (p_wc.distance(this.currentAnchor) > 400.0) {
         this.currentAnchor.set(p_wc);
      }

      return this.currentAnchor;
   }

   public void scheduleResearch(VariableTicker.TickCallback callback) {
      if (!this.targetValid()) {
         this.searchWorker.setCooldown(0);
      }

      callback.setCooldownMinutes(2);
   }

   public boolean targetValid() {
      if (this.selected.isRemoved()) {
         return false;
      } else {
         IAirAwareness awareness = this.delegate.awareness();
         Vector3dc pt_wc = this.selected.position();
         Vector3dc ps_wc = awareness.currentPosition();
         return pt_wc.distance(ps_wc) < (double)this.lockRange;
      }
   }

   public void tickSharedData() {
      if (this.selected.status() == TargetStatus.SHIP) {
         long id = this.selected.latestSelectedShip();
         SharedAIData.AIR.locking(id, this.delegate.getShipOrGroundID());
      }
   }

   public void tick() {
      this.searchWorker.tick();
      this.researchWorker.tick();
      this.evaluateWorker.tick();
      this.tickSharedData();
      TaovDebugUtils.safeRenderBox(this.selected.position(), 4.0, this, Color.GRAY, 1);
   }

   @Override
   public INonNullAITarget attackTarget() {
      return this.selected;
   }

   @Override
   public boolean isGroundTarget() {
      return this.isGround;
   }

   @Override
   public boolean isSlowTarget() {
      return this.isSlow;
   }

   @Override
   public boolean isBigTarget() {
      return this.isBig;
   }

   @Override
   public boolean isOnSea() {
      return this.isSea;
   }

   public String debugTargetName() {
      return this.debugTargetName;
   }

   public void setDebugTargetName(String debugTargetName) {
      this.debugTargetName = debugTargetName;
   }

   @Nullable
   public Vector3dc debug_getTarget() {
      WorldBlockPos wpb = ControlCraftServer.CC_NETWORK.valid(new PeripheralKey(0L, this.debugTargetName));
      return wpb == null
         ? null
         : (Vector3dc)BlockEntityGetter.INSTANCE
            .getBlockEntityAt(wpb, PeripheralInterfaceBlockEntity.class)
            .<IPeripheral>map(PeripheralInterfaceBlockEntity::attachedPeripheral)
            .filter(SpinalyzerPeripheral.class::isInstance)
            .map(SpinalyzerPeripheral.class::cast)
            .map(AbstractAttachedPeripheral::getTarget)
            .<BlockPos>map(BlockEntity::m_58899_)
            .map(bp -> new Vector3d((double)bp.m_123341_(), (double)bp.m_123342_(), (double)bp.m_123343_()))
            .orElse(null);
   }

   @Nullable
   public Vector3dc debug_getTarget_world() {
      WorldBlockPos wpb = ControlCraftServer.CC_NETWORK.valid(new PeripheralKey(0L, this.debugTargetName));
      return wpb == null
         ? null
         : BlockEntityGetter.INSTANCE
            .getBlockEntityAt(wpb, PeripheralInterfaceBlockEntity.class)
            .<IPeripheral>map(PeripheralInterfaceBlockEntity::attachedPeripheral)
            .filter(SpinalyzerPeripheral.class::isInstance)
            .map(SpinalyzerPeripheral.class::cast)
            .map(AbstractAttachedPeripheral::getTarget)
            .<Vector3dc>map(SpinalyzerBlockEntity::getPosition)
            .orElse(null);
   }

   public static record Evaluation(boolean isAir, boolean isSea, boolean isGround, boolean isSlow, boolean isBig) {
      public static final TaovAirTargeter.Evaluation FIXED = new TaovAirTargeter.Evaluation(false, false, false, false, false);
   }
}
