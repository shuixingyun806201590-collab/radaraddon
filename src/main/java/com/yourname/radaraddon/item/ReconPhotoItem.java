package com.yourname.radaraddon.item;

import com.yourname.radaraddon.company.strike.StrikeOps;
import com.yourname.radaraddon.company.strike.StrikeTarget;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.List;

/** STRIKE-1 侦察照片：NBT {@code StrikePhoto} 带目标与照片字节；右键在客户端打开照片界面。 */
public class ReconPhotoItem extends Item {

    public ReconPhotoItem() {
        super(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.client.ReconPhotoClient.open(stack));
        } else {
            level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.6f, 1.3f);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        CompoundTag tag = stack.getTag() == null ? null : stack.getTag().getCompound(StrikeOps.ITEM_TAG);
        StrikeTarget t = tag == null || !tag.contains("t") ? null : StrikeTarget.load(tag.getCompound("t"));
        if (t == null) {
            tip.add(Component.literal("§7空白相纸"));
            return;
        }
        tip.add(Component.literal("§6目标 " + t.label() + "  §c" + t.code));
        tip.add(Component.literal(String.format("§7框心 %.0f, %.0f", t.cx, t.cz)));
        tip.add(Component.literal("§8" + tag.getString("film") + "  " + tag.getString("date") + "  ·  右键查看"));
    }
}
