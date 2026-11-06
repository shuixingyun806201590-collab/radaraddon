package com.yourname.radaraddon.contraption;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;

/**
 * Ladders / vines / scaffolding on Create contraptions (any nesting level - toLocalVector goes through the nest
 * mixins). Create freezes contraption blocks into data, so vanilla onClimbable never sees them; this checks the
 * player's feet and body against the contraption's local blocks. Players only (movement is client-authoritative;
 * the server copy keeps fall damage consistent).
 */
public final class ContraptionClimb {
    private ContraptionClimb() {}

    /** onClimbable is called several times a tick; one cached answer per side. */
    private static final int[] LAST_ID = {-1, -1};
    private static final long[] LAST_TICK = {Long.MIN_VALUE, Long.MIN_VALUE};
    private static final boolean[] LAST = new boolean[2];

    public static boolean climbing(LivingEntity e) {
        if (!(e instanceof Player p) || p.isSpectator() || p.getAbilities().flying || p.isPassenger()) {
            return false;
        }
        if (com.yourname.radaraddon.crane.CraneRopeClimb.climbing(p)) {
            return true; // RIG-9: a flat crane's rope held (client) / near (server); not in this cache - a grab counts at once
        }
        Level level = e.level();
        int side = level.isClientSide() ? 1 : 0;
        long now = level.getGameTime();
        if (LAST_ID[side] == e.getId() && LAST_TICK[side] == now) {
            return LAST[side];
        }
        boolean hit = scan(e, level);
        LAST_ID[side] = e.getId();
        LAST_TICK[side] = now;
        LAST[side] = hit;
        return hit;
    }

    private static boolean scan(LivingEntity e, Level level) {
        Vec3 feet = e.position().add(0, 0.2, 0);
        Vec3 body = e.position().add(0, Math.min(1.0, e.getBbHeight() * 0.5), 0);
        for (AbstractContraptionEntity ace : level.getEntitiesOfClass(AbstractContraptionEntity.class, e.getBoundingBox().inflate(1.0))) {
            Contraption c = ace.getContraption();
            if (c == null || !ace.isAlive() || c.getBlocks() == null) {
                continue;
            }
            if (climbableAt(ace, c, feet) || climbableAt(ace, c, body)) {
                return true;
            }
        }
        return false;
    }

    private static boolean climbableAt(AbstractContraptionEntity ace, Contraption c, Vec3 world) {
        Vec3 local = ace.toLocalVector(world, 1.0F);
        StructureBlockInfo info = c.getBlocks().get(BlockPos.containing(local));
        if (info == null || info.state() == null) {
            return false;
        }
        BlockState s = info.state();
        return s.is(BlockTags.CLIMBABLE) || s.getBlock() instanceof ScaffoldingBlock;
    }
}
