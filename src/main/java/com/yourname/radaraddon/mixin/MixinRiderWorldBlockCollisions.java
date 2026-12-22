package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.RiderSupportHeight;
import com.yourname.radaraddon.world.FlightReadScope;
import com.yourname.radaraddon.world.RiderWorldHeight;
import com.yourname.radaraddon.world.FlightPassengerRead;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Cursor3D;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only replaces the unready world-column lookup within the vanilla iterator. */
@Mixin(BlockCollisions.class)
public abstract class MixinRiderWorldBlockCollisions {
    @Shadow(aliases = "f_186392_", remap = false) @Final private AABB box;
    @Shadow(aliases = "f_186394_", remap = false) @Final private Cursor3D cursor;
    @Unique private ServerPlayer radaraddon$heightRider;
    @Unique private ServerPlayer radaraddon$supportRider;
    @Unique private ServerPlayer radaraddon$bodyRider;
    @Unique private ServerPlayer radaraddon$sweepRider;

    @Inject(method = "<init>", at = @At("RETURN"), remap = false, require = 1)
    private void radaraddon$worldBox(CollisionGetter world, Entity entity, AABB input, boolean suffocatingOnly,
            BiFunction<BlockPos.MutableBlockPos, VoxelShape, ?> shape, CallbackInfo ci) {
        if (entity instanceof ServerPlayer p && world == p.level() && world.getClass() == ServerLevel.class
                && RiderSupportHeight.outside(input.minY, input.maxY, world.getMinBuildHeight(), world.getMaxBuildHeight()))
            radaraddon$heightRider = p;
        if (entity instanceof ServerPlayer p && world == p.level() && FlightReadScope.support(p))
            radaraddon$supportRider = p;
        if (entity instanceof ServerPlayer p && world == p.level() && world.getClass() == ServerLevel.class
                && FlightPassengerRead.bodyQuery(p, input)) radaraddon$bodyRider = p;
        else if (entity instanceof ServerPlayer r && world == r.level() && world.getClass() == ServerLevel.class
                && FlightPassengerRead.seatedSweep(r, input)) radaraddon$sweepRider = r;
    }

    @Group(name = "radaraddonWorldCollisionColumn", min = 1, max = 1)
    @Redirect(method = "m_186411_(II)Lnet/minecraft/world/level/BlockGetter;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/CollisionGetter;m_7925_(II)Lnet/minecraft/world/level/BlockGetter;"),
            require = 0, remap = false)
    private BlockGetter radaraddon$columnSrg(CollisionGetter world, int cx, int cz, int x, int z) {
        return radaraddon$column(world, cx, cz, x, z);
    }

    @Group(name = "radaraddonWorldCollisionColumn", min = 1, max = 1)
    @Redirect(method = "getChunk(II)Lnet/minecraft/world/level/BlockGetter;", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/CollisionGetter;getChunkForCollisions(II)Lnet/minecraft/world/level/BlockGetter;"),
            require = 0, remap = false)
    private BlockGetter radaraddon$columnNamed(CollisionGetter world, int cx, int cz, int x, int z) {
        return radaraddon$column(world, cx, cz, x, z);
    }

    @Unique private BlockGetter radaraddon$column(CollisionGetter world, int cx, int cz, int x, int z) {
        ServerPlayer support = radaraddon$supportRider;
        if (support != null && FlightReadScope.support(support) && world instanceof ServerLevel level
                && RiderWorldHeight.missingWorldColumn(support, level, cx, cz))
            return EmptyBlockGetter.INSTANCE;
        ServerPlayer player = radaraddon$heightRider;
        if (player != null && world instanceof ServerLevel level
                && RiderSupportHeight.outside(box.minY, box.maxY, level.getMinBuildHeight(), level.getMaxBuildHeight())
                && RiderWorldHeight.missingWorldColumn(player, level, cx, cz)) {
            if (RiderWorldHeight.TRACE) RiderWorldHeight.trace(0, player, level, x, cursor.nextY(), z, box);
            // LevelChunk.getBlockState returns ordinary AIR outside its section array. The iterator
            // can keep its normal last-column cache without a chunk request or a synthetic LevelChunk.
            return EmptyBlockGetter.INSTANCE;
        }
        ServerPlayer body = radaraddon$bodyRider;
        if (body != null && world instanceof ServerLevel level
                && FlightPassengerRead.missingBodyColumn(body, level, box, cx, cz))
            return EmptyBlockGetter.INSTANCE;
        ServerPlayer sweep = radaraddon$sweepRider;
        if (sweep != null && world instanceof ServerLevel level
                && RiderWorldHeight.missingWorldColumn(sweep, level, cx, cz)
                && FlightPassengerRead.seatedSweep(sweep, box)
                && (com.yourname.radaraddon.world.RiderChunkGate.movingSeat(sweep, sweep.getVehicle())
                    || com.yourname.radaraddon.world.RiderChunkGate.fast(sweep))) {
            // Vanilla FULL,false is nullable. Keep every completed column.
            var ready = ((com.yourname.radaraddon.world.FlightReadyChunks)level.getChunkSource())
                    .radaraddon$peek(cx, cz, net.minecraft.world.level.chunk.ChunkStatus.FULL);
            if (ready == null) com.yourname.radaraddon.world.FlightWorkPressure.deferredSweep();
            return ready;
        }
        return world.getChunkForCollisions(cx, cz);
    }
}
