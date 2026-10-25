package com.verr1.taov.foundation.data.battles;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

public class AIVehicleBlackboard {
   public static final Serializer<AIVehicleBlackboard> SER = SerializeUtils.of(AIVehicleBlackboard::serialize, AIVehicleBlackboard::deserialize);
   public String namespace;
   public String name;
   public String type;
   public String profession;
   public int strength;
   public double hpRemain;
   public boolean isFriendly;
   public boolean hasBelonging;
   public long belongs;
   public long faction;
   public boolean isElite;
   public boolean isInBattle;
   public long battle;
   public boolean isInFleet;
   public long fleet;
   public int generateDistance;
   public boolean hired;
   public String team;
   public double buffLevel;
   public Map<String, Double> contribution;
   public List<String> allies;
   public AITargetingTypes targetingType;
   public boolean dropLoots;
   public int maxTime = -1;

   public AIVehicleBlackboard(
      String namespace,
      String name,
      String type,
      String profession,
      int strength,
      double hpRemain,
      boolean isFriendly,
      boolean hasBelonging,
      long belongs,
      long faction,
      boolean isElite,
      boolean isInBattle,
      long battle,
      boolean isInFleet,
      long fleet,
      int generateDistance,
      boolean hired,
      String team,
      double buffLevel,
      Map<String, Double> contribution,
      List<String> allies,
      AITargetingTypes targetingType,
      boolean dropLoots,
      int maxTime
   ) {
      this.namespace = namespace;
      this.name = name;
      this.type = type;
      this.profession = profession;
      this.strength = strength;
      this.hpRemain = hpRemain;
      this.isFriendly = isFriendly;
      this.hasBelonging = hasBelonging;
      this.belongs = belongs;
      this.faction = faction;
      this.isElite = isElite;
      this.isInBattle = isInBattle;
      this.battle = battle;
      this.isInFleet = isInFleet;
      this.fleet = fleet;
      this.generateDistance = generateDistance;
      this.hired = hired;
      this.team = team;
      this.buffLevel = buffLevel;
      this.contribution = contribution;
      this.allies = allies;
      this.targetingType = targetingType;
      this.dropLoots = dropLoots;
      this.maxTime = maxTime;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128365_("namespace", SerializeUtils.STRING.serialize(this.namespace));
      tag.m_128365_("name", SerializeUtils.STRING.serialize(this.name));
      tag.m_128365_("type", SerializeUtils.STRING.serialize(this.type));
      tag.m_128365_("profession", SerializeUtils.STRING.serialize(this.profession));
      tag.m_128365_("strength", SerializeUtils.INT.serialize(this.strength));
      tag.m_128365_("hpRemain", SerializeUtils.DOUBLE.serialize(this.hpRemain));
      tag.m_128365_("isFriendly", SerializeUtils.BOOLEAN.serialize(this.isFriendly));
      tag.m_128365_("hasBelonging", SerializeUtils.BOOLEAN.serialize(this.hasBelonging));
      tag.m_128365_("belongs", SerializeUtils.LONG.serialize(this.belongs));
      tag.m_128365_("faction", SerializeUtils.LONG.serialize(this.faction));
      tag.m_128365_("isElite", SerializeUtils.BOOLEAN.serialize(this.isElite));
      tag.m_128365_("isInBattle", SerializeUtils.BOOLEAN.serialize(this.isInBattle));
      tag.m_128365_("battle", SerializeUtils.LONG.serialize(this.battle));
      tag.m_128365_("isInFleet", SerializeUtils.BOOLEAN.serialize(this.isInFleet));
      tag.m_128365_("fleet", SerializeUtils.LONG.serialize(this.fleet));
      tag.m_128365_("generateDistance", SerializeUtils.INT.serialize(this.generateDistance));
      tag.m_128365_("hired", SerializeUtils.BOOLEAN.serialize(this.hired));
      tag.m_128365_("team", SerializeUtils.STRING.serialize(this.team));
      tag.m_128365_("buffLevel", SerializeUtils.DOUBLE.serialize(this.buffLevel));
      tag.m_128365_("contribution", SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.DOUBLE).serialize(this.contribution));
      tag.m_128365_("allies", SerializeUtils.ofList(SerializeUtils.STRING).serialize(this.allies));
      tag.m_128365_("aiTargetingType", SerializeUtils.ofEnum(AITargetingTypes.class).serialize(this.targetingType));
      tag.m_128365_("dropLoots", SerializeUtils.BOOLEAN.serialize(this.dropLoots));
      tag.m_128365_("maxTime", SerializeUtils.INT.serialize(this.maxTime));
      return tag;
   }

   public static AIVehicleBlackboard deserialize(CompoundTag tag) {
      return tag == null
         ? null
         : new AIVehicleBlackboard(
            (String)SerializeUtils.STRING.deserialize(tag.m_128469_("namespace")),
            (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name")),
            (String)SerializeUtils.STRING.deserialize(tag.m_128469_("type")),
            (String)SerializeUtils.STRING.deserialize(tag.m_128469_("profession")),
            (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("strength")),
            (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("hpRemain")),
            (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isFriendly")),
            (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("hasBelonging")),
            (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("belongs")),
            (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("faction")),
            (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isElite")),
            (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isInBattle")),
            (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("battle")),
            (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isInFleet")),
            (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("fleet")),
            (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("generateDistance")),
            (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("hired")),
            (String)SerializeUtils.STRING.deserialize(tag.m_128469_("team")),
            (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("buffLevel")),
            (Map<String, Double>)SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.DOUBLE).deserialize(tag.m_128469_("contribution")),
            (List<String>)SerializeUtils.ofList(SerializeUtils.STRING).deserialize(tag.m_128469_("allies")),
            (AITargetingTypes)SerializeUtils.ofEnum(AITargetingTypes.class).deserialize(tag.m_128469_("aiTargetingType")),
            (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("dropLoots")),
            (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("maxTime"))
         );
   }

   public static AIVehicleBlackboard getDefault() {
      return new AIVehicleBlackboard(
         "wtf",
         "idk",
         "taov_core:ship",
         "taov_core:normal",
         30,
         1.0,
         false,
         false,
         0L,
         0L,
         false,
         false,
         0L,
         false,
         0L,
         150,
         false,
         "none",
         1.0,
         new HashMap<>(),
         new ArrayList<>(),
         AITargetingTypes.NORMAL,
         true,
         -1
      );
   }

   public AIVehicleUnit toVehicleUnit() {
      return new AIVehicleUnit(this.namespace, this.name, this.type, this.strength, this.profession, 1, this.generateDistance);
   }

   public AIVehicleBlackboard copy() {
      return deserialize(this.serialize());
   }
}
