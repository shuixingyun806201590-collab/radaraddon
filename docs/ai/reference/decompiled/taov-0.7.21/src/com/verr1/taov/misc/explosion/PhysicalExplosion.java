package com.verr1.taov.misc.explosion;

import com.google.common.collect.Sets;
import com.mojang.datafixers.util.Pair;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import java.util.Optional;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.loot.LootParams.Builder;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

public class PhysicalExplosion {
   private final Level level;
   private final Vec3 position;
   private final float radius;
   private final PhysExplosionDamageCalculator damageCalculator;
   public Explosion original = null;
   private final ObjectArrayList<BlockPos> toBlow = new ObjectArrayList();

   public PhysicalExplosion(Level level, Vec3 position, float radius, PhysExplosionDamageCalculator damageCalculator) {
      this.level = level;
      this.position = position;
      this.radius = radius;
      this.damageCalculator = damageCalculator;
   }

   public PhysicalExplosion(Explosion original, Level level, float radius) {
      this.level = level;
      this.position = original.getPosition();
      this.radius = radius;
      this.damageCalculator = new PhysExplosionDamageCalculator();
      this.original = original;
   }

   public void explode() {
      Set<BlockPos> set = Sets.newHashSet();
      WorldWithExplosionQuery wwe = new WorldWithExplosionQuery(this.level, ValkyrienSkies.toJOML(this.position), (double)this.radius);
      int i = 16;

      for (int j = 0; j < 16; j++) {
         for (int k = 0; k < 16; k++) {
            for (int l = 0; l < 16; l++) {
               if (j == 0 || j == 15 || k == 0 || k == 15 || l == 0 || l == 15) {
                  double d0 = (double)((float)j / 15.0F * 2.0F - 1.0F);
                  double d1 = (double)((float)k / 15.0F * 2.0F - 1.0F);
                  double d2 = (double)((float)l / 15.0F * 2.0F - 1.0F);
                  double d3 = Math.sqrt(d0 * d0 + d1 * d1 + d2 * d2);
                  d0 /= d3;
                  d1 /= d3;
                  d2 /= d3;
                  float f = this.radius * (0.7F + this.level.f_46441_.m_188501_() * 0.6F);
                  double dist = 0.0;
                  wwe.setDirection(d0, d1, d2);

                  while (f > 0.0F) {
                     for (ExplosionQueryResult res : wwe.get(dist, Integer.MAX_VALUE)) {
                        BlockState blockstate = res.state();
                        FluidState fluidstate = res.fluidState();
                        BlockPos originalPos = res.actualPosition();
                        Optional<Float> optional = this.damageCalculator.getBlockExplosionResistance(this, this.level, originalPos, blockstate, fluidstate);
                        if (optional.isPresent()) {
                           f -= (optional.get() + 0.3F) * 0.3F;
                        }

                        if (f > 0.0F && this.damageCalculator.shouldBlockExplode(this, this.level, originalPos, blockstate, f)) {
                           set.add(originalPos);
                        }

                        if (f <= 0.0F) {
                           break;
                        }
                     }

                     dist += 0.3F;
                     f -= 0.22500001F;
                  }
               }
            }
         }
      }

      this.toBlow.addAll(set);
   }

   public void finalizeExplosion() {
      ObjectArrayList<Pair<ItemStack, BlockPos>> objectarraylist = new ObjectArrayList();
      boolean flag1 = false;
      Util.m_214673_(this.toBlow, this.level.f_46441_);
      ObjectListIterator var3 = this.toBlow.iterator();

      while (var3.hasNext()) {
         BlockPos blockpos = (BlockPos)var3.next();
         BlockState blockstate = this.level.m_8055_(blockpos);
         if (!blockstate.m_60795_()) {
            BlockPos immutable = blockpos.m_7949_();
            this.level.m_46473_().m_6180_("explosion_blocks");
            if (blockstate.canDropFromExplosion(this.level, blockpos, this.original) && this.level instanceof ServerLevel serverlevel) {
               BlockEntity blockentity = blockstate.m_155947_() ? this.level.m_7702_(blockpos) : null;
               Builder lootparams$builder = new Builder(serverlevel)
                  .m_287286_(LootContextParams.f_81460_, Vec3.m_82512_(blockpos))
                  .m_287286_(LootContextParams.f_81463_, ItemStack.f_41583_)
                  .m_287289_(LootContextParams.f_81462_, blockentity)
                  .m_287289_(LootContextParams.f_81455_, null);
               blockstate.m_222967_(serverlevel, blockpos, ItemStack.f_41583_, flag1);
               blockstate.m_287290_(lootparams$builder).forEach(p_46074_ -> addBlockDrops(objectarraylist, p_46074_, immutable));
            }

            blockstate.onBlockExploded(this.level, blockpos, this.original);
            this.level.m_46473_().m_7238_();
         }
      }

      var3 = objectarraylist.iterator();

      while (var3.hasNext()) {
         Pair<ItemStack, BlockPos> pair = (Pair<ItemStack, BlockPos>)var3.next();
         Block.m_49840_(this.level, (BlockPos)pair.getSecond(), (ItemStack)pair.getFirst());
      }
   }

   private static void addBlockDrops(ObjectArrayList<Pair<ItemStack, BlockPos>> p_46068_, ItemStack p_46069_, BlockPos p_46070_) {
      int i = p_46068_.size();

      for (int j = 0; j < i; j++) {
         Pair<ItemStack, BlockPos> pair = (Pair<ItemStack, BlockPos>)p_46068_.get(j);
         ItemStack itemstack = (ItemStack)pair.getFirst();
         if (ItemEntity.m_32026_(itemstack, p_46069_)) {
            ItemStack itemstack1 = ItemEntity.m_32029_(itemstack, p_46069_, 16);
            p_46068_.set(j, Pair.of(itemstack1, (BlockPos)pair.getSecond()));
            if (p_46069_.m_41619_()) {
               return;
            }
         }
      }

      p_46068_.add(Pair.of(p_46069_, p_46070_));
   }
}
