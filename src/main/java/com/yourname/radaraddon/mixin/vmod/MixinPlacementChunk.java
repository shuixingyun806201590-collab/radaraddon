package com.yourname.radaraddon.mixin.vmod;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** SchemPlacementItem 1.3.0. Only before the first real write, never replay
 * a partial chunk. Queue's false result means retain the cursor for next tick. */
@Pseudo
@Mixin(targets="net.spaceeye.vmod.schematic.SchematicActionsQueue$SchemPlacementItem", remap=false)
abstract class MixinPlacementChunk {
    @Shadow @Final private ServerLevel level;
    @Unique private static final TicketType<ChunkPos> radaraddon$warm =
            TicketType.create("radaraddon_preview_place", java.util.Comparator.comparingLong(ChunkPos::toLong), 8);
    @Unique private boolean radaraddon$first, radaraddon$waiting, radaraddon$placed;
    @Unique private int radaraddon$retries;
    @Unique private static final String radaraddon$call = "Lnet/spaceeye/vmod/schematic/SchematicActionsQueue$SchemPlacementItem;placeChunk(Lnet/minecraft/server/level/ServerLevel;Ljava/util/Map;Lnet/spaceeye/valkyrien_ship_schematics/containers/v1/ChunkyBlockData;Lnet/spaceeye/valkyrien_ship_schematics/interfaces/IBlockStatePalette;Ljava/util/List;Lnet/spaceeye/vmod/utils/Vector3d;)V";

    @Inject(method="place(JJ)Ljava/lang/Boolean;", require=1,
            at=@At(value="INVOKE", target=radaraddon$call))
    private void radaraddon$beginChunk(CallbackInfoReturnable<Boolean> ci) {
        radaraddon$first = true;
        radaraddon$waiting = false;
    }

    @Inject(method="placeChunk", cancellable=true, require=1,
            at=@At(value="INVOKE", target="Lnet/minecraft/server/level/ServerLevel;m_46745_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/chunk/LevelChunk;"))
    private void radaraddon$warmChunk(CallbackInfo ci, @Local(index=34) BlockPos pos) {
        if (!radaraddon$first) return;
        radaraddon$first = false;
        if (level.getClass() != ServerLevel.class || !level.getServer().isSameThread()) return;
        int x = pos.getX() >> 4, z = pos.getZ() >> 4;
        var source = level.getChunkSource();
        if (source.getChunkNow(x,z) != null || radaraddon$retries >= 40) return;
        // getChunkFuture on the main thread itself enters managedBlock.
        // A short FULL ticket can progress through normal distance updates instead.
        ChunkPos chunk = new ChunkPos(x,z);
        source.addRegionTicket(radaraddon$warm, chunk, 0, chunk);
        radaraddon$retries++;
        radaraddon$waiting = true;
        ci.cancel();
    }

    @Inject(method="place(JJ)Ljava/lang/Boolean;", cancellable=true, require=1,
            at=@At(value="INVOKE", target=radaraddon$call, shift=At.Shift.AFTER))
    private void radaraddon$keepCursor(CallbackInfoReturnable<Boolean> ci) {
        if (radaraddon$waiting) ci.setReturnValue(Boolean.FALSE);
        else {
            radaraddon$retries = 0;
            radaraddon$placed = true;
        }
    }

    // The cursor is already past the last ship here. Run the indivisible
    // delayed block-entity callbacks in a separate slice, in original order.
    @Inject(method="place(JJ)Ljava/lang/Boolean;", cancellable=true, require=1,
            at=@At(value="FIELD", target="Lnet/spaceeye/vmod/schematic/SchematicActionsQueue$SchemPlacementItem;createdAllBlocks:Z",
                    opcode=org.objectweb.asm.Opcodes.GETFIELD, ordinal=1))
    private void radaraddon$separateCallbacks(CallbackInfoReturnable<Boolean> ci) {
        if (radaraddon$placed) {
            radaraddon$placed = false;
            ci.setReturnValue(Boolean.FALSE);
        }
    }
}
