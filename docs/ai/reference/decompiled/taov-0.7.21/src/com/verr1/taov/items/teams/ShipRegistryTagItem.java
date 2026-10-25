package com.verr1.taov.items.teams;

import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.items.economy_daily.NewsEntry;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.TaovTeamShipsUtils;
import com.verr1.taov.util.TaovTeamUtils;
import com.verr1.taov.util.TaovTradeUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class ShipRegistryTagItem extends Item {
   public ShipRegistryTagItem(Properties properties) {
      super(properties);
   }

   @NotNull
   public InteractionResult m_6225_(UseOnContext context) {
      if (context.m_43725_().m_5776_()) {
         return InteractionResult.PASS;
      } else if (context.m_43723_() instanceof ServerPlayer player) {
         ServerLevel level = (ServerLevel)context.m_43725_();
         ServerShip ship = VSGameUtilsKt.getShipObjectManagingPos(level, context.m_8083_());
         if (ship == null) {
            player.m_213846_(Component.m_237115_("message.taov_core.ship_registry_tag.no_ship"));
            return InteractionResult.FAIL;
         } else {
            String teamId = TaovTeamUtils.getPlayerDataKey(player);
            long shipId = ship.getId();
            if (AIServer.MANAGER.isAI(shipId)) {
               player.m_6469_(level.m_269111_().m_269425_(), 15.0F);
               return InteractionResult.PASS;
            } else {
               String displayName = ship.getSlug() != null ? ship.getSlug() : String.valueOf(shipId);
               ItemStack stack = context.m_43722_();
               if (stack.m_41788_()) {
                  displayName = stack.m_41786_().getString();
               }

               double mass = ship.getInertiaData().getMass();
               TaovTeamShipsStorage storage = TaovTeamShipsStorage.get(level);
               if (storage.contains(shipId)) {
                  TaovTeamShipsData shipData = storage.get(shipId);
                  if (player.m_5647_() != null && shipData.teamId.equals(player.m_20149_())) {
                     shipData.teamId = teamId;
                     storage.m_77762_();
                     player.m_213846_(Component.m_237115_("message.taov_core.ship_registry_tag.change_to_team"));
                     return InteractionResult.SUCCESS;
                  } else if (stack.m_41788_()) {
                     shipData.displayName = displayName;
                     player.m_213846_(Component.m_237110_("message.taov_core.ship_registry_tag.rename", new Object[]{displayName}));
                     storage.m_77762_();
                     return InteractionResult.SUCCESS;
                  } else {
                     player.m_213846_(Component.m_237115_("message.taov_core.ship_registry_tag.already_registered"));
                     return InteractionResult.FAIL;
                  }
               } else {
                  List<Long> toRemove = new ArrayList<>();
                  ObjectIterator shipCount = storage.getMap().long2ObjectEntrySet().iterator();

                  while (shipCount.hasNext()) {
                     Entry<TaovTeamShipsData> entry = (Entry<TaovTeamShipsData>)shipCount.next();
                     if (teamId.equals(((TaovTeamShipsData)entry.getValue()).teamId)) {
                        long id = entry.getLongKey();
                        ServerShip existing = (ServerShip)VSGameUtilsKt.getShipObjectWorld(level.m_7654_()).getAllShips().getById(id);
                        if (existing == null) {
                           toRemove.add(id);
                        }
                     }
                  }

                  toRemove.forEach(storage::remove);
                  int shipCountx = TaovTeamShipsUtils.getShipIdsByTeam(teamId, level).size();
                  int emeraldCount = Math.max(10, shipCountx * 350 - 1000);
                  if (!TaovTradeUtils.consumeEmeraldsInPack(player, emeraldCount)) {
                     player.m_213846_(Component.m_237110_("message.taov_core.ship_registry_tag.not_enough_money", new Object[]{emeraldCount}));
                     return InteractionResult.FAIL;
                  } else {
                     TaovTeamShipsData data = new TaovTeamShipsData(
                        shipId, teamId, displayName, mass, -1.0, -1.0, true, level.m_46467_(), BlockPos.f_121853_, false
                     );
                     storage.put(shipId, data);
                     TaovWorldStatsStorage.get(level).addNews(NewsEntry.shipRegister(teamId, displayName, mass / 1000.0), 1.0, 0.0);
                     player.m_213846_(Component.m_237110_("message.taov_core.ship_registry_tag.registered", new Object[]{displayName}));
                     player.m_21120_(context.m_43724_()).m_41774_(1);
                     player.m_36335_().m_41524_(this, 200);
                     TaovAdvancements.TAG_SHIP.award(player);
                     return InteractionResult.SUCCESS;
                  }
               }
            }
         }
      } else {
         return InteractionResult.PASS;
      }
   }
}
