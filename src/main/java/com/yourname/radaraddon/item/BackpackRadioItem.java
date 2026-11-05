package com.yourname.radaraddon.item;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.radionet.RadioWornStation;
import com.yourname.radaraddon.radionet.TacticalRadioBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * 背负电台（BP-1）：穿在胸甲槽，背上画 GPT 的电台模型；背着时玩家自己就是一台战术电台（{@code RadioWornStation}），
 * 身边 4 米内的队友也能用。右键方块面可放成方块（{@code BackpackRadioBlock}），左键一下收回。
 * IFF / 代号存在本物品 NBT（{@code RadioIff} / {@code RadioCallsign}，新物品新键）。顶层类。
 */
public class BackpackRadioItem extends ArmorItem {
    public static final String TEXTURE = "radaraddon:textures/entity/backpack_radio.png";

    public BackpackRadioItem() {
        super(BackpackRadioMaterial.INSTANCE, ArmorItem.Type.CHESTPLATE, new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    @Override
    public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
        return TEXTURE;
    }

    /** 不加护甲值，提示里也不出"穿在身上时"的空标题。 */
    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        return ImmutableMultimap.of();
    }

    /**
     * 右键方块面 = 放下成方块（面板朝自己），IFF / 代号带进方块；对着空气右键仍是穿上。
     */
    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        ItemStack stack = ctx.getItemInHand();
        BlockPlaceContext place = new BlockPlaceContext(ctx);
        if (!place.canPlace()) return InteractionResult.PASS; // 放不下：交给 use()，照常穿上
        BlockPos pos = place.getClickedPos();
        BlockState state = RadarAddonMod.BACKPACK_RADIO_BLOCK.get().getStateForPlacement(place);
        if (state == null || !state.canSurvive(level, pos)
                || !level.isUnobstructed(state, pos, player == null ? CollisionContext.empty() : CollisionContext.of(player))) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            if (!level.setBlock(pos, state, Block.UPDATE_ALL_IMMEDIATE)) return InteractionResult.FAIL;
            if (level.getBlockEntity(pos) instanceof TacticalRadioBlockEntity be) {
                be.restore(RadioWornStation.iff(stack), RadioWornStation.callsign(stack));
            }
            level.playSound(null, pos, SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.BLOCKS, 0.8f, 0.9f);
            level.gameEvent(player, GameEvent.BLOCK_PLACE, pos);
            if (player == null || !player.getAbilities().instabuild) stack.shrink(1);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> list, TooltipFlag flag) {
        super.appendHoverText(stack, level, list, flag);
        CompoundTag t = stack.getTag();
        int iff = t == null ? 0 : t.getInt("RadioIff");
        String cs = t == null ? "" : t.getString("RadioCallsign");
        list.add(Component.literal(iff > 0
                ? String.format("§aIFF %04d%s", iff, cs == null || cs.isEmpty() ? "" : "  代号 " + cs)
                : "§e未设 IFF"));
        list.add(Component.translatable("item.radaraddon.backpack_radio.description_0"));
        list.add(Component.translatable("item.radaraddon.backpack_radio.description_1"));
    }

    @Override
    public void initializeClient(Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> c) {
        c.accept(new com.yourname.radaraddon.client.backpack.BackpackRadioClientExtensions());
    }
}
