package com.verr1.taov.blocks.ai_air_weapon;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.ai.context.weapon.IAIWeapon;
import com.verr1.taov.foundation.ai.context.weapon.IMultiTossableWeapon;
import com.verr1.taov.foundation.ai.context.weapon.WeaponProvider;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.util.TaovSerializers;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4dc;
import org.joml.Vector3d;

public class AIWeaponBlockEntity extends TaovBlockEntityBase implements WeaponProvider {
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
   private int currentRedstone = 0;
   private ItemStack fuzeItem = ItemStack.f_41583_;
   private ItemStack tracerItem = ItemStack.f_41583_;
   private final AIMultiTossableWeapon currentWeapon = new AIMultiTossableWeapon(this);

   public AIWeaponBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSaveLoad(this::getFuze, this::setFuzeItem, TaovSerializers.ITEM_STACK, TaovNetKeys.FUZE);
      this.registerSaveLoad(this::getTracer, this::setTracerItem, TaovSerializers.ITEM_STACK, TaovNetKeys.TRACER);
      this.registerDouble(this::muzzleVelocity, this::setMuzzleVelocity, TaovNetKeys.MUZZLE);
      this.registerBoolean(this::addShipVelocity, this::setAddShipVelocity, TaovNetKeys.ADD_SHIP_VEL);
      this.registerBoolean(this::addShipAngularVelocity, this::setAddShipAngularVelocity, TaovNetKeys.ADD_SHIP_OMG);
      this.registerDouble(this::spread, this::setSpread, TaovNetKeys.SPREAD);
      this.registerEnum(this::currentWeapon, this::setCurrentWeapon, AIWeaponEnum.class, TaovNetKeys.WEAPON_TYPE);
      this.registerVector3d(this::tossOffset, this::setTossOffset, TaovNetKeys.TOSS_OFFSET);
      this.registerBoolean(this::noGravity, this::setNoGravity, TaovNetKeys.NO_GRAVITY);
      this.registerInt(this::lifeTime, this::setLifeTime, TaovNetKeys.LIFE_TIME);
      this.registerInt(this::maxRemains, this::setMaxRemains, TaovNetKeys.REMAIN);
      this.registerInt(this::fireCooldown, this::setFireCooldown, TaovNetKeys.FIRE_COOLDOWN);
      this.registerInt(this::reloadCooldown, this::setReloadCooldown, TaovNetKeys.RELOAD_COOLDOWN);
   }

   public Vector3d tossOffsetInShip() {
      return new Vector3d(this.tossOffset);
   }

   public Vector3d positionInShip() {
      return this.positionModel();
   }

   public Vector3d basePositionShip() {
      Vector3d p_sc = ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_252807_());
      return Optional.ofNullable(this.getShipOn()).map(s -> new Vector3d(s.getTransform().getPositionInShip())).orElse(p_sc);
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
      Vec3i v = this.getDirection().m_122436_();
      return new Vector3d((double)v.m_123341_(), (double)v.m_123342_(), (double)v.m_123343_());
   }

   public double muzzleVelocity() {
      return this.muzzleVelocity;
   }

   public double spread() {
      return this.spread;
   }

   public boolean addShipVelocity() {
      return this.addShipVelocity;
   }

   public boolean addShipAngularVelocity() {
      return this.addShipAngularVelocity;
   }

   public int lifeTime() {
      return this.lifeTime;
   }

   public void setLifeTime(int lifeTime) {
      this.lifeTime = lifeTime;
   }

   public ItemStack getFuze() {
      return this.fuzeItem.m_41777_();
   }

   public ItemStack getTracer() {
      return this.tracerItem.m_41777_();
   }

   public boolean hasTracer() {
      return this.tracerItem != ItemStack.f_41583_;
   }

   public boolean noGravity() {
      return this.noGravity;
   }

   public void setNoGravity(boolean noGravity) {
      this.noGravity = noGravity;
   }

   public Vector3d tossOffset() {
      return new Vector3d(this.tossOffset);
   }

   public void setTossOffset(Vector3d tossOffset) {
      this.tossOffset.set(tossOffset);
   }

   public void setMuzzleVelocity(double muzzleVelocity) {
      this.muzzleVelocity = muzzleVelocity;
   }

   public void setAddShipVelocity(boolean addShipVelocity) {
      this.addShipVelocity = addShipVelocity;
   }

   public void setAddShipAngularVelocity(boolean addShipAngularVelocity) {
      this.addShipAngularVelocity = addShipAngularVelocity;
   }

   public void setSpread(double spread) {
      this.spread = spread;
   }

   public void setFuzeItem(ItemStack fuzeItem) {
      this.fuzeItem = fuzeItem.m_41777_();
   }

   public ItemStack tracerItem() {
      return this.tracerItem.m_41777_();
   }

   public void setTracerItem(ItemStack tracerItem) {
      this.tracerItem = tracerItem.m_41777_();
   }

   public AIWeaponEnum currentWeapon() {
      return this.currentWeapon.weapon();
   }

   public void setCurrentWeapon(AIWeaponEnum currentWeapon) {
      this.currentWeapon.setWeapon(currentWeapon);
   }

   public void tickWeapon() {
      this.currentWeapon.tick();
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

   @Override
   public <T extends IAIWeapon> T get(Class<T> type) {
      return (T)(IMultiTossableWeapon.class.isAssignableFrom(type) ? this.currentWeapon : null);
   }

   public void tickFire() {
      if (this.currentRedstone > 0 && this.currentWeapon != null) {
         Vec3i v = this.getDirection().m_122436_();
         this.currentWeapon.fireAt(new Vector3d((double)v.m_123341_(), (double)v.m_123342_(), (double)v.m_123343_()));
      }
   }

   public void onRedstoneUpdate(int signal) {
      this.currentRedstone = signal;
   }

   public int fireCooldown() {
      return this.fireCooldown;
   }

   public void setFireCooldown(int fireCooldown) {
      this.fireCooldown = fireCooldown;
   }

   public int maxRemains() {
      return this.maxRemains;
   }

   public void setMaxRemains(int maxRemains) {
      this.maxRemains = maxRemains;
   }

   public int reloadCooldown() {
      return this.reloadCooldown;
   }

   public void setReloadCooldown(int reloadCooldown) {
      this.reloadCooldown = reloadCooldown;
   }
}
