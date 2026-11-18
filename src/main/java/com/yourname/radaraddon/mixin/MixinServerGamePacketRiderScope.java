package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.world.RiderChunkGate;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * VSPEED-2 (see RiderChunkGate): a player's movement packets, bracketed: the server moves the player there and then,
 * with collisions against the world. (On the network's thread the packet is only handed over to the server's: the
 * gate does nothing there.)
 */
@Mixin(value = ServerGamePacketListenerImpl.class, priority = 1090)
public abstract class MixinServerGamePacketRiderScope {
	private ServerPlayer radaraddon$rider() {
		return ((ServerGamePacketListenerImpl) (Object) this).player;
	}

	@Inject(method = {"handleMovePlayer(Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;)V", "m_7185_(Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;)V"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$riderEnterMove(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
		RiderChunkGate.enter(radaraddon$rider(), 4);
	}

	@Inject(method = {"handleMovePlayer(Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;)V", "m_7185_(Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket;)V"}, at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$riderLeaveMove(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
		RiderChunkGate.leave();
	}

	@Inject(method = {"handleMoveVehicle(Lnet/minecraft/network/protocol/game/ServerboundMoveVehiclePacket;)V", "m_5659_(Lnet/minecraft/network/protocol/game/ServerboundMoveVehiclePacket;)V"}, at = @At("HEAD"), remap = false, require = 0)
	private void radaraddon$riderEnterVehicle(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
		RiderChunkGate.enter(radaraddon$rider(), 4);
	}

	@Inject(method = {"handleMoveVehicle(Lnet/minecraft/network/protocol/game/ServerboundMoveVehiclePacket;)V", "m_5659_(Lnet/minecraft/network/protocol/game/ServerboundMoveVehiclePacket;)V"}, at = @At("RETURN"), remap = false, require = 0)
	private void radaraddon$riderLeaveVehicle(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
		RiderChunkGate.leave();
	}
}
