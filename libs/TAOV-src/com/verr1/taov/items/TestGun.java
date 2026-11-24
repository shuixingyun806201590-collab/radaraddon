package com.verr1.taov.items;

import com.cainiao1053.cbcmoreshells.CBCMSEntityTypes;
import com.cainiao1053.cbcmoreshells.munitions.big_cannon.FuzedCannonTorpedoProjectile;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.FuzedRackedProjectile;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.index.TaovItems;
import java.util.function.BiConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import rbasamoyai.createbigcannons.index.CBCEntityTypes;
import rbasamoyai.createbigcannons.index.CBCItems;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;

public class TestGun extends Item {
   public static float COMMON_SPEED = 9.0F;
   public static Serializer<TestGun.Mode> MODE_SERIALIZER = SerializeUtils.ofEnum(TestGun.Mode.class);

   public TestGun(Properties p_41383_) {
      super(p_41383_);
   }

   @NotNull
   public InteractionResultHolder<ItemStack> m_7203_(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
      if (player.m_6144_()) {
         cycle(player.m_21120_(hand), player);
         return new InteractionResultHolder(InteractionResult.SUCCESS, player.m_21120_(hand));
      } else {
         InteractionResultHolder<ItemStack> res = super.m_7203_(level, player, hand);
         if (level.f_46443_) {
            return res;
         } else {
            ServerLevel serverLevel = (ServerLevel)level;
            ItemStack stack = player.m_21120_(hand);
            TestGun.Mode fireMode = (TestGun.Mode)MODE_SERIALIZER.deserialize(stack.m_41784_().m_128469_("mode"));
            fireMode.shooter.accept(serverLevel, player);
            return res;
         }
      }
   }

   public static void cycle(ItemStack stack, Player player) {
      TestGun.Mode fireMode = (TestGun.Mode)MODE_SERIALIZER.deserialize(stack.m_41784_().m_128469_("mode"));
      TestGun.Mode next = fireMode.cycle();
      stack.m_41784_().m_128365_("mode", MODE_SERIALIZER.serialize(next));
      player.m_5661_(Component.m_237113_("setting fire mode at: " + next), true);
   }

   public static <T extends AbstractCannonProjectile> void fire(ServerLevel level, Player player, EntityType<T> type) {
      T t = (T)type.m_20615_(level);
      if (t != null) {
         Vec3 p = player.m_146892_();
         Vec3 view = player.m_20252_(1.0F);
         Vec3 v = view.m_82490_((double)COMMON_SPEED);
         t.m_146884_(p.m_82549_(view));
         t.m_5602_(player);
         if (t instanceof FuzedBigCannonProjectile r) {
            ItemStack fuze = new ItemStack(TaovItems.VS_PROXIMITY_FUZE);
            CompoundTag tag = fuze.m_41784_();
            tag.m_128379_("Armed", true);
            tag.m_128405_("DetonationDistance", 5);
            r.setFuze(fuze);
         }

         if (t instanceof FuzedRackedProjectile r) {
            r.setLifetime(400);
            r.setFuze(new ItemStack(CBCItems.IMPACT_FUZE));
         }

         if (t instanceof FuzedCannonTorpedoProjectile r) {
            r.setLifetime(400);
            r.setFuze(new ItemStack(CBCItems.IMPACT_FUZE));
         }

         t.m_6686_(v.f_82479_, v.f_82480_, v.f_82481_, (float)v.m_82553_(), 0.0F);
         level.m_7967_(t);
      }
   }

   public static <T extends AbstractCannonProjectile> BiConsumer<ServerLevel, Player> create(EntityType<T> type) {
      return (level, player) -> fire(level, player, type);
   }

   public static enum Mode {
      CBC_AP(TestGun.create((EntityType)CBCEntityTypes.AP_SHOT.get())),
      CBC_APHE(TestGun.create((EntityType)CBCEntityTypes.AP_SHELL.get())),
      CBCMS_TORPEDO(TestGun.create((EntityType)CBCMSEntityTypes.LONG_RANGE_TORPEDO.get())),
      CBCMS_BOUNCER(TestGun.create((EntityType)CBCMSEntityTypes.APHE_BOUNCING_BOMB.get())),
      CBCMS_ROCKET(TestGun.create((EntityType)CBCMSEntityTypes.APHE_ROCKET.get())),
      PHYS_EXP(TestGun.create((EntityType)TaovEntities.DEBUG_HE.get()));

      final BiConsumer<ServerLevel, Player> shooter;

      private Mode(BiConsumer<ServerLevel, Player> shooter) {
         this.shooter = shooter;
      }

      TestGun.Mode cycle() {
         return values()[(this.ordinal() + 1) % values().length];
      }
   }
}
