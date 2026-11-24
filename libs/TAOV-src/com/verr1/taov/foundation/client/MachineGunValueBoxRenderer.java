package com.verr1.taov.foundation.client;

import com.mojang.datafixers.util.Pair;
import com.simibubi.create.AllItems;
import com.simibubi.create.CreateClient;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBox;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBox.TextValueBox;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.simibubi.create.foundation.utility.Components;
import com.simibubi.create.foundation.utility.Lang;
import com.verr1.taov.blocks.gun.machine.MachineGunOffsetScrollValueBehaviour;
import com.verr1.taov.foundation.client.api.Tickable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class MachineGunValueBoxRenderer implements Tickable {
   private static final AABB VALUE_BOX_BB = new AABB(Vec3.f_82478_, Vec3.f_82478_).m_82400_(0.5).m_82310_(0.0, 0.0, -0.5).m_82386_(0.0, 0.0, -0.125);
   private final Set<Object> activeSlots = new HashSet<>();

   @Override
   public void tick() {
      Minecraft mc = Minecraft.m_91087_();
      ClientLevel level = mc.f_91073_;
      Player player = mc.f_91074_;
      HitResult target = mc.f_91077_;
      Set<Object> nextSlots = new HashSet<>();
      if (level != null && player != null && target instanceof BlockHitResult hit) {
         BlockPos pos = hit.m_82425_();
         Direction face = hit.m_82434_();
         this.renderBehaviour(level, pos, face, target, nextSlots, MachineGunOffsetScrollValueBehaviour.HORIZONTAL_TYPE);
         this.renderBehaviour(level, pos, face, target, nextSlots, MachineGunOffsetScrollValueBehaviour.VERTICAL_TYPE);
         this.syncSlots(nextSlots);
      } else {
         this.syncSlots(nextSlots);
      }
   }

   private void renderBehaviour(
      ClientLevel level, BlockPos pos, Direction face, HitResult target, Set<Object> nextSlots, BehaviourType<MachineGunOffsetScrollValueBehaviour> type
   ) {
      MachineGunOffsetScrollValueBehaviour behaviour = (MachineGunOffsetScrollValueBehaviour)BlockEntityBehaviour.get(level, pos, type);
      Object slot = Pair.of(type, pos);
      if (behaviour != null && behaviour.isActive()) {
         boolean highlight = behaviour.testHit(target.m_82450_());
         this.addBox(pos, face, behaviour, highlight, slot);
         nextSlots.add(slot);
         if (highlight) {
            List<MutableComponent> tip = new ArrayList<>();
            tip.add(behaviour.label.m_6881_());
            tip.add(Lang.translateDirect("gui.value_settings.hold_to_edit", new Object[0]));
            CreateClient.VALUE_SETTINGS_HANDLER.showHoverTip(tip);
         }
      } else {
         CreateClient.OUTLINER.remove(slot);
      }
   }

   private void addBox(BlockPos pos, Direction face, ScrollValueBehaviour behaviour, boolean highlight, Object slot) {
      ValueBox box = new TextValueBox(behaviour.label, VALUE_BOX_BB, pos, Components.literal(behaviour.formatValue()));
      box.passive(!highlight).wideOutline();
      CreateClient.OUTLINER.showValueBox(slot, box.transform(behaviour.getSlotPositioning())).highlightFace(face);
   }

   private void syncSlots(Set<Object> nextSlots) {
      for (Object slot : this.activeSlots) {
         if (!nextSlots.contains(slot)) {
            CreateClient.OUTLINER.remove(slot);
         }
      }

      this.activeSlots.clear();
      this.activeSlots.addAll(nextSlots);
   }

   private static boolean isHoldingWrench(Player player) {
      return AllItems.WRENCH.isIn(player.m_21205_()) || AllItems.WRENCH.isIn(player.m_21206_());
   }
}
