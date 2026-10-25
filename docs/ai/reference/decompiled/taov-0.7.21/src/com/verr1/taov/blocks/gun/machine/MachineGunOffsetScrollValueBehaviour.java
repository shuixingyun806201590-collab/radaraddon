package com.verr1.taov.blocks.gun.machine;

import com.google.common.collect.ImmutableList;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsFormatter;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour.ValueSettings;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import com.simibubi.create.foundation.utility.Components;
import java.util.Locale;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;

public class MachineGunOffsetScrollValueBehaviour extends ScrollValueBehaviour {
   public static final BehaviourType<MachineGunOffsetScrollValueBehaviour> HORIZONTAL_TYPE = new BehaviourType("machine_gun_horizontal");
   public static final BehaviourType<MachineGunOffsetScrollValueBehaviour> VERTICAL_TYPE = new BehaviourType("machine_gun_vertical");
   public static final int MAX_OFFSET_STEPS = 24;
   private final String clipboardKey;
   private final String nbtKey;
   private final BehaviourType<?> type;

   public MachineGunOffsetScrollValueBehaviour(
      Component label, SmartBlockEntity blockEntity, ValueBoxTransform slot, String clipboardKey, BehaviourType<?> type
   ) {
      super(label, blockEntity, slot);
      this.clipboardKey = clipboardKey;
      this.nbtKey = clipboardKey + "Value";
      this.type = type;
      this.between(-24, 24);
      this.withFormatter(this::formatValueDisplay);
      this.requiresWrench();
   }

   public boolean onlyVisibleWithWrench() {
      return false;
   }

   public BehaviourType<?> getType() {
      return this.type;
   }

   public boolean isHorizontal() {
      return this.type == HORIZONTAL_TYPE;
   }

   public void write(CompoundTag nbt, boolean clientPacket) {
      nbt.m_128405_(this.nbtKey, this.value);
   }

   public void read(CompoundTag nbt, boolean clientPacket) {
      this.value = nbt.m_128451_(this.nbtKey);
   }

   public ValueSettingsBoard createBoard(Player player, BlockHitResult hitResult) {
      return new ValueSettingsBoard(
         this.label, 24, 8, ImmutableList.of(Components.literal("-"), Components.literal("+")), new ValueSettingsFormatter(this::formatSettings)
      );
   }

   public void setValueSettings(Player player, ValueSettings valueSetting, boolean ctrlHeld) {
      int magnitude = Math.max(0, Math.min(24, valueSetting.value()));
      int signed = valueSetting.row() == 0 ? -magnitude : magnitude;
      if (!valueSetting.equals(this.getValueSettings())) {
         this.playFeedbackSound(this);
      }

      this.setValue(signed);
   }

   public ValueSettings getValueSettings() {
      return new ValueSettings(this.value < 0 ? 0 : 1, Math.abs(this.value));
   }

   public String getClipboardKey() {
      return this.clipboardKey;
   }

   private MutableComponent formatSettings(ValueSettings settings) {
      int signed = settings.row() == 0 ? -settings.value() : settings.value();
      return Components.literal(this.formatValueDisplay(signed));
   }

   private String formatValueDisplay(int rawValue) {
      double blockOffset = (double)rawValue / 16.0;
      return String.format(Locale.ROOT, "%.2f", blockOffset);
   }
}
