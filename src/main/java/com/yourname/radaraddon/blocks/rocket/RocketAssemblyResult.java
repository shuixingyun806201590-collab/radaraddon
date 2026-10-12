package com.yourname.radaraddon.blocks.rocket;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 火箭弹组装结果 — 执行移除方块并生成重型火箭弹 Item。
 */
public class RocketAssemblyResult {

    private final List<BlockPos> positions;
    private final BlockPos centerPos;
    private final Direction launchDirection;

    public RocketAssemblyResult(List<BlockPos> positions, BlockPos centerPos, Direction launchDirection) {
        this.positions = positions;
        this.centerPos = centerPos;
        this.launchDirection = launchDirection;
    }

    public void assemble(Level level, Player player) {
        if (level.isClientSide) return;

        // 1. 移除所有方块
        for (BlockPos pos : positions) {
            level.removeBlock(pos, false);
        }

        // 2. 组装 NBT 参数（目前固定：high 推进 + large 燃料 + he 弹头）
        CompoundTag nbt = new CompoundTag();
        // 推进段参数
        nbt.putString("thruster_type", "high");
        nbt.putFloat("thrust", 0.8f);
        nbt.putFloat("burn_rate", 8.0f);
        nbt.putFloat("added_gravity", -0.03f);
        // 燃料段参数
        nbt.putString("fuel_type", "large");
        nbt.putInt("fuel", 4);
        // 弹头段参数
        nbt.putString("warhead_type", "he");
        nbt.putFloat("explosion_power", 4.0f);
        nbt.putInt("shrapnel_count", 0);
        // 发射方向
        nbt.putString("facing", launchDirection.getName());
        // 无制导
        nbt.putString("guidance", "none");

        // 3. 创建火箭弹 Item
        ItemStack rocket = new ItemStack(RadarAddonMod.HEAVY_ROCKET_ITEM.get());
        rocket.setTag(nbt);

        // 4. 给玩家或掉落
        if (player == null || !player.addItem(rocket)) {
            ItemEntity drop = new ItemEntity(level,
                    centerPos.getX() + 0.5,
                    centerPos.getY() + 0.5,
                    centerPos.getZ() + 0.5,
                    rocket);
            level.addFreshEntity(drop);
        }

        // 5. 音效
        level.playSound(null, centerPos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 1.0f, 1.2f);
    }
}
