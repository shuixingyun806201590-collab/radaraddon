package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.team.TeamBuffs;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

public class TaovPlayerStatsData {
   public static final Serializer<TaovPlayerStatsData> SER = SerializeUtils.of(TaovPlayerStatsData::serialize, TaovPlayerStatsData::deserialize);
   public String teamKey;
   public double reputation;
   public int playerLevel;
   public double experience;
   public boolean challengePeriod;
   public boolean allied;
   public long allyFactionId;
   public int relationSupport;
   public int currentTonnage;
   public int maxShips;
   public boolean isMetropolitan;
   public TeamBuffs teamBuffs;
   public int maxDeployedAlly;
   public boolean noPirates;
   public List<String> allies = new ArrayList<>();

   public TaovPlayerStatsData(
      String teamKey,
      double reputation,
      int playerLevel,
      double experience,
      boolean challengePeriod,
      boolean allied,
      long allyFactionId,
      int relationSupport,
      int currentTonnage,
      int maxShips,
      boolean isMetropolitan,
      TeamBuffs teamBuffs,
      int maxDeployedAlly,
      boolean noPirates,
      List<String> allies
   ) {
      this.teamKey = teamKey;
      this.reputation = reputation;
      this.playerLevel = playerLevel;
      this.experience = experience;
      this.challengePeriod = challengePeriod;
      this.allied = allied;
      this.allyFactionId = allyFactionId;
      this.relationSupport = relationSupport;
      this.currentTonnage = currentTonnage;
      this.maxShips = maxShips;
      this.isMetropolitan = isMetropolitan;
      this.teamBuffs = teamBuffs;
      this.maxDeployedAlly = maxDeployedAlly;
      this.noPirates = noPirates;
      this.allies = allies;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("teamKey", SerializeUtils.STRING.serialize(this.teamKey))
         .withCompound("reputation", SerializeUtils.DOUBLE.serialize(this.reputation))
         .withCompound("playerLevel", SerializeUtils.INT.serialize(this.playerLevel))
         .withCompound("experience", SerializeUtils.DOUBLE.serialize(this.experience))
         .withCompound("challengePeriod", SerializeUtils.BOOLEAN.serialize(this.challengePeriod))
         .withCompound("allied", SerializeUtils.BOOLEAN.serialize(this.allied))
         .withCompound("allyFactionId", SerializeUtils.LONG.serialize(this.allyFactionId))
         .withCompound("relationSupport", SerializeUtils.INT.serialize(this.relationSupport))
         .withCompound("currentTonnage", SerializeUtils.INT.serialize(this.currentTonnage))
         .withCompound("maxShips", SerializeUtils.INT.serialize(this.maxShips))
         .withCompound("isMetropolitan", SerializeUtils.BOOLEAN.serialize(this.isMetropolitan))
         .withCompound("teamBuffs", TeamBuffs.SER.serialize(this.teamBuffs))
         .withCompound("maxDeployedAlly", SerializeUtils.INT.serialize(this.maxDeployedAlly))
         .withCompound("noPirates", SerializeUtils.BOOLEAN.serialize(this.noPirates))
         .withCompound("allies", SerializeUtils.ofList(SerializeUtils.STRING).serialize(this.allies))
         .build();
   }

   public static TaovPlayerStatsData deserialize(CompoundTag tag) {
      return new TaovPlayerStatsData(
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("teamKey")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("reputation")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("playerLevel")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("experience")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("challengePeriod")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("allied")),
         (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("allyFactionId")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("relationSupport")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("currentTonnage")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("maxShips")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isMetropolitan")),
         (TeamBuffs)TeamBuffs.SER.deserialize(tag.m_128469_("teamBuffs")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("maxDeployedAlly")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("noPirates")),
         (List<String>)SerializeUtils.ofList(SerializeUtils.STRING).deserialize(tag.m_128469_("allies"))
      );
   }

   public static TaovPlayerStatsData getDefault() {
      return new TaovPlayerStatsData("", 1.0, 0, 0.0, false, false, 0L, 0, 0, 8, false, TeamBuffs.getDefault(), 1, false, new ArrayList<>());
   }
}
