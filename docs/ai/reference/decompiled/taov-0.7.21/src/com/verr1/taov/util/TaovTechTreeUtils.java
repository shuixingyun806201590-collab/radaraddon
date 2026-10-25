package com.verr1.taov.util;

import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.foundation.data.TaovTeamTechStorage;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.foundation.tech_tree.AbstractTechUnit;
import com.verr1.taov.foundation.tech_tree.PurchaseableItemTechUnit;
import com.verr1.taov.foundation.tech_tree.TechCoordinate;
import com.verr1.taov.foundation.tech_tree.json.TechTree;
import com.verr1.taov.foundation.tech_tree.json.TechTreeUnits;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public class TaovTechTreeUtils {
   public static Vec3i toGUICoord(TechCoordinate coord) {
      return new Vec3i(32 * coord.techLevel() + 30, 32 * coord.techNumber() + 141, 0);
   }

   public static boolean attemptResearch(AbstractTechUnit tech, ServerLevel level, String playerKey, String techKey, int playerLevel) {
      TaovTeamTechStorage techStorage = TaovTeamTechStorage.get(level);
      TaovTeamTechTreeData techData = techStorage.getOrCreate(playerKey);
      if (techData.research_points < tech.cost) {
         return false;
      } else if (playerLevel < tech.requiredLevel) {
         return false;
      } else {
         LongSet set = techData.techTrees.get(techKey);
         if (set == null) {
            techData.techTrees.put(techKey, new LongOpenHashSet());
         }

         techData.techTrees.get(techKey).add(tech.coordinate.toLong());
         techData.research_points = techData.research_points - tech.cost;
         tech.onComplete(level, playerKey);
         techStorage.m_77762_();
         return true;
      }
   }

   public static Optional<HarborShopOffersV1> techToOffer(AbstractTechUnit tech) {
      return tech instanceof PurchaseableItemTechUnit ptech
         ? Optional.of(new HarborShopOffersV1(ItemStack.f_41583_, ptech.item, 64, ptech.price, true, false, ptech.requiredLevel, 1))
         : Optional.empty();
   }

   public static List<HarborShopOffersV1> getOffersFromTech(TaovTeamTechTreeData techData, String techKey) {
      List<HarborShopOffersV1> offers = new ArrayList<>();
      Optional<TechTree> treeOption = TechTreeUnits.getTree(techKey);
      if (treeOption.isEmpty()) {
         return offers;
      } else {
         Map<Long, AbstractTechUnit> tree = treeOption.get().getMapAll();
         LongIterator var5 = techData.techTrees.get(techKey).iterator();

         while (var5.hasNext()) {
            long coordLong = (Long)var5.next();
            TechCoordinate coord = TechCoordinate.fromLong(coordLong);
            Optional<AbstractTechUnit> techUnit = getTechIfPresent(tree, coord);
            if (techUnit.isPresent()) {
               Optional<HarborShopOffersV1> offerOption = techToOffer(techUnit.get());
               offerOption.ifPresent(offers::add);
            }
         }

         return offers;
      }
   }

   public static Optional<AbstractTechUnit> getTechIfPresent(Map<Long, AbstractTechUnit> tree, TechCoordinate coord) {
      AbstractTechUnit tech = tree.get(coord.toLong());
      return tech == null ? Optional.empty() : Optional.of(tech);
   }

   public static void addTeamTechExp(String key, ServerLevel level, int exp) {
      TaovTeamTechStorage storage = TaovTeamTechStorage.get(level);
      TaovTeamTechTreeData techData = storage.getOrCreate(key);
      techData.research_points += exp;
      storage.m_77762_();
   }

   public static void addTeamTechExp(ServerPlayer player, ServerLevel level, int exp) {
      String key = TaovTeamUtils.getPlayerDataKey(player);
      addTeamTechExp(key, level, exp);
   }
}
