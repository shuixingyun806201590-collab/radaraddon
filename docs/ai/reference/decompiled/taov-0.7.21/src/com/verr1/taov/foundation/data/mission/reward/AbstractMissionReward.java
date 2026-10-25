package com.verr1.taov.foundation.data.mission.reward;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.index.TaovMissionRewards;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public abstract class AbstractMissionReward {
   public static final Serializer<AbstractMissionReward> SER = SerializeUtils.of(AbstractMissionReward::serialize, AbstractMissionReward::deserialize);
   public static final String DISPLAY_PREFIX = "screen.taov_core.mission";

   public abstract String typeId();

   public void handleReward(ServerLevel level, String team) {
   }

   public void onClaim(ServerLevel level, ServerPlayer player) {
   }

   public void initProcess(ServerLevel level, BlockPos pos, int missionLevel) {
   }

   protected void writeExtra(CompoundTag tag) {
   }

   protected void readExtra(CompoundTag tag) {
   }

   public List<Component> getDisplayComponents() {
      return new ArrayList<>();
   }

   public List<ItemStack> getDisplayStacks() {
      return new ArrayList<>();
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("id", this.typeId());
      CompoundTag extra = new CompoundTag();
      this.writeExtra(extra);
      tag.m_128365_("extra", extra);
      return tag;
   }

   public static AbstractMissionReward deserialize(CompoundTag tag) {
      String id = tag.m_128461_("id");
      AbstractMissionReward t = TaovMissionRewards.create(id);
      t.readExtra(tag.m_128469_("extra"));
      return t;
   }

   public AbstractMissionReward copy() {
      return (AbstractMissionReward)SER.deserialize(this.serialize());
   }
}
