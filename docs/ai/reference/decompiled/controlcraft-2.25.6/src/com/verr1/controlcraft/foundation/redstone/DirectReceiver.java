package com.verr1.controlcraft.foundation.redstone;

import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.type.descriptive.MiscDescription;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import kotlin.Pair;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class DirectReceiver {
   final List<DirectSlotGroup> groups = new ArrayList<>();
   final List<DirectSlotGroup> view = Collections.unmodifiableList(this.groups);

   public DirectReceiver register(NumericField field, DirectReceiver.InitContext... initContexts) {
      SlotType main = initContexts[0].type.toMain();
      List<DirectSlotControl> controls = new ArrayList<>();
      Arrays.stream(initContexts).forEach(t -> controls.add(new DirectSlotControl(t.type()).suggest(t.suggest(), t.type().isBoolean())));
      this.groups.add(new DirectSlotGroup(field, main, controls));
      return this;
   }

   public DirectReceiver register(NumericField field, DirectReceiver.InitContext initContexts, int duplicate) {
      SlotType main = initContexts.type;
      List<DirectSlotControl> controls = new ArrayList<>();

      for (int i = 0; i < duplicate; i++) {
         controls.add(new DirectSlotControl(initContexts.type()).suggest(initContexts.suggest(), initContexts.type().isBoolean()));
      }

      this.groups.add(new DirectSlotGroup(field, main, controls));
      return this;
   }

   public List<DirectSlotGroup> view() {
      return this.view;
   }

   public void accept(int signal, Direction direction) {
      List<Pair<DirectSlotGroup, DirectSlotControl>> toUpdate = new ArrayList<>(this.groups.size());
      this.groups.forEach(g -> g.controls.stream().filter(c -> c.direction.test(direction)).forEach(c -> {
            c.store((double)signal / 15.0);
            toUpdate.add(new Pair(g, c));
         }));
      toUpdate.forEach(p -> this.update((DirectSlotGroup)p.getFirst(), (DirectSlotControl)p.getSecond()));
   }

   private void update(DirectSlotGroup group, DirectSlotControl control) {
      List<Double> all = group.controls.stream().map(DirectSlotControl::latestValue).toList();
      double thisValue = control.latestValue();
      group.field.apply(group.policy.mapping.apply(all, thisValue));
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128405_("size", this.groups.size());

      for (int i = 0; i < this.groups.size(); i++) {
         CompoundTag groupTag = this.groups.get(i).serialize();
         tag.m_128365_("group_" + i, groupTag);
      }

      return tag;
   }

   public void deserialize(CompoundTag tag) {
      for (int i = 0; i < this.groups.size(); i++) {
         CompoundTag groupTag = tag.m_128469_("group_" + i);
         this.groups.get(i).deserialize(groupTag);
      }
   }

   public void deserializeClientView(CompoundTag tag) {
      int size = tag.m_128451_("size");
      this.groups.clear();

      for (int i = 0; i < size; i++) {
         CompoundTag groupTag = tag.m_128469_("group_" + i);
         this.groups.add(new DirectSlotGroup(NumericField.EMPTY, SlotType.NONE, new ArrayList<>()));
         this.groups.get(i).deserializeClientView(groupTag);
      }
   }

   @OnlyIn(Dist.CLIENT)
   public boolean makeToolTip(List<Component> tooltip, boolean $) {
      Direction dir = MinecraftUtils.lookingAtFaceDirection();
      if (dir == null) {
         return true;
      } else {
         tooltip.add(
            Component.m_237113_("    ")
               .m_7220_(MiscDescription.FACE_BOUND.specificFlat())
               .m_130940_(ChatFormatting.AQUA)
               .m_7220_(Component.m_237113_(" [" + dir.m_122433_() + "]:").m_130940_(ChatFormatting.LIGHT_PURPLE))
         );
         this.groups
            .forEach(
               g -> g.controls
                     .stream()
                     .filter(c -> c.direction.test(dir))
                     .forEach(
                        c -> {
                           int index = g.controls.indexOf(c);
                           tooltip.add(
                              c.type()
                                 .asComponent()
                                 .m_6881_()
                                 .m_130938_(s -> s.m_131140_(ChatFormatting.AQUA))
                                 .m_7220_(Component.m_237113_(" [" + index + "]").m_130940_(ChatFormatting.LIGHT_PURPLE).m_130940_(ChatFormatting.ITALIC))
                           );
                        }
                     )
            );
         return true;
      }
   }

   public static record InitContext(SlotType type, Couple<Double> suggest) {
   }
}
