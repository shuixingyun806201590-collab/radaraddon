package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.RiderChunkGate;
import com.yourname.radaraddon.world.RiderWorldHeight;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Slice & Dice's wet-air fire check must not generate terrain beneath a flying passenger. */
@Mixin(value = Entity.class, priority = 2200)
public abstract class MixinEntityWetAirNoWait {
    // The plugin redirects only the fingerprinted, merged wet-air handler to this bridge.
    @Unique
    private static BlockState radaraddon$wetAir(Level level, BlockPos pos, Entity entity) {
        if (entity instanceof ServerPlayer player && !(player instanceof net.minecraftforge.common.util.FakePlayer)
                && level instanceof ServerLevel server
                && pos.equals(player.blockPosition()) && player.getVehicle() != null
                && RiderChunkGate.movingSeat(player, player.getVehicle())
                && RiderWorldHeight.missingWorldColumn(player, server, pos.getX() >> 4, pos.getZ() >> 4)) {
            // An unknown world cell is not evidence of wet air. No fire state is changed this tick.
            return Blocks.AIR.defaultBlockState();
        }
        return level.getBlockState(pos);
    }
}
