package com.verr1.taov.blocks.ai_air_weapon;

import com.verr1.cbcswap.converter.ConvertAll;
import com.verr1.cbcswap.projectile.AbstractCannonShaojectile;
import com.verr1.taov.foundation.ai.context.weapon.IMultiTossableWeapon;
import com.verr1.taov.util.VariableTimer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3dc;

public class AIMultiTossableWeapon extends AIWeaponHandlerBase implements IMultiTossableWeapon {
   protected final VariableTimer cooldown = new VariableTimer(0);
   protected AIWeaponEnum weapon = AIWeaponEnum.HE_ROCKET;
   private int remain = 3;

   public AIMultiTossableWeapon(AIWeaponBlockEntity delegate) {
      super(delegate);
   }

   @Override
   public void tick() {
      if (this.cooldown.tick()) {
         this.remain = this.remain == 0 ? this.maxRemain() : this.remain;
         this.cooldown.setNextCooldown(0);
      }
   }

   public void setWeapon(AIWeaponEnum weapon) {
      this.weapon = weapon;
   }

   @Override
   public void fireAt(Vector3dc directionInShip) {
      if (this.cooldown.peek() <= 0 && this.remain() > 0) {
         this.doFire(directionInShip);
         this.remain--;
         this.cooldown.setNextCooldown(this.remain() > 0 ? this.fireCooldown() : this.reloadCooldown());
      }
   }

   public AIWeaponEnum weapon() {
      return this.weapon;
   }

   public void doFire(Vector3dc directionInShip) {
      Vector3dc tossVel = this.tossVelocity(directionInShip);
      Vector3dc tossPosition = this.tossPosition();
      Projectile projectile = this.weapon.group().processor().modify(this.delegate, this.weapon.factory().create(this.delegate));
      double spread = this.spread();
      projectile.m_6034_(tossPosition.x(), tossPosition.y(), tossPosition.z());
      projectile.m_6686_(tossVel.x(), tossVel.y(), tossVel.z(), (float)(tossVel.length() / 20.0), (float)spread);
      if (tossVel.length() > 200.0) {
         AbstractCannonShaojectile shao = ConvertAll.dispatch(projectile, (ServerLevel)projectile.m_9236_());
         if (shao != null) {
            shao.spawn();
            return;
         }
      }

      this.delegate.level().m_7967_(projectile);
   }

   @NotNull
   @Override
   public Object property() {
      return this.weapon.factory().property();
   }

   @Override
   public int remain() {
      return this.remain;
   }

   @Override
   public int cooldown() {
      return this.cooldown.peek();
   }

   public void reset() {
      this.cooldown.setNextCooldown(0);
      this.remain = this.maxRemain();
   }

   @Override
   public boolean available() {
      return this.remain > 0 && this.cooldown.peek() <= 0;
   }

   public int reloadCooldown() {
      return this.delegate.reloadCooldown();
   }

   public int maxRemain() {
      return this.delegate.maxRemains();
   }

   public int fireCooldown() {
      return this.delegate.fireCooldown();
   }
}
