package com.verr1.taov.foundation.data.mission.reward;

import com.google.gson.JsonObject;
import com.verr1.taov.foundation.data.TaovTeamTechStorage;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.foundation.tech_tree.AbstractTechUnit;
import com.verr1.taov.foundation.tech_tree.TechCoordinate;
import com.verr1.taov.foundation.tech_tree.json.TechTreeUnits;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class ResearchMissionReward extends AbstractMissionReward implements JsonConfigurable {
   TechCoordinate coord = new TechCoordinate(0, 0);
   String tree = "";

   public static ResearchMissionReward of(TechCoordinate coord, String tree) {
      ResearchMissionReward task = new ResearchMissionReward();
      task.coord = coord;
      task.tree = tree;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:research_reward";
   }

   @Override
   public void handleReward(ServerLevel level, String team) {
      TaovTeamTechStorage techStorage = TaovTeamTechStorage.get(level);
      TaovTeamTechTreeData techData = techStorage.getOrCreate(team);
      LongSet set = techData.techTrees.computeIfAbsent(this.tree, k -> new LongOpenHashSet());
      set.add(this.coord.toLong());
      techStorage.m_77762_();
   }

   @Override
   public List<Component> getDisplayComponents() {
      List<Component> text = new ArrayList<>();
      Optional<AbstractTechUnit> techOpt = TechTreeUnits.get(this.tree, this.coord);
      if (techOpt.isPresent()) {
         text.add(Component.m_237110_("screen.taov_core.mission.research", new Object[]{Component.m_237115_("tech.taov_core." + techOpt.get().name)}));
      }

      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128365_("coord", TechCoordinate.SER.serialize(this.coord));
      tag.m_128359_("tree", this.tree);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.coord = (TechCoordinate)TechCoordinate.SER.deserialize(tag.m_128469_("coord"));
      this.tree = tag.m_128461_("tree");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.coord = parseCoord(params.getAsJsonObject("coord"));
      this.tree = params.get("tree").getAsString();
   }

   private static TechCoordinate parseCoord(JsonObject obj) {
      return new TechCoordinate(obj.get("techLevel").getAsInt(), obj.get("techNumber").getAsInt());
   }
}
