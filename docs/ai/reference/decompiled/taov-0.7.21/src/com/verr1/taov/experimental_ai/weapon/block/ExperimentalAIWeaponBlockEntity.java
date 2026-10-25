package com.verr1.taov.experimental_ai.weapon.block;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.experimental_ai.weapon.AbstractAirWeaponBlockEntity;
import com.verr1.taov.experimental_ai.weapon.AirWeaponModel;
import com.verr1.taov.experimental_ai.weapon.AirWeaponMountSnapshot;
import com.verr1.taov.experimental_ai.weapon.AirWeaponPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponReadinessSnapshot;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinition;
import com.verr1.taov.experimental_ai.weapon.definition.AirWeaponDefinitions;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountConfig;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountDefaults;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountState;
import com.verr1.taov.experimental_ai.weapon.mount.SimpleAirWeaponMountContext;
import com.verr1.taov.experimental_ai.weapon.mount.StandardAirWeaponFirePolicy;
import com.verr1.taov.experimental_ai.weapon.projectile.AirProjectileSpawner;
import com.verr1.taov.experimental_ai.weapon.ui.ExperimentalAirWeaponType;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.util.TaovSerializers;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class ExperimentalAIWeaponBlockEntity extends AbstractAirWeaponBlockEntity {
   private static final StandardAirWeaponFirePolicy FIRE_POLICY = new StandardAirWeaponFirePolicy();
   private String definitionId = AirWeaponDefinitions.defaultDefinitionId();
   private final Vector3d tossOffset = new Vector3d();
   private double muzzleVelocity = 1.0;
   private boolean addShipVelocity = true;
   private boolean addShipAngularVelocity = true;
   private double spread = 0.0;
   private boolean noGravity = false;
   private int lifeTime = 200;
   private int maxRemains = 10;
   private int fireCooldown = 1;
   private int reloadCooldown = 100;
   private int remain = 10;
   private int cooldownTicks = 0;
   private int currentRedstone = 0;
   private ItemStack fuzeItem = ItemStack.f_41583_;
   private ItemStack tracerItem = ItemStack.f_41583_;

   public ExperimentalAIWeaponBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.applyDefinitionDefaults(AirWeaponDefinitions.defaultDefinition(), true);
      this.registerString(this::definitionId, this::setDefinitionId, TaovNetKeys.WEAPON_DEFINITION);
      this.registerEnum(this::weaponType, this::setWeaponType, ExperimentalAirWeaponType.class, TaovNetKeys.WEAPON_TYPE);
      this.registerSaveLoad(this::getFuze, this::setFuzeItem, TaovSerializers.ITEM_STACK, TaovNetKeys.FUZE);
      this.registerSaveLoad(this::getTracer, this::setTracerItem, TaovSerializers.ITEM_STACK, TaovNetKeys.TRACER);
      this.registerDouble(this::muzzleVelocity, this::setMuzzleVelocity, TaovNetKeys.MUZZLE);
      this.registerBoolean(this::addShipVelocity, this::setAddShipVelocity, TaovNetKeys.ADD_SHIP_VEL);
      this.registerBoolean(this::addShipAngularVelocity, this::setAddShipAngularVelocity, TaovNetKeys.ADD_SHIP_OMG);
      this.registerDouble(this::spread, this::setSpread, TaovNetKeys.SPREAD);
      this.registerVector3d(this::tossOffset, this::setTossOffset, TaovNetKeys.TOSS_OFFSET);
      this.registerBoolean(this::noGravity, this::setNoGravity, TaovNetKeys.NO_GRAVITY);
      this.registerInt(this::lifeTime, this::setLifeTime, TaovNetKeys.LIFE_TIME);
      this.registerInt(this::maxRemains, this::setMaxRemains, TaovNetKeys.REMAIN);
      this.registerInt(this::fireCooldown, this::setFireCooldown, TaovNetKeys.FIRE_COOLDOWN);
      this.registerInt(this::reloadCooldown, this::setReloadCooldown, TaovNetKeys.RELOAD_COOLDOWN);
   }

   public void tickServer() {
      super.tickServer();
      this.tickWeapon();
      this.tickFire();
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.activeJoinAI();
   }

   @NotNull
   @Override
   public String displayName() {
      String name = this.deviceName();
      return name != null && !name.isBlank() ? name : this.definition().displayName();
   }

   @NotNull
   @Override
   public AirWeaponRole role() {
      return this.definition().role();
   }

   @NotNull
   @Override
   public AirWeaponMountSnapshot mount() {
      return new AirWeaponMountSnapshot(
         this.positionInShip(),
         this.basePositionShip(),
         this.tossOffsetInShip(),
         this.headingInShip(),
         this.baseVelocity(),
         this.baseOmega(),
         this.s2wTransform()
      );
   }

   @NotNull
   @Override
   public AirWeaponReadinessSnapshot readiness() {
      return FIRE_POLICY.snapshot(this.configSnapshot(), this.stateSnapshot());
   }

   @NotNull
   @Override
   public AirWeaponPhysics physics() {
      AirWeaponDefinition definition = this.definition();
      return AirWeaponModel.families().require(definition.family()).resolvePhysics(this.contextSnapshot(definition), definition);
   }

   @Override
   public boolean tryFireAt(@NotNull Vector3dc directionInShip) {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         AirWeaponDefinition definition = this.definition();
         AirWeaponMountConfig config = this.configSnapshot();
         AirWeaponMountState state = this.stateSnapshot();
         if (!FIRE_POLICY.canFire(config, state)) {
            return false;
         } else {
            SimpleAirWeaponMountContext context = this.contextSnapshot(definition, config, state);
            if (!definition.recipe().supports(context)) {
               return false;
            } else {
               AirWeaponPhysics physics = AirWeaponModel.families().require(definition.family()).resolvePhysics(context, definition);
               boolean spawned = AirProjectileSpawner.spawn(context, physics, directionInShip, definition.recipe().create(context));
               if (!spawned) {
                  return false;
               } else {
                  this.applyState(FIRE_POLICY.onFire(config, state));
                  this.m_6596_();
                  return true;
               }
            }
         }
      } else {
         return false;
      }
   }

   public void tickWeapon() {
      this.applyState(FIRE_POLICY.tick(this.configSnapshot(), this.stateSnapshot()));
   }

   public void tickFire() {
      if (this.currentRedstone > 0) {
         this.tryFire();
      }
   }

   public void onRedstoneUpdate(int signal) {
      this.currentRedstone = signal;
   }

   @NotNull
   public AirWeaponDefinition definition() {
      return AirWeaponModel.definitions().find(this.definitionId).orElseGet(AirWeaponDefinitions::defaultDefinition);
   }

   @NotNull
   public AirWeaponDefinition cycleDefinition(int delta) {
      List<AirWeaponDefinition> definitions = AirWeaponModel.definitions().all();
      if (definitions.isEmpty()) {
         return this.definition();
      } else {
         String currentId = this.definition().id();
         int currentIndex = 0;

         for (int i = 0; i < definitions.size(); i++) {
            if (definitions.get(i).id().equalsIgnoreCase(currentId)) {
               currentIndex = i;
               break;
            }
         }

         int nextIndex = Math.floorMod(currentIndex + delta, definitions.size());
         AirWeaponDefinition next = definitions.get(nextIndex);
         this.applyDefinitionDefaults(next, true);
         this.m_6596_();
         return next;
      }
   }

   @NotNull
   public String definitionId() {
      return this.definitionId;
   }

   @NotNull
   public ExperimentalAirWeaponType weaponType() {
      return ExperimentalAirWeaponType.fromDefinitionId(this.definitionId);
   }

   public void setWeaponType(@Nullable ExperimentalAirWeaponType weaponType) {
      if (weaponType == null) {
         this.definitionId = AirWeaponDefinitions.defaultDefinitionId();
      } else {
         this.definitionId = normalizeDefinitionId(weaponType.definitionId());
      }
   }

   public void setDefinitionId(@Nullable String definitionId) {
      this.definitionId = normalizeDefinitionId(definitionId);
   }

   public Vector3d tossOffsetInShip() {
      return new Vector3d(this.tossOffset);
   }

   public Vector3d positionInShip() {
      return this.positionModel();
   }

   public Vector3d basePositionShip() {
      Vector3d positionInShipCoordinates = ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_252807_());
      return Optional.ofNullable(this.getShipOn()).map(ship -> new Vector3d(ship.getTransform().getPositionInShip())).orElse(positionInShipCoordinates);
   }

   public Vector3d baseVelocity() {
      return new Vector3d(this.readSelf().velocity());
   }

   public Vector3d baseOmega() {
      return new Vector3d(this.readSelf().omega());
   }

   public Matrix4dc s2wTransform() {
      return this.readSelf().s2wTransform();
   }

   public Vector3d headingInShip() {
      Vec3i normal = this.getDirection().m_122436_();
      return new Vector3d((double)normal.m_123341_(), (double)normal.m_123342_(), (double)normal.m_123343_());
   }

   public Vector3d tossOffset() {
      return new Vector3d(this.tossOffset);
   }

   public void setTossOffset(Vector3d tossOffset) {
      this.tossOffset.set(tossOffset == null ? new Vector3d() : tossOffset);
   }

   public double muzzleVelocity() {
      return this.muzzleVelocity;
   }

   public void setMuzzleVelocity(double muzzleVelocity) {
      this.muzzleVelocity = Math.max(0.0, muzzleVelocity);
   }

   public boolean addShipVelocity() {
      return this.addShipVelocity;
   }

   public void setAddShipVelocity(boolean addShipVelocity) {
      this.addShipVelocity = addShipVelocity;
   }

   public boolean addShipAngularVelocity() {
      return this.addShipAngularVelocity;
   }

   public void setAddShipAngularVelocity(boolean addShipAngularVelocity) {
      this.addShipAngularVelocity = addShipAngularVelocity;
   }

   public double spread() {
      return this.spread;
   }

   public void setSpread(double spread) {
      this.spread = Math.max(0.0, spread);
   }

   public boolean noGravity() {
      return this.noGravity;
   }

   public void setNoGravity(boolean noGravity) {
      this.noGravity = noGravity;
   }

   public int lifeTime() {
      return this.lifeTime;
   }

   public void setLifeTime(int lifeTime) {
      this.lifeTime = Math.max(0, lifeTime);
   }

   public int maxRemains() {
      return this.maxRemains;
   }

   public void setMaxRemains(int maxRemains) {
      this.maxRemains = Math.max(0, maxRemains);
      this.remain = Math.min(this.remain, this.maxRemains);
   }

   public int fireCooldown() {
      return this.fireCooldown;
   }

   public void setFireCooldown(int fireCooldown) {
      this.fireCooldown = Math.max(0, fireCooldown);
   }

   public int reloadCooldown() {
      return this.reloadCooldown;
   }

   public void setReloadCooldown(int reloadCooldown) {
      this.reloadCooldown = Math.max(0, reloadCooldown);
   }

   public ItemStack getFuze() {
      return this.fuzeItem.m_41777_();
   }

   public void setFuzeItem(ItemStack fuzeItem) {
      this.fuzeItem = copy(fuzeItem);
   }

   public ItemStack getTracer() {
      return this.tracerItem.m_41777_();
   }

   public void setTracerItem(ItemStack tracerItem) {
      this.tracerItem = copy(tracerItem);
   }

   public boolean hasTracer() {
      return !this.tracerItem.m_41619_();
   }

   @NotNull
   private AirWeaponMountConfig configSnapshot() {
      return new AirWeaponMountConfig(
         this.tossOffsetInShip(),
         this.muzzleVelocity(),
         this.addShipVelocity(),
         this.addShipAngularVelocity(),
         this.spread(),
         this.noGravity(),
         this.lifeTime(),
         this.maxRemains(),
         this.fireCooldown(),
         this.reloadCooldown(),
         this.getFuze(),
         this.getTracer()
      );
   }

   @NotNull
   private AirWeaponMountState stateSnapshot() {
      return new AirWeaponMountState(this.remain, this.cooldownTicks, this.currentRedstone > 0);
   }

   @NotNull
   private SimpleAirWeaponMountContext contextSnapshot(@NotNull AirWeaponDefinition definition) {
      return this.contextSnapshot(definition, this.configSnapshot(), this.stateSnapshot());
   }

   @NotNull
   private SimpleAirWeaponMountContext contextSnapshot(
      @NotNull AirWeaponDefinition definition, @NotNull AirWeaponMountConfig config, @NotNull AirWeaponMountState state
   ) {
      return new SimpleAirWeaponMountContext(definition, config, state, this.mount(), this.level(), FIRE_POLICY, this, this.getShipOrGroundID());
   }

   private void applyState(@NotNull AirWeaponMountState state) {
      this.remain = state.remain();
      this.cooldownTicks = state.cooldownTicks();
   }

   private void applyDefinitionDefaults(@NotNull AirWeaponDefinition definition, boolean resetState) {
      this.definitionId = definition.id();
      AirWeaponMountDefaults defaults = definition.defaults();
      this.muzzleVelocity = defaults.muzzleVelocity();
      this.addShipVelocity = defaults.addShipVelocity();
      this.addShipAngularVelocity = defaults.addShipAngularVelocity();
      this.spread = defaults.spread();
      this.noGravity = defaults.noGravity();
      this.lifeTime = defaults.lifeTime();
      this.maxRemains = defaults.maxRemain();
      this.fireCooldown = defaults.fireCooldownTicks();
      this.reloadCooldown = defaults.reloadCooldownTicks();
      if (resetState) {
         this.remain = this.maxRemains;
         this.cooldownTicks = 0;
      } else {
         this.remain = Math.min(this.remain, this.maxRemains);
         this.cooldownTicks = Math.max(0, this.cooldownTicks);
      }
   }

   @NotNull
   private static String normalizeDefinitionId(@Nullable String candidate) {
      return candidate != null && !candidate.isBlank()
         ? AirWeaponModel.definitions()
            .find(candidate.trim().toLowerCase(Locale.ROOT))
            .map(AirWeaponDefinition::id)
            .orElse(AirWeaponDefinitions.defaultDefinitionId())
         : AirWeaponDefinitions.defaultDefinitionId();
   }

   @NotNull
   private static ItemStack copy(@Nullable ItemStack stack) {
      return stack == null ? ItemStack.f_41583_ : stack.m_41777_();
   }
}
