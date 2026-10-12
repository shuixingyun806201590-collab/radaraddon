package com.yourname.radaraddon.blocks.rocket;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 组装后的重型火箭弹 Item，放入火箭挂架发射。
 */
public class HeavyRocketItem extends Item {

    public HeavyRocketItem(Properties properties) {
        super(properties);
    }

    @Override
    public void onCraftedBy(ItemStack stack, Level level, Player player) {
        super.onCraftedBy(stack, level, player);
        if (stack.getTag() == null) {
            stack.setTag(createDefaultNbt());
        }
    }

    private static CompoundTag createDefaultNbt() {
        CompoundTag nbt = new CompoundTag();
        nbt.putString("thruster_type", "high");
        nbt.putFloat("thrust", 0.8f);
        nbt.putFloat("burn_rate", 8.0f);
        nbt.putFloat("added_gravity", -0.03f);
        nbt.putString("fuel_type", "large");
        nbt.putInt("fuel", 4);
        nbt.putString("warhead_type", "he");
        nbt.putFloat("explosion_power", 4.0f);
        nbt.putInt("shrapnel_count", 0);
        nbt.putString("guidance", "none");
        return nbt;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level,
                                List<Component> tooltip, TooltipFlag flag) {
        var nbt = stack.getTag();
        if (nbt == null) {
            tooltip.add(Component.literal("§7未配置"));
            return;
        }

        tooltip.add(Component.literal("§e推进: §f" + nbt.getString("thruster_type")));
        tooltip.add(Component.literal("§e燃料: §f" + nbt.getInt("fuel") + " 单位"));
        tooltip.add(Component.literal("§e弹头: §f" + nbt.getString("warhead_type").toUpperCase()));
        tooltip.add(Component.literal("§e推力: §f" + nbt.getFloat("thrust")));

        String guidance = nbt.getString("guidance");
        if (!"none".equals(guidance)) {
            tooltip.add(Component.literal("§e制导: §f" + guidance));
        }
    }
}
