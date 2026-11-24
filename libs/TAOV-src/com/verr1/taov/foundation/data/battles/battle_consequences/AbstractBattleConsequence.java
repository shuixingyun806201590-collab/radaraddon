package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public abstract class AbstractBattleConsequence {
   public static final Serializer<AbstractBattleConsequence> SER = SerializeUtils.of(
      AbstractBattleConsequence::serialize, AbstractBattleConsequence::deserialize
   );
   public static final String CONSEQUENCE_PREFIX = "screen.taov_core.consequence";
   public int weight;

   public AbstractBattleConsequence(int weight) {
      this.weight = weight;
   }

   public abstract String typeId();

   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, double percentage) {
   }

   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
   }

   public List<Component> getDescription() {
      return new ArrayList<>();
   }

   protected void writeExtra(CompoundTag tag) {
   }

   protected void readExtra(CompoundTag tag) {
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("id", this.typeId());
      tag.m_128405_("weight", this.weight);
      CompoundTag extra = new CompoundTag();
      this.writeExtra(extra);
      tag.m_128365_("extra", extra);
      return tag;
   }

   public static AbstractBattleConsequence deserialize(CompoundTag tag) {
      String id = tag.m_128461_("id");
      AbstractBattleConsequence consequence = TaovBattleConsequences.create(id);
      consequence.weight = tag.m_128451_("weight");
      consequence.readExtra(tag.m_128469_("extra"));
      return consequence;
   }

   public AbstractBattleConsequence copy() {
      return (AbstractBattleConsequence)SER.deserialize(this.serialize());
   }
}
