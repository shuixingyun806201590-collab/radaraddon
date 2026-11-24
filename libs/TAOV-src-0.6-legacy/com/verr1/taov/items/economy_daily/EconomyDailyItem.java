package com.verr1.taov.items.economy_daily;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.blocks.harbor_shop.HarborShopBlockEntityV1;
import com.verr1.taov.foundation.data.TaovMissionData;
import com.verr1.taov.foundation.data.TaovMissionStorage;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamStatisticsData;
import com.verr1.taov.foundation.data.TaovTeamStatisticsStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.battles.TaovBattleStorage;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.util.TaovTeamUtils;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

public class EconomyDailyItem extends Item {
   public static final String BLOCK_POS_KEY = "BlockPosList";
   public static final Serializer<List<BlockPos>> POS_LIST_SER = SerializeUtils.ofList(SerializeUtils.BLOCK_POS);

   public EconomyDailyItem(Properties props) {
      super(props);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
      if (level.m_5776_()) {
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      } else if (player.m_6144_()) {
         return InteractionResultHolder.m_19098_(player.m_21120_(hand));
      } else {
         ServerLevel serverLevel = (ServerLevel)level;
         String playerDataKey = TaovTeamUtils.getPlayerDataKey((ServerPlayer)player);
         TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(serverLevel);
         TaovPlayerStatsData playerData = playerStorage.getOrCreate(playerDataKey);
         TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(serverLevel);
         TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
         TaovMissionStorage missionStorage = TaovMissionStorage.get(serverLevel);
         TaovMissionData missions = missionStorage.getOrCreate(playerDataKey);
         TaovBattleStorage battleStorage = TaovBattleStorage.get(serverLevel);
         if (playerData.playerLevel == 0) {
            playerData.playerLevel = 1;
            playerStorage.m_77762_();
         }

         List<TaovBattleData> battles = new ArrayList<>();
         ObjectIterator teamStats = battleStorage.getMap().values().iterator();

         while (teamStats.hasNext()) {
            TaovBattleData battle = (TaovBattleData)teamStats.next();
            battles.add(battle);
         }

         TaovTeamStatisticsData teamStatsx = TaovTeamStatisticsStorage.get(serverLevel).getOrCreate(playerDataKey);
         TaovNetworks.openEconomyDailyTo((ServerPlayer)player, missions, playerData, worldData, battles, teamStatsx);
         return InteractionResultHolder.m_19090_(player.m_21120_(hand));
      }
   }

   public InteractionResult m_6225_(UseOnContext context) {
      if (context.m_43725_().f_46443_) {
         return InteractionResult.PASS;
      } else if (context.m_43723_() == null) {
         return InteractionResult.PASS;
      } else {
         if (context.m_43723_().m_6144_()) {
            BlockEntity be = context.m_43725_().m_7702_(context.m_8083_());
            if (be instanceof HarborShopBlockEntityV1) {
               CompoundTag tag = context.m_43722_().m_41784_();
               List<BlockPos> posList = new ArrayList<>();
               if (tag.m_128441_("BlockPosList")) {
                  posList = (List<BlockPos>)POS_LIST_SER.deserialize(tag.m_128469_("BlockPosList"));
               }

               posList.add(context.m_8083_());
               int posCount = posList.size();
               if (posCount > 8) {
                  posList.remove(0);
               }

               tag.m_128365_("BlockPosList", POS_LIST_SER.serialize(posList));
               context.m_43723_().m_36335_().m_41524_(this, 20);
            }
         }

         return super.m_6225_(context);
      }
   }

   private static List<BlockPos> getPosList(ItemStack stack) {
      CompoundTag tag = stack.m_41783_();
      return tag != null && tag.m_128441_("BlockPosList")
         ? new ArrayList<>((Collection<? extends BlockPos>)POS_LIST_SER.deserialize(tag.m_128469_("BlockPosList")))
         : new ArrayList<>();
   }

   private static void setPosList(ItemStack stack, List<BlockPos> list) {
      stack.m_41784_().m_128365_("BlockPosList", POS_LIST_SER.serialize(list));
   }
}
