/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.verr1.controlcraft.utils.SerializeUtils
 *  com.verr1.controlcraft.utils.Serializer
 *  com.verr1.taov.blocks.harbor_shop.HarborShopBlockEntityV1
 *  com.verr1.taov.foundation.data.TaovMissionData
 *  com.verr1.taov.foundation.data.TaovMissionStorage
 *  com.verr1.taov.foundation.data.TaovPlayerStatsData
 *  com.verr1.taov.foundation.data.TaovPlayerStatsStorage
 *  com.verr1.taov.foundation.data.TaovTeamStatisticsData
 *  com.verr1.taov.foundation.data.TaovTeamStatisticsStorage
 *  com.verr1.taov.network.TaovNetworks
 *  com.verr1.taov.util.TaovTeamUtils
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.sounds.SoundEvents
 *  net.minecraft.sounds.SoundSource
 *  net.minecraft.world.InteractionHand
 *  net.minecraft.world.InteractionResult
 *  net.minecraft.world.InteractionResultHolder
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.item.Item$Properties
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.item.TooltipFlag
 *  net.minecraft.world.item.context.UseOnContext
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  org.jetbrains.annotations.Nullable
 */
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
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

public class EconomyDailyItem
extends Item {
    public static final String BLOCK_POS_KEY = "BlockPosList";
    public static final Serializer<List<BlockPos>> POS_LIST_SER = SerializeUtils.ofList((Serializer)SerializeUtils.BLOCK_POS);

    public EconomyDailyItem(Item.Properties props) {
        super(props);
    }

    public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.m_7373_(stack, level, tooltip, flag);
    }

    public InteractionResultHolder<ItemStack> m_7203_(Level level, Player player, InteractionHand hand) {
        if (level.m_5776_()) {
            return InteractionResultHolder.m_19090_((Object)player.m_21120_(hand));
        }
        if (player.m_6144_()) {
            return InteractionResultHolder.m_19098_((Object)player.m_21120_(hand));
        }
        ServerLevel serverLevel = (ServerLevel)level;
        String playerDataKey = TaovTeamUtils.getPlayerDataKey((ServerPlayer)((ServerPlayer)player));
        TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get((ServerLevel)serverLevel);
        TaovPlayerStatsData playerData = playerStorage.getOrCreate(playerDataKey);
        TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(serverLevel);
        TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
        TaovMissionStorage missionStorage = TaovMissionStorage.get((ServerLevel)serverLevel);
        TaovMissionData missions = missionStorage.getOrCreate(playerDataKey);
        if (playerData.playerLevel == 0) {
            playerData.playerLevel = 1;
            playerStorage.m_77762_();
        }
        TaovTeamStatisticsData teamStats = TaovTeamStatisticsStorage.get((ServerLevel)serverLevel).getOrCreate(playerDataKey);
        TaovNetworks.openEconomyDailyTo((ServerPlayer)((ServerPlayer)player), (TaovMissionData)missions, (TaovPlayerStatsData)playerData, (TaovWorldStatsData)worldData, (TaovTeamStatisticsData)teamStats);
        player.m_6330_(SoundEvents.f_11713_, SoundSource.AMBIENT, 1.0f, 1.2f);
        return InteractionResultHolder.m_19090_((Object)player.m_21120_(hand));
    }

    public InteractionResult m_6225_(UseOnContext context) {
        BlockEntity be;
        if (context.m_43725_().f_46443_) {
            return InteractionResult.PASS;
        }
        if (context.m_43723_() == null) {
            return InteractionResult.PASS;
        }
        if (context.m_43723_().m_6144_() && (be = context.m_43725_().m_7702_(context.m_8083_())) instanceof HarborShopBlockEntityV1) {
            CompoundTag tag = context.m_43722_().m_41784_();
            List posList = new ArrayList<BlockPos>();
            if (tag.m_128441_(BLOCK_POS_KEY)) {
                posList = (List)POS_LIST_SER.deserialize(tag.m_128469_(BLOCK_POS_KEY));
            }
            posList.add(context.m_8083_());
            int posCount = posList.size();
            if (posCount > 8) {
                posList.remove(0);
            }
            tag.m_128365_(BLOCK_POS_KEY, (Tag)POS_LIST_SER.serialize(posList));
            context.m_43723_().m_36335_().m_41524_((Item)this, 20);
        }
        return super.m_6225_(context);
    }

    private static List<BlockPos> getPosList(ItemStack stack) {
        CompoundTag tag = stack.m_41783_();
        if (tag == null || !tag.m_128441_(BLOCK_POS_KEY)) {
            return new ArrayList<BlockPos>();
        }
        return new ArrayList<BlockPos>((Collection)POS_LIST_SER.deserialize(tag.m_128469_(BLOCK_POS_KEY)));
    }

    private static void setPosList(ItemStack stack, List<BlockPos> list) {
        stack.m_41784_().m_128365_(BLOCK_POS_KEY, (Tag)POS_LIST_SER.serialize(list));
    }
}
