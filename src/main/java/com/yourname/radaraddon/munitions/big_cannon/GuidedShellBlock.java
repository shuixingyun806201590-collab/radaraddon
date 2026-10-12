package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.big_cannon.SimpleShellBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonCommonShellProperties;

/**
 * 制导炮弹方块 —— 可被 CBC 大炮装填并发射。
 */
public class GuidedShellBlock extends SimpleShellBlock<GuidedShellProjectile> {

    public GuidedShellBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    public EntityType<? extends GuidedShellProjectile> getAssociatedEntityType() {
        return RadarAddonMod.GUIDED_SHELL_ENTITY.get();
    }

    @Override
    public boolean isBaseFuze() {
        BigCannonCommonShellProperties props = CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE
                .getPropertiesOf(this.getAssociatedEntityType());
        return props != null && props.fuze().baseFuze();
    }

    // SimpleShellBlock 继承 IBE（EntityBlock），必须实现 newBlockEntity
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return null; // 炮弹方块不需要 BlockEntity
    }
}
