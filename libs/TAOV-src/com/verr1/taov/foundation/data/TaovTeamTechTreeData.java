package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.util.TaovSerializers;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

public class TaovTeamTechTreeData {
   private static final Serializer<Map<String, LongSet>> MAP_SER = SerializeUtils.ofMap(SerializeUtils.STRING, TaovSerializers.LONG_SET_SER);
   public static final Serializer<TaovTeamTechTreeData> SER = SerializeUtils.of(TaovTeamTechTreeData::serialize, TaovTeamTechTreeData::deserialize);
   public Map<String, LongSet> techTrees;
   public int research_points;

   public TaovTeamTechTreeData(Map<String, LongSet> techTrees, int research_points) {
      this.techTrees = techTrees;
      this.research_points = research_points;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("tech_tree", MAP_SER.serialize(this.techTrees))
         .withCompound("research_points", SerializeUtils.INT.serialize(this.research_points))
         .build();
   }

   public static TaovTeamTechTreeData deserialize(CompoundTag tag) {
      return new TaovTeamTechTreeData(
         (Map<String, LongSet>)MAP_SER.deserialize(tag.m_128469_("tech_tree")), (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("research_points"))
      );
   }

   public static TaovTeamTechTreeData getDefault() {
      return new TaovTeamTechTreeData(new HashMap<>(), 0);
   }
}
