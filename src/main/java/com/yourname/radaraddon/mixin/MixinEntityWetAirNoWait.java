package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.RiderChunkGate;
import com.yourname.radaraddon.world.RiderWorldHeight;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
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
        // Base tick also samples mobs and loose items as they cross the ticking edge.
        // No full chunk means no evidence for extinguishing them on this tick.
        if ((entity instanceof net.minecraft.world.entity.Mob || entity instanceof net.minecraft.world.entity.item.ItemEntity)
                && level instanceof ServerLevel live && live.getClass() == ServerLevel.class
                && entity.level() == live && pos.equals(entity.blockPosition())
                && !live.isDebug() && live.getServer().isSameThread()
                && live.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                && !VsPhysics.isShipyardBlock(live, pos)
                && !VS2ReflectionHelper.isOfficialShipyardChunk(live, pos.getX() >> 4, pos.getZ() >> 4))
            return Blocks.AIR.defaultBlockState();
        // Slice & Dice samples flying projectiles too. A wet-air check must never
        // generate a missing column just to decide whether a projectile is on fire.
        if (level instanceof ServerLevel server && entity instanceof net.minecraft.world.entity.projectile.Projectile projectile
                && projectile.level()==server && pos.equals(projectile.blockPosition()) && server.getClass()==ServerLevel.class
                && server.getServer().isSameThread() && !server.isDebug()) {
            int cx=pos.getX()>>4,cz=pos.getZ()>>4;
            if(server.getChunkSource().getChunkNow(cx,cz)==null && !VsPhysics.isShipyardBlock(server,pos)
                    && !VS2ReflectionHelper.isOfficialShipyardChunk(server,cx,cz))return Blocks.AIR.defaultBlockState();
        }
        if (entity instanceof ServerPlayer player && !(player instanceof net.minecraftforge.common.util.FakePlayer)
                && level instanceof ServerLevel server && server.getClass() == ServerLevel.class
                && player.level() == server && pos.equals(player.blockPosition())
                && server.getServer().isSameThread() && !server.isDebug() && VsAheadConfig.riders()) {
            int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
            // Use the recent player track even when the seat disappeared or stopped in this tick.
            // Never classify a loaded cell by speed, and never redirect an actual shipyard read.
            if (RiderChunkGate.recentTravel(player)) {
                if (server.getChunkSource().getChunkNow(cx, cz) == null
                        && !VsPhysics.isShipyardBlock(server, pos)
                        && !VS2ReflectionHelper.isOfficialShipyardChunk(server, cx, cz))
                    return Blocks.AIR.defaultBlockState();
            } else if (player.getVehicle() != null && RiderChunkGate.movingSeat(player, player.getVehicle())
                    && RiderWorldHeight.missingWorldColumn(player, server, cx, cz)) {
                return Blocks.AIR.defaultBlockState();
            }
        }
        return level.getBlockState(pos);
    }
}
