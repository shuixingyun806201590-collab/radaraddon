package com.verr1.taov.blocks.ai_manager;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.TaovAIBase;
import com.verr1.taov.blocks.ai_flight.AIFlightBlockEntity;
import com.verr1.taov.entities.loot_eneity.LootEntity;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.vs.attachments.AIManagerForceInducer;
import com.verr1.taov.foundation.vs.contexts.LogicalManager;
import com.verr1.taov.index.TaovEffects;
import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.ai.core.BehaviorTree;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.VariableTicker;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.items.ItemStackHandler;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import rbasamoyai.createbigcannons.CreateBigCannons;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.config.CBCCfgMunitions.GriefState;
import rbasamoyai.createbigcannons.munitions.ShellExplosion;

public class AIManagerBlockEntity extends TaovAIBase {
   protected final VariableTicker evaluationWorker = new VariableTicker(this::scheduleDiscardEvaluation);
   protected final VariableTicker noCollisionWorker = new VariableTicker(this::scheduleNoCollision);
   protected final ManagerControlProperty property = new ManagerControlProperty();
   protected final AIManagerContext context = new AIManagerContext();
   protected double initialMass = 0.0;
   protected int noPlayerCounts = 0;
   protected int stuckCount = 0;
   protected boolean shouldGenerateLoot = false;
   protected String lootNamespace = "default";
   protected String lootPath = "taov_core:chests/ship_loots/primary_cruiser";
   protected final ItemStackHandler inventory = new ItemStackHandler(9);
   protected int lootNums = 0;
   protected int lifetime = -1;
   protected boolean shouldAddProtection = false;
   public double hpLeft = 1.0;
   public int lifeCounter = 0;
   public double buffLevel = 1.0;
   protected boolean shouldTrackStuck = false;
   protected int protectionDuration = 200;
   protected int protectionRadius = 50;
   protected double clientMassView = 0.0;
   protected double explosionResistanceNerf = 1.0;
   protected double armorResistanceNerf = 1.0;

