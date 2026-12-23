package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.debug.AirCombatProbe;
import com.yourname.radaraddon.world.AiPilotMove;
import com.yourname.radaraddon.world.RiderChunkGate;
import com.yourname.radaraddon.world.ChunkFreeWeapons;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.RiderSupportHeight;
import com.yourname.radaraddon.world.RiderWorldHeight;
import com.yourname.radaraddon.world.FlightReadScope;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * VSPEED-2 (see RiderChunkGate): Forge has every entity that is moved into a chunk load that chunk at once
 * (Entity.setPosRaw, "ensure target chunk is loaded"). For an entity carried fast the chunk is taken only if it is
 * there. Woven into vanilla: may name this mod's classes.
 */
@Mixin(value = Entity.class, priority = 1090)
public abstract class MixinEntityRiderNoSyncChunk {

	// setOnGround(true) has already marked contact with the VS deck. Only its subsequent
	// lookup for a supporting *world block* can be empty by construction.
	@Redirect(method = "m_289600_(ZLnet/minecraft/world/phys/Vec3;)V", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/world/level/Level;m_285750_(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/Optional;"), remap = false, require = 0)
	private Optional<BlockPos> radaraddon$riderSupportSrg(Level level, Entity entity, AABB feet, boolean onGround, Vec3 movement) {
		return radaraddon$support(level, entity, feet, onGround, movement);
	}

	@Redirect(method = "checkSupportingBlock(ZLnet/minecraft/world/phys/Vec3;)V", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/world/level/Level;findSupportingBlock(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/Optional;"), remap = false, require = 0)
	private Optional<BlockPos> radaraddon$riderSupportNamed(Level level, Entity entity, AABB feet, boolean onGround, Vec3 movement) {
		return radaraddon$support(level, entity, feet, onGround, movement);
	}

	@Unique
	private Optional<BlockPos> radaraddon$support(Level level, Entity entity, AABB feet, boolean onGround, Vec3 movement) {
		if (onGround && movement == null && entity instanceof ServerPlayer player && level instanceof ServerLevel server
				&& player.level() == server && !server.isDebug()
				&& RiderChunkGate.onServerThread() && VsAheadConfig.riders()) {
			Entity seat = player.getVehicle();
			if (RiderWorldHeight.isFlightSeat(seat) && RiderChunkGate.movingSeat(player, seat)
					&& VsPhysics.isShipyardBlock(server, seat.blockPosition()) && !VsPhysics.isShipyardBlock(server, player.blockPosition())) {
				if (RiderSupportHeight.outside(feet.minY, feet.maxY, server.getMinBuildHeight(), server.getMaxBuildHeight()))
					return Optional.empty();
				// A carried passenger's VS deck contact is already established. Query resident world
				// supports normally, but never wait for terrain below the flying seat to become FULL.
				Object previous = FlightReadScope.enterSupport(player);
				try { return level.findSupportingBlock(entity, feet); }
				finally { FlightReadScope.leaveSupport(previous); }
			}
		}
		return level.findSupportingBlock(entity, feet);
	}

	@Redirect(method = {"setPosRaw(DDD)V", "m_20343_(DDD)V"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;m_6325_(II)Lnet/minecraft/world/level/chunk/LevelChunk;"), remap = false, require = 0)
	private LevelChunk radaraddon$riderNoSyncLoad(Level level, int cx, int cz) {
		if (level instanceof ServerLevel sl && RiderChunkGate.onServerThread()) {
			RiderChunkGate.sawHook(16);
			LevelChunk now = sl.getChunkSource().getChunkNow(cx, cz);
			if (now != null) return now;
			Entity moved = (Entity) (Object) this;
			// A no-save escape seat follows a short world-space curve. Never synchronously
			// generate terrain for the seat or the pilot being positioned by that seat.
			if (moved instanceof com.yourname.radaraddon.testflight.craft.EscapeSeat
					|| (moved instanceof ServerPlayer && moved.getVehicle() instanceof com.yourname.radaraddon.testflight.craft.EscapeSeat chair
						&& chair.getFirstPassenger() == moved && chair.chunkPosition().x == cx && chair.chunkPosition().z == cz))
				return null;
			// Forge's setPosRaw check only ensures residency. The runtime has already swept
			// this move and separately requests exact terrain for contacts that need it.
			if (ChunkFreeWeapons.active(moved) || (ChunkFreeWeapons.supportsLogicalFlight(moved) && MunitionRuntime.managed(moved))
					|| RiderChunkGate.open(sl, cx, cz) || RiderChunkGate.fast(moved)) {
				RiderChunkGate.countAnswered();
				return null;
			}
			// Forge discards this return value (POP). Keep the move, so TAOV can update its
			// normal chunk tickets at the destination even when no chunk is ready yet.
			if (moved instanceof ServerPlayer pilot && AiPilotMove.deferResidency(sl, pilot)) {
				AirCombatProbe.pilotDeferred();
				RiderChunkGate.countAnswered();
				return null;
			}
		}
		return level.getChunk(cx, cz);
	}
}
