package com.verr1.taov.foundation.data.battles;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public class TaovBattleData {
   public static final Serializer<TaovBattleData> SER = SerializeUtils.of(TaovBattleData::serialize, TaovBattleData::deserialize);
   public int range;
   public boolean withIsland;
   public long island;
   public double progress;
   public int eliteLeft;
   public int strength;
   public BlockPos pos;
   public String pool;
   public int timeLeft;
   public BattleType battleType;
   public Map<String, Double> battleContributions;
   public int maxAICount;

   public TaovBattleData(
      int range,
      boolean withIsland,
      long island,
      double progress,
      int eliteLeft,
      int strength,
      BlockPos pos,
      String pool,
      int timeLeft,
      BattleType battleType,
      Map<String, Double> battleContributions,
      int maxAICount
   ) {
      this.range = range;
      this.withIsland = withIsland;
      this.island = island;
      this.progress = progress;
      this.eliteLeft = eliteLeft;
      this.strength = strength;
      this.pos = pos;
      this.pool = pool;
      this.timeLeft = timeLeft;
      this.battleType = battleType;
      this.battleContributions = battleContributions;
      this.maxAICount = maxAICount;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("range", SerializeUtils.INT.serialize(this.range))
         .withCompound("withIsland", SerializeUtils.BOOLEAN.serialize(this.withIsland))
         .withCompound("island", SerializeUtils.LONG.serialize(this.island))
         .withCompound("progress", SerializeUtils.DOUBLE.serialize(this.progress))
         .withCompound("eliteLeft", SerializeUtils.INT.serialize(this.eliteLeft))
         .withCompound("strength", SerializeUtils.INT.serialize(this.strength))
         .withCompound("pos", SerializeUtils.BLOCK_POS.serialize(this.pos))
         .withCompound("pool", SerializeUtils.STRING.serialize(this.pool))
         .withCompound("timeLeft", SerializeUtils.INT.serialize(this.timeLeft))
         .withCompound("battleType", SerializeUtils.ofEnum(BattleType.class).serialize(this.battleType))
         .withCompound("battleContributions", SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.DOUBLE).serialize(this.battleContributions))
         .withCompound("maxAICount", SerializeUtils.INT.serialize(this.maxAICount))
         .build();
   }

   public static TaovBattleData deserialize(CompoundTag tag) {
      return new TaovBattleData(
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("range")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("withIsland")),
         (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("island")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("progress")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("eliteLeft")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("strength")),
         (BlockPos)SerializeUtils.BLOCK_POS.deserialize(tag.m_128469_("pos")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("pool")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("timeLeft")),
         (BattleType)SerializeUtils.ofEnum(BattleType.class).deserialize(tag.m_128469_("battleType")),
         (Map<String, Double>)SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.DOUBLE).deserialize(tag.m_128469_("battleContributions")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("maxAICount"))
      );
   }

   public static TaovBattleData create() {
      return new TaovBattleData(0, false, 0L, 0.0, 0, 0, new BlockPos(0, 0, 0), "taov_core:common_ship", 0, BattleType.NAVAL, new HashMap<>(), 1);
   }
}
