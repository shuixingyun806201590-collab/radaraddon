package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** 放在地上的背负电台（BP-1）：电台站逻辑与战术电台相同（IFF / 代号 NBT 键也相同，掉落时抄回物品）。顶层类。 */
public class BackpackRadioBlockEntity extends TacticalRadioBlockEntity {

    public BackpackRadioBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.BACKPACK_RADIO_BE.get(), pos, state);
    }

    /** 鞭状天线比方块高出一格多，渲染剔除框跟着放大。 */
    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(0.5, 0, 0.5).expandTowards(0, 1.5, 0);
    }
}
