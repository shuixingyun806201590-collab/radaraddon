package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.SensorDisplayWrench;
import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 手办水平朝向。0 到 359 度，每格滚轮 15 度。 */
public final class DsFigurineYawPacket {

	public static final int STEP = 15;

	public final BlockPos pos;
	public final int yaw;

	public DsFigurineYawPacket(BlockPos pos, int yaw) {
		this.pos = pos;
		this.yaw = wrap(yaw);
	}

	public static int wrap(int yaw) {
		return Math.floorMod(yaw, 360);
	}

	public static int step(int yaw, double delta) {
		return wrap(wrap(yaw) + (delta > 0.0 ? STEP : -STEP));
	}

	public static void encode(DsFigurineYawPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeVarInt(pkt.yaw);
	}

	public static DsFigurineYawPacket decode(FriendlyByteBuf buf) {
		return new DsFigurineYawPacket(buf.readBlockPos(), buf.readVarInt());
	}

	public static void handle(DsFigurineYawPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender != null) {
				apply(sender, pkt);
				return;
			}
			SafeClientDispatch.run(
					"com.yourname.radaraddon.client.DsFigurineClientHooks",
					"yaw",
					DsFigurineYawPacket.class,
					pkt);
		});
		ctx.get().setPacketHandled(true);
	}

	private static void apply(ServerPlayer player, DsFigurineYawPacket pkt) {
		if (player == null || pkt == null || pkt.pos == null || !SensorDisplayWrench.held(player)) {
			return;
		}
		ServerLevel level = player.serverLevel();
		BlockPos pos = pkt.pos;
		int yaw = wrap(pkt.yaw);
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk == null || chunk.getBlockState(pos).getBlock() != RadarAddonMod.DS_FIGURINE_BLOCK.get()) {
			return;
		}
		if (!lookingAt(player, pos) && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 100.0) {
			return;
		}
		BlockEntity raw = chunk.getBlockEntities().get(pos);
		if (!(raw instanceof DsFigurineBlockEntity fig)) {
			return;
		}
		fig.yawDeg = yaw;
		fig.setChanged();
		DsFigurineYawPacket out = new DsFigurineYawPacket(pos, yaw);
		DsFigurineChannel.sendTracking(level, pos, out);
		DsFigurineChannel.sendToClient(player, out);
		// #region agent log
		DsNdjson.log("G", "DsFigurineYawPacket.apply", "yaw-ok",
				"{\"yaw\":" + yaw + ",\"x\":" + pos.getX() + ",\"y\":" + pos.getY() + ",\"z\":" + pos.getZ() + "}");
		// #endregion
	}

	private static boolean lookingAt(ServerPlayer player, BlockPos pos) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(8.0));
		BlockHitResult hit = player.serverLevel().clip(new net.minecraft.world.level.ClipContext(
				eye, end, net.minecraft.world.level.ClipContext.Block.OUTLINE,
				net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.BLOCK && pos.equals(hit.getBlockPos());
	}
}