   public AIManagerBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerDouble(this::massDamageThreshold, this::setMassDamageThreshold, TaovNetKeys.MASS_DAMAGE_THRESHOLD);
      this.registerDouble(this::massDeadline, this::setMassDeadline, TaovNetKeys.MASS_DEADLINE);
      this.registerDouble(this::buoyancyFactor, this::setBuoyancyFactor, TaovNetKeys.BUOYANCY_FACTOR);
      this.registerDouble(this::expireDistance, this::setExpireDistance, TaovNetKeys.EXPIRE_DISTANCE);
      this.registerBoolean(this::shouldGenerateLoot, this::setShouldGenerateLoot, TaovNetKeys.SHOULD_GENERATE_LOOT);
      this.registerBoolean(this::shouldTrackStuck, this::setShouldTrackStuck, TaovNetKeys.SHOULD_TRACK_STUCK);
      this.registerString(this::lootNamespace, this::setLootNamespace, TaovNetKeys.LOOT_NAMESPACE);
      this.registerString(this::lootPath, this::setLootPath, TaovNetKeys.LOOT_PATH);
      this.registerInt(this::lootNums, this::setLootNums, TaovNetKeys.LOOT_NUMS);
      this.registerInt(this::lifetime, this::setLifetime, TaovNetKeys.LIFETIME);
      this.registerDouble(this::explosionResistanceNerf, this::setExplosionResistanceNerf, TaovNetKeys.NERF_ER);
      this.registerDouble(this::armorResistanceNerf, this::setArmorResistanceNerf, TaovNetKeys.NERF_AR);
      this.registerBoolean(this::shouldAddProtection, this::setShouldAddProtection, TaovNetKeys.SHOULD_ADD_PROTECTION);
      this.registerInt(this::protectionDuration, this::setProtectionDuration, TaovNetKeys.PROTECTION_DURATION);
      this.registerSynchronizeOnly(() -> this.initialMass, this::setClientMassView, SerializeUtils.DOUBLE, TaovNetKeys.SYNC_0);
      this.register(this::getInventory, this::setInventory, SerializeUtils.UNIT, CompoundTag.class, TaovNetKeys.INVENTORY);
      this.panel().registerUnit(TaovNetKeys.NERF_ER_OP, this::nerf);
      this.panel().registerUnit(TaovNetKeys.NERF_AR_OP, this::nerfAR);
   }

   @Override
   protected BehaviorTree constructAI() {
      return new BehaviorTree(new Action() {
         @Override
         protected Status perform(Blackboard blackboard) {
            return Status.SUCCESS;
         }
      });
   }

   public double explosionResistanceNerf() {
      return this.explosionResistanceNerf;
   }

   public void setExplosionResistanceNerf(double explosionResistanceNerf) {
      this.explosionResistanceNerf = explosionResistanceNerf;
   }

   public double armorResistanceNerf() {
      return this.armorResistanceNerf;
   }

   public void setArmorResistanceNerf(double armorResistanceNerf) {
      this.armorResistanceNerf = armorResistanceNerf;
   }

   public void nerf() {
      Optional.ofNullable(this.getLoadedServerShip())
         .map(AIManagerForceInducer::getOrCreate)
         .ifPresent(n -> n.setExplosionResistanceNerf(this.explosionResistanceNerf));
   }

   public void nerfAR() {
      Optional.ofNullable(this.getLoadedServerShip())
         .map(AIManagerForceInducer::getOrCreate)
         .ifPresent(n -> n.setArmorResistanceMultiplier(this.armorResistanceNerf));
   }

   protected void scheduleNoCollision(VariableTicker.TickCallback callback) {
      Ship s0 = this.getShipOn();
      if (s0 != null && this.isAI()) {
         ServerShipWorldCore ssw = VSGameUtilsKt.getShipObjectWorld(this.level().m_7654_());
         AIServer.MANAGER.getAllShips().forEach(s -> ssw.disableCollisionBetweenBodies(s.getId(), s0.getId()));
         callback.setCooldownSeconds(10);
      }
   }

   @Override
   protected void tickAI() {
      super.tickAI();
      this.queueUpdate(new NetworkKey[]{TaovNetKeys.SYNC_0});
      this.evaluationWorker.tick();
      this.noCollisionWorker.tick();
   }

   @Override
   public void onSpawnInternal() {
      super.onSpawnInternal();
      this.initialMass = this.mass();
      this.context.update(this.property.buoyancyFactor, 0.0);
      this.nerf();
      this.nerfAR();
   }

   public void evaluateDiscardCondition() {
      if (this.lifetime > 0) {
         this.lifetime--;
      }

      this.noPlayerCounts = !this.hasPlayersAround() && this.noPlayerCounts <= 10 ? this.noPlayerCounts + 1 : 0;
      this.stuckCount = this.readSelf().velocity().length() < 3.0 && this.shouldTrackStuck ? this.stuckCount + 1 : 0;
   }

   public void discardOnCondition(VariableTicker.TickCallback callback, AIVehicleBlackboard blackboard) {
      int maxTime = -1;
      if (blackboard != null) {
         maxTime = blackboard.maxTime;
         this.buffLevel = blackboard.buffLevel;
      }

      this.lifeCounter++;
      if ((this.lifetime > 5 || this.lifetime < 0) && (maxTime <= 0 || this.lifeCounter <= maxTime)) {
         if (this.noPlayerCounts > 10 && maxTime < 0) {
            this.sendDestructionMessage(AIDestroyType.OUT_OF_RANGE);
            this.kickAll();
            this.discard();
            callback.setCooldownSeconds(10);
            TaovMod.LOGGER.info(".Mama, I just killed a ship(no player)");
         } else {
            if (this.mass() < this.massDeadline() * this.initialMass / (0.95 + 0.05 * this.buffLevel)) {
               this.kickAll();
               this.scheduleCrash();
               callback.setCooldownSeconds(10);
               this.sendDestructionMessage(AIDestroyType.NO_MASS);
               if (blackboard == null || blackboard.dropLoots && this.shouldGenerateLoot && this.lootNums > 0) {
                  this.generateLoots(blackboard);
               }

               if (this.shouldAddProtection && (blackboard == null || blackboard.dropLoots)) {
                  List<ServerPlayer> players = this.getPlayersAround();
                  players.forEach(
                     p -> p.m_7292_(new MobEffectInstance((MobEffect)TaovEffects.SHIP_PROTECTION_EFFECT.get(), this.protectionDuration, 0, false, false))
                  );
               }

               AABBdc waabb = this.aabb();
               if (waabb != null && this.f_58857_ != null) {
                  this.f_58857_.m_45976_(ItemEntity.class, ValkyrienSkies.toMinecraft(waabb)).forEach(Entity::m_146870_);
               }

               ControlCraftServer.SERVER_EXECUTOR.executeLater(this::discard, 120);
               ControlCraftServer.SERVER_EXECUTOR.executeLater(this.clearItems(waabb), 125);
               TaovMod.LOGGER.info(".Mama, I just killed a ship(no mass)");
            }
         }
      } else {
         this.sendDestructionMessage(AIDestroyType.TIME_OUT);
         this.kickAll();
         this.discard();
         callback.setCooldownSeconds(10);
         TaovMod.LOGGER.info(".Mama, I just killed a ship(too old)");
      }
   }

   public Runnable clearItems(AABBdc waabb) {
      return () -> this.f_58857_.m_45976_(ItemEntity.class, ValkyrienSkies.toMinecraft(waabb).m_82400_(100.0)).forEach(Entity::m_146870_);
   }

   public void sendDestructionMessage(AIDestroyType reason) {
      this.aiNetwork().ifPresent(network -> {
         AIVehicleBlackboard data = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
         if (data != null) {
            Vector3dc pos = this.position();
            BlockPos currentPos = new BlockPos((int)pos.x(), (int)pos.y(), (int)pos.z());
            TaovBattleUtils.updateDestruction(data, reason, this.level(), this.readSelf().ID(), currentPos);
         }
      });
   }

   private void kickAll() {
      LoadedServerShip ship = this.getLoadedServerShip();
      if (ship != null) {
         clearPlayerOn(ship, this.level());
      }
   }

   public void updateBuoyancyFactor() {
      double mass = this.mass();
      if (mass > this.initialMass) {
         this.initialMass = mass;
      }
   }

   @Override
   public void onDiscardInternal() {
      super.onDiscardInternal();
   }

   public void scheduleDiscardEvaluation(VariableTicker.TickCallback callback) {
      callback.setCooldownTicks(40);
      Optional<AIBlockNetwork> aiBlockNetwork = this.aiNetwork();
      AIVehicleBlackboard blackboard = null;
      if (aiBlockNetwork.isPresent()) {
         blackboard = aiBlockNetwork.get().getAttachedData().get(TaovAISpawningUtils.AI_INFO);
         if (blackboard != null) {
            double deadlineMass = this.massDeadline() * this.initialMass;
            blackboard.hpRemain = (this.mass() - deadlineMass) / (this.initialMass - deadlineMass);
            this.hpLeft = blackboard.hpRemain;
         }
      }

      this.updateBuoyancyFactor();
      this.evaluateDiscardCondition();
      AABBdc waabb = this.aabb();
      this.clearItems(waabb);
      this.discardOnCondition(callback, blackboard);
   }

   protected void scheduleCrash() {
      this.aiNetwork().ifPresent(n -> n.forEachObject(AIFlightBlockEntity.class, AIFlightBlockEntity::startCrash));
      if (this.buoyancyFactor() > 2.0) {
         this.context.update(0.0, 0.0);
         this.selfExplode();
      }

      ControlCraftServer.SERVER_EXECUTOR.executeLater(this::discard, 120);
   }

   public void selfExplode() {
      Vector3dc position = this.readSelf().position();
      ShellExplosion explosion = new ShellExplosion(
         this.f_58857_,
         null,
         null,
         position.x(),
         position.y(),
         position.z(),
         18.0F,
         false,
         ((GriefState)CBCConfigs.SERVER.munitions.damageRestriction.get()).explosiveInteraction()
      );
      CreateBigCannons.handleCustomExplosion(this.f_58857_, explosion);
   }

   public static void clearPlayerOn(ServerShip ship, ServerLevel level) {
      List<ServerPlayer> players = ProjectileTracker.dragBy(ship.getId(), level);
      players.forEach(p -> {
         if (!(p instanceof FakePlayer)) {
            p.m_20256_(new Vec3(0.0, 0.0, 0.0));
            p.m_6074_();
         }
      });
   }

   public boolean shouldTrackStuck() {
      return this.shouldTrackStuck;
   }

   public void setShouldTrackStuck(boolean shouldTrackStuck) {
      this.shouldTrackStuck = shouldTrackStuck;
   }

   public void syncAttachedInducer() {
      Optional.ofNullable(this.getLoadedServerShip())
         .map(AIManagerForceInducer::getOrCreate)
         .ifPresent(inducer -> inducer.replace(WorldBlockPos.of(this.level(), this.m_58899_()), this::getLogical));
   }

   public LogicalManager getLogical() {
      return new LogicalManager(this.context, this.property);
   }

   public boolean hasPlayersAround() {
      Vector3dc pSelf = this.position();
      List<ServerPlayer> players = this.level().m_8795_(p -> {
         if (p instanceof FakePlayer) {
            return false;
         } else {
            Vec3 pos = p.m_20182_();
            Vector3dc posP = new Vector3d(pos.m_7096_(), pos.m_7098_(), pos.m_7094_());
            return posP.distance(pSelf) < this.expireDistance();
         }
      });
      return !players.isEmpty();
   }

   public List<ServerPlayer> getPlayersAround() {
      Vector3dc pSelf = this.position();
      return this.level().m_8795_(p -> {
         if (p instanceof FakePlayer) {
            return false;
         } else {
            Vec3 pos = p.m_20182_();
            Vector3dc posP = new Vector3d(pos.m_7096_(), pos.m_7098_(), pos.m_7094_());
            return posP.distance(pSelf) < this.expireDistance();
         }
      });
   }

   public void generateLoots(AIVehicleBlackboard blackboard) {
      Vector3dc pSelf = this.position();
      LootEntity lootEntity = new LootEntity((EntityType<?>)TaovEntities.LOOT_ENTITY.get(), this.level());
      lootEntity.initializeContent(this.inventory, this.lootNums, this.lootPath, blackboard);
      AABBic aabbic = this.aabbModel();
      int yInflate = aabbic == null ? 0 : aabbic.maxY() - aabbic.minY();
      Vec3 genPos = new Vec3(pSelf.x(), pSelf.y() + (double)yInflate, pSelf.z());
      lootEntity.m_146884_(genPos);
      this.level().m_7967_(lootEntity);
      List<ServerPlayer> players = this.level().m_45976_(ServerPlayer.class, AABB.m_165882_(genPos, 400.0, 200.0, 400.0));
      players.forEach(
         p -> p.m_213846_(
               Component.m_237110_(
                  "message.taov_core.generate_loot", new Object[]{String.format("%.0f", genPos.m_7096_()), String.format("%.0f", genPos.m_7094_())}
               )
            )
      );
   }

   public static void placeLoots(ServerLevel sLevel, BlockState barrel, BlockPos barrelPos, String lootNamespace, String lootPath) {
      boolean placed = sLevel.m_7731_(barrelPos, barrel, 3);
      if (placed && sLevel.m_7702_(barrelPos) instanceof BarrelBlockEntity bbe) {
         long lootSeed = sLevel.f_46441_.m_188505_();
         ResourceLocation lootResource = new ResourceLocation(lootNamespace, lootPath);
         bbe.m_59626_(lootResource, lootSeed);
         bbe.m_6596_();
         sLevel.m_7260_(barrelPos, barrel, barrel, 3);
      }
   }

   public static void placeBarrel(ServerLevel sLevel, BlockState barrel, BlockPos barrelPos, ItemStackHandler inventory) {
      boolean placed = sLevel.m_7731_(barrelPos, barrel, 3);
      if (placed && sLevel.m_7702_(barrelPos) instanceof BarrelBlockEntity bbe) {
         setBarrelItems(sLevel, barrelPos, inventory, bbe);
         bbe.m_6596_();
         sLevel.m_7260_(barrelPos, barrel, barrel, 3);
      }
   }

   public static boolean setBarrelItems(ServerLevel level, BlockPos pos, ItemStackHandler items, BarrelBlockEntity barrel) {
      int size = barrel.m_6643_();

      for (int i = 0; i < size; i++) {
         ItemStack st = i < items.getSlots() ? items.getStackInSlot(i) : ItemStack.f_41583_;
         if (!st.m_41619_()) {
            int max = Math.min(barrel.m_6893_(), st.m_41741_());
            if (st.m_41613_() > max) {
               st = st.m_255036_(max);
            }
         }

         barrel.m_6836_(i, st);
      }

      return true;
   }

   public static BlockPos getLootGeneratePos(BlockPos currentPos, ServerLevel sLevel) {
      int y = currentPos.m_123342_() - 2;

      for (int i = 2; i <= 25; i++) {
         y -= 2;
         if (sLevel.m_6425_(currentPos.m_175288_(y)).m_76178_() && !sLevel.m_8055_(currentPos.m_175288_(y)).m_60795_()) {
            break;
         }
      }

      return currentPos.m_175288_(y + 1);
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.syncAttachedInducer();
   }

   public ItemStackHandler getContainer() {
      return this.inventory;
   }

   public void insertStack(ItemStack stack) {
      for (int i = 0; i < this.inventory.getSlots(); i++) {
         if (this.inventory.getStackInSlot(i).m_41619_()) {
            this.inventory.setStackInSlot(i, stack);
            return;
         }
      }
   }

   public double massDamageThreshold() {
      return this.property.massDamageThreshold;
   }

   public void setMassDamageThreshold(double massDamageThreshold) {
      this.property.massDamageThreshold = massDamageThreshold;
   }

   public double expireDistance() {
      return this.property.expireDistance;
   }

   public void setExpireDistance(double expireDistance) {
      this.property.expireDistance = expireDistance;
   }

   public double massDeadline() {
      return this.property.massDeadline;
   }

   public void setMassDeadline(double massDeadline) {
      this.property.massDeadline = massDeadline;
   }

   public double buoyancyFactor() {
      return this.property.buoyancyFactor;
   }

   public void setBuoyancyFactor(double buoyancyFactor) {
      this.property.buoyancyFactor = buoyancyFactor;
   }

   public boolean shouldGenerateLoot() {
      return this.shouldGenerateLoot;
   }

   public void setShouldGenerateLoot(boolean generateLoot) {
      this.shouldGenerateLoot = generateLoot;
   }

   public String lootNamespace() {
      return this.lootNamespace;
   }

   public void setLootNamespace(String lootNamespace) {
      this.lootNamespace = lootNamespace;
   }

   public String lootPath() {
      return this.lootPath;
   }

   public void setLootPath(String lootPath) {
      this.lootPath = lootPath;
   }

   public int lootNums() {
      return this.lootNums;
   }

   public void setLootNums(int lootNums) {
      this.lootNums = lootNums;
   }

   public void setInventory(CompoundTag inventory) {
      this.inventory.deserializeNBT(inventory);
   }

   public CompoundTag getInventory() {
      return this.inventory.serializeNBT();
   }

   public int lifetime() {
      return this.lifetime;
   }

   public void setLifetime(int lifetime) {
      this.lifetime = lifetime;
   }

   public boolean shouldAddProtection() {
      return this.shouldAddProtection;
   }

   public void setShouldAddProtection(boolean shouldAddProtection) {
      this.shouldAddProtection = shouldAddProtection;
   }

   public int protectionDuration() {
      return this.protectionDuration;
   }

   public void setProtectionDuration(int protectionDuration) {
      this.protectionDuration = protectionDuration;
   }

   public int protectionRadius() {
      return this.protectionRadius;
   }

   public void setProtectionRadius(int protectionRadius) {
      this.protectionRadius = protectionRadius;
   }

   public double clientMassView() {
      return this.clientMassView;
   }

   public void setClientMassView(double clientMassView) {
      this.clientMassView = clientMassView;
   }
}
