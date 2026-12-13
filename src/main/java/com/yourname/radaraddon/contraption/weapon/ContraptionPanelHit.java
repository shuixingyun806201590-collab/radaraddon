package com.yourname.radaraddon.contraption.weapon;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** One server-side contact: world hit point, original storage address, and exact moving cell identity. */
public final class ContraptionPanelHit extends BlockHitResult {
    private final AbstractContraptionEntity part;
    private final Contraption source;
    private final BlockPos local;
    private final BlockState state;

    ContraptionPanelHit(AbstractContraptionEntity part, BlockPos local, BlockState state,
                        BlockHitResult localHit, Vec3 world) {
        super(world, localHit.getDirection(), part.getContraption().anchor.offset(local), localHit.isInside());
        this.part=part;
        this.source=part.getContraption();
        this.local=local.immutable();
        this.state=state;
    }

    AbstractContraptionEntity part() { return part; }
    Contraption source() { return source; }
    BlockPos local() { return local; }
    BlockState state() { return state; }
}
