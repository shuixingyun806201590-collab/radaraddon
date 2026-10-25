package com.verr1.taov.foundation.data.battles;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.battles.battle_consequences.AbstractBattleConsequence;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public class TaovBattleData {
   public static final Serializer<TaovBattleData> SER = SerializeUtils.of(TaovBattleData::serialize, TaovBattleData::deserialize);
   public int range;
   public boolean withFaction;
   public long faction;
   public boolean withTeam;
   public String team;
   public double progress;
   public int eliteLeft;
   public int strength;
   public BlockPos pos;
   public String pool;
   public int timeLeft;
   public BattleType battleType;
   public Map<String, Double> battleContributions;
   public int maxAICount;
   public int maxAIStrength;
   public boolean isInvasion = false;
   public List<AbstractBattleConsequence> winConsequences = new ArrayList<>();
   public List<AbstractBattleConsequence> loseConsequences = new ArrayList<>();

   public TaovBattleData(
      int range,
      boolean withFaction,
      long faction,
      boolean withTeam,
      String team,
      double progress,
      int eliteLeft,
      int strength,
      BlockPos pos,
      String pool,
      int timeLeft,
      BattleType battleType,
      Map<String, Double> battleContributions,
      int maxAICount,
      int maxAIStrength,
      boolean isInvasion,
      List<AbstractBattleConsequence> winConsequences,
      List<AbstractBattleConsequence> loseConsequences
   ) {
      this.range = range;
      this.withFaction = withFaction;
      this.faction = faction;
      this.withTeam = withTeam;
      this.team = team;
      this.progress = progress;
      this.eliteLeft = eliteLeft;
      this.strength = strength;
      this.pos = pos;
      this.pool = pool;
      this.timeLeft = timeLeft;
      this.battleType = battleType;
      this.battleContributions = battleContributions;
      this.maxAICount = maxAICount;
      this.maxAIStrength = maxAIStrength;
      this.isInvasion = isInvasion;
      this.winConsequences = winConsequences;
      this.loseConsequences = loseConsequences;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("range", SerializeUtils.INT.serialize(this.range))
         .withCompound("withFaction", SerializeUtils.BOOLEAN.serialize(this.withFaction))
         .withCompound("faction", SerializeUtils.LONG.serialize(this.faction))
         .withCompound("withTeam", SerializeUtils.BOOLEAN.serialize(this.withTeam))
         .withCompound("team", SerializeUtils.STRING.serialize(this.team))
         .withCompound("progress", SerializeUtils.DOUBLE.serialize(this.progress))
         .withCompound("eliteLeft", SerializeUtils.INT.serialize(this.eliteLeft))
         .withCompound("strength", SerializeUtils.INT.serialize(this.strength))
         .withCompound("pos", SerializeUtils.BLOCK_POS.serialize(this.pos))
         .withCompound("pool", SerializeUtils.STRING.serialize(this.pool))
         .withCompound("timeLeft", SerializeUtils.INT.serialize(this.timeLeft))
         .withCompound("battleType", SerializeUtils.ofEnum(BattleType.class).serialize(this.battleType))
         .withCompound("battleContributions", SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.DOUBLE).serialize(this.battleContributions))
         .withCompound("maxAICount", SerializeUtils.INT.serialize(this.maxAICount))
         .withCompound("maxAIStrength", SerializeUtils.INT.serialize(this.maxAIStrength))
         .withCompound("isInvasion", SerializeUtils.BOOLEAN.serialize(this.isInvasion))
         .withCompound("winConsequences", SerializeUtils.ofList(AbstractBattleConsequence.SER).serialize(this.winConsequences))
         .withCompound("loseConsequences", SerializeUtils.ofList(AbstractBattleConsequence.SER).serialize(this.loseConsequences))
         .build();
   }

   public static TaovBattleData deserialize(CompoundTag tag) {
      return new TaovBattleData(
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("range")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("withFaction")),
         (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("faction")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("withTeam")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("team")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("progress")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("eliteLeft")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("strength")),
         (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("pos")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("pool")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("timeLeft")),
         (BattleType)SerializeUtils.ofEnum(BattleType.class).deserialize(tag.m_128469_("battleType")),
         (Map<String, Double>)SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.DOUBLE).deserialize(tag.m_128469_("battleContributions")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("maxAICount")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("maxAIStrength")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isInvasion")),
         (List<AbstractBattleConsequence>)SerializeUtils.ofList(AbstractBattleConsequence.SER).deserialize(tag.m_128469_("winConsequences")),
         (List<AbstractBattleConsequence>)SerializeUtils.ofList(AbstractBattleConsequence.SER).deserialize(tag.m_128469_("loseConsequences"))
      );
   }

   public static TaovBattleData create() {
      return new TaovBattleData(
         0,
         false,
         0L,
         false,
         "cainiao",
         0.0,
         0,
         0,
         new BlockPos(0, 0, 0),
         "taov_core:common_ship",
         0,
         BattleType.NAVAL,
         new HashMap<>(),
         1,
         0,
         false,
         new ArrayList<>(),
         new ArrayList<>()
      );
   }
}
