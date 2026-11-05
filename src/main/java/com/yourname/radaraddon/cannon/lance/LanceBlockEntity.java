package com.yourname.radaraddon.cannon.lance;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;

/** 光矛模块 BE：CBC 炮件行为照旧（连接/焊接），但不能装填任何弹药或药包。 */
public class LanceBlockEntity extends BigCannonBlockEntity {
    public LanceBlockEntity(BlockEntityType<? extends BigCannonBlockEntity> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public boolean canLoadBlock(StructureTemplate.StructureBlockInfo blockInfo) {
        return false;
    }
}
