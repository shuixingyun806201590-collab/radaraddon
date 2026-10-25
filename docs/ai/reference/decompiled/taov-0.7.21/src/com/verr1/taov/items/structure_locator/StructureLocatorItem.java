package com.verr1.taov.items.structure_locator;

import com.mojang.datafixers.util.Pair;
import com.verr1.taov.util.TaovMinecraftUtils;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.ritchiesprojectilelib.RitchiesProjectileLib;

public class StructureLocatorItem extends Item {
   public StructureLocatorItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      super.m_7203_(level, player, hand);
      if (level.m_5776_()) {
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      } else {
         ItemStack stack = player.m_21120_(hand);
         CompoundTag tag = stack.m_41783_();
         if (tag == null) {
            return InteractionResultHolder.m_19100_(stack);
         } else if (!tag.m_128441_("StructureTag")) {
            return InteractionResultHolder.m_19100_(stack);
         } else {
            String structureTag = tag.m_128461_("StructureTag");
            int radius = tag.m_128451_("Radius") == 0 ? 3500 : tag.m_128451_("Radius");
            TagKey<Structure> tagKey = TagKey.m_203882_(Registries.f_256944_, new ResourceLocation(structureTag));
            Vec3 position = player.m_20182_();
            BlockPos pos = new BlockPos((int)position.f_82479_, (int)position.f_82480_, (int)position.f_82481_);
            Pair<BlockPos, Holder<Structure>> result = TaovMinecraftUtils.findNearestStructureByTag((ServerLevel)level, pos, tagKey, radius, false);
            if (result == null) {
               player.m_213846_(Component.m_237115_(stack.m_41778_() + ".fail"));
               return InteractionResultHolder.m_19100_(stack);
            } else {
               BlockPos structurePos = (BlockPos)result.getFirst();
               ChunkPos cPos = new ChunkPos(structurePos);

               for (int i = -3; i <= 3; i++) {
                  for (int j = -3; j <= 3; j++) {
                     RitchiesProjectileLib.queueForceLoad((ServerLevel)level, cPos.f_45578_ + i, cPos.f_45579_ + j);
                  }
               }

               player.m_213846_(Component.m_237110_(stack.m_41778_() + ".location", new Object[]{structurePos.m_123341_(), structurePos.m_123343_()}));
               player.m_21120_(hand).m_41774_(1);
               player.m_36335_().m_41524_(this, 300);
               return InteractionResultHolder.m_19090_(player.m_21120_(hand));
            }
         }
      }
   }
}
