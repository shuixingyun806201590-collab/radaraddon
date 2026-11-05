package com.yourname.radaraddon.cannon.lance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonTubeBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.cannon_end.BigCannonEnd;
import rbasamoyai.createbigcannons.crafting.casting.CannonCastShape;
import rbasamoyai.createbigcannons.index.CBCBigCannonMaterials;

/**
 * 光矛模块方块（LANCE-1）：按 CBC 钢制大炮件接入，像其他 CBC 炮一样放在炮座上方 2 格组装、由 CBC 渲染底座与炮体实体。
 * 机匣 = 闭口端（炮尾），只向前（FACING）连接；其余为开口管件。顶层类（AGENTS.md）。
 * 不能装填炮弹（{@link LanceBlockEntity#canLoadBlock}）；CBC fireShot 在空炮上直接 return，开火逻辑走 LanceServer。
 */
public class LanceModuleBlock extends BigCannonTubeBlock {
    private final LanceModuleKind kind;

    public LanceModuleBlock(BlockBehaviour.Properties properties, LanceModuleKind kind) {
        super(properties, CBCBigCannonMaterials.STEEL, () -> CannonCastShape.MEDIUM, Shapes.block());
        this.kind = kind;
    }

    public LanceModuleKind kind() {
        return kind;
    }

    @Override
    public BigCannonEnd getDefaultOpeningType() {
        return kind == LanceModuleKind.RECEIVER ? BigCannonEnd.CLOSED : BigCannonEnd.OPEN;
    }

    @Override
    public boolean canConnectToSide(BlockState state, Direction dir) {
        if (kind == LanceModuleKind.RECEIVER) return dir == getFacing(state);
        if (kind == LanceModuleKind.MUZZLE) return dir == getFacing(state).getOpposite();
        return getFacing(state).getAxis() == dir.getAxis();
    }

    /** 跟着点到的光矛件朝向（同轴时），整串模型朝一个方向；否则按视线（玩家站在炮尾看炮口）。 */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        if (state == null) return null;
        Direction face = context.getClickedFace();
        BlockPos against = context.getClickedPos().relative(face.getOpposite());
        BlockState other = context.getLevel().getBlockState(against);
        if (other.getBlock() instanceof LanceModuleBlock lance && face.getAxis() == lance.getFacing(other).getAxis()) {
            return state.setValue(FACING, lance.getFacing(other));
        }
        return state;
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        super.onPlace(state, level, pos, oldState, isMoving);
        if (!level.isClientSide && oldState.getBlock() != this) {
            // 模块化武器：与巨炮同样，放下即与相邻同材质件相连（钢在生存下默认不自连）。
            BigCannonBlock.onPlace(level, pos);
        }
    }

    @Override
    public BlockEntityType<? extends BigCannonBlockEntity> getBlockEntityType() {
        return LanceRegistry.BE.get();
    }
}
