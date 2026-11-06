package com.yourname.radaraddon.cannon.lance;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;

/** 光矛模块 BE：CBC 炮件行为照旧（连接/焊接），但不能装填任何弹药或药包；客户端由 LanceModuleRenderer 画可动件。 */
public class LanceBlockEntity extends BigCannonBlockEntity {
    /** LANCE-2 仅客户端：所属已组装炮体的实体 id（LanceClientBeams 收包时回填），-1 = 未组装/无状态。不存档、不同步。 */
    public int clientLanceId = -1;

    public LanceBlockEntity(BlockEntityType<? extends BigCannonBlockEntity> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public boolean canLoadBlock(StructureTemplate.StructureBlockInfo blockInfo) {
        return false;
    }
}
