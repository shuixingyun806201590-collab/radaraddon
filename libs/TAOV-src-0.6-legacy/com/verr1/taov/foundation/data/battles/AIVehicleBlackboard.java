package com.verr1.taov.foundation.data.battles;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

public class AIVehicleBlackboard {
   public static final Serializer<AIVehicleBlackboard> SER = SerializeUtils.of(AIVehicleBlackboard::serialize, AIVehicleBlackboard::deserialize);
   public String namespace;
   public String name;
   public String type;
   public int strength;
   public double hpRemain;
   public boolean isFriendly;
   public boolean hasBelonging;
   public long belongs;
   public boolean isElite;
   public boolean isInBattle;
   public long battle;
   public Map<String, Double> contribution;

   public AIVehicleBlackboard(
      String namespace,
      String name,
      String type,
      int strength,
      double hpRemain,
      boolean isFriendly,
      boolean hasBelonging,
      long belongs,
      boolean isElite,
      boolean isInBattle,
      long battle,
      Map<String, Double> contribution
   ) {
      this.namespace = namespace;
      this.name = name;
      this.type = type;
      this.strength = strength;
      this.hpRemain = hpRemain;
      this.isFriendly = isFriendly;
      this.hasBelonging = hasBelonging;
      this.belongs = belongs;
      this.isElite = isElite;
      this.isInBattle = isInBattle;
      this.battle = battle;
      this.contribution = contribution;
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128365_("namespace", SerializeUtils.STRING.serialize(this.namespace));
      tag.m_128365_("name", SerializeUtils.STRING.serialize(this.name));
      tag.m_128365_("type", SerializeUtils.STRING.serialize(this.type));
      tag.m_128365_("strength", SerializeUtils.INT.serialize(this.strength));
      tag.m_128365_("hpRemain", SerializeUtils.DOUBLE.serialize(this.hpRemain));
      tag.m_128365_("isFriendly", SerializeUtils.BOOLEAN.serialize(this.isFriendly));
      tag.m_128365_("hasBelonging", SerializeUtils.BOOLEAN.serialize(this.hasBelonging));
      tag.m_128365_("belongs", SerializeUtils.LONG.serialize(this.belongs));
      tag.m_128365_("isElite", SerializeUtils.BOOLEAN.serialize(this.isElite));
      tag.m_128365_("isInBattle", SerializeUtils.BOOLEAN.serialize(this.isInBattle));
      tag.m_128365_("battle", SerializeUtils.LONG.serialize(this.battle));
      tag.m_128365_("contribution", SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.DOUBLE).serialize(this.contribution));
      return tag;
   }

   public static AIVehicleBlackboard deserialize(CompoundTag tag) {
      return tag == null
         ? null
         : new AIVehicleBlackboard(
            (String)SerializeUtils.STRING.deserialize(tag.m_128469_("namespace")),
            (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name")),
            (String)SerializeUtils.STRING.deserialize(tag.m_128469_("type")),
            (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("strength")),
            (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("hpRemain")),
            (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isFriendly")),
            (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("hasBelonging")),
            (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("belongs")),
            (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isElite")),
            (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isInBattle")),
            (Long)SerializeUtils.LONG.deserialize(tag.m_128469_("battle")),
            (Map<String, Double>)SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.DOUBLE).deserialize(tag.m_128469_("contribution"))
         );
   }

   public static AIVehicleBlackboard getDefault() {
      return new AIVehicleBlackboard("wtf", "idk", "taov_core:ship", 30, 1.0, false, false, 0L, false, false, 0L, new HashMap<>());
   }
}
