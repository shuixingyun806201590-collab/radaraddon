package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.RadarAddonMod;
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

/** 手办缩放。绝对值，30 到 280，100 是原来的大小。 */
public final class DsFigurineZoomPacket {

	public static final int MIN = 30;
	public static final int MAX = 280;
	public static final int NORMAL = 100;

	public final BlockPos pos;
	public final int zoom;

	public DsFigurineZoomPacket(BlockPos pos, int zoom) {
		this.pos = pos;
		this.zoom = clamp(zoom);
	}

	public static int clamp(int zoom) {
		if (zoom < MIN || zoom > MAX) {
			return NORMAL;
		}
		return zoom;
	}

	public static int step(int zoom, double delta) {
		int z = clamp(zoom);
		int next = delta > 0.0 ? z + 10 : z - 10;
		if (next < MIN) {
			return MIN;
		}
		if (next > MAX) {
			return MAX;
		}
		return next;
	}

	public static void encode(DsFigurineZoomPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeVarInt(pkt.zoom);
	}

	public static DsFigurineZoomPacket decode(FriendlyByteBuf buf) {
		return new DsFigurineZoomPacket(buf.readBlockPos(), buf.readVarInt());
	}

	public static void handle(DsFigurineZoomPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender != null) {
				apply(sender, pkt);
				return;
			}
			SafeClientDispatch.run(
					"com.yourname.radaraddon.client.DsFigurineClientHooks",
					"zoom",
					DsFigurineZoomPacket.class,
					pkt);
		});
		ctx.get().setPacketHandled(true);
	}

	private static void apply(ServerPlayer player, DsFigurineZoomPacket pkt) {
		if (player == null || pkt == null || pkt.pos == null) {
			return;
		}
		ServerLevel level = player.serverLevel();
		BlockPos pos = pkt.pos;
		int zoom = clamp(pkt.zoom);
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk == null || chunk.getBlockState(pos).getBlock() != RadarAddonMod.DS_FIGURINE_BLOCK.get()) {
			// #region agent log
			DsNdjson.log("G", "DsFigurineZoomPacket.apply", "zoom-miss",
					"{\"x\":" + pos.getX() + ",\"y\":" + pos.getY() + ",\"z\":" + pos.getZ() + "}");
			// #endregion
			return;
		}
		if (!lookingAt(player, pos) && player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 100.0) {
			// #region agent log
			DsNdjson.log("G", "DsFigurineZoomPacket.apply", "zoom-far",
					"{\"x\":" + pos.getX() + ",\"y\":" + pos.getY() + ",\"z\":" + pos.getZ() + "}");
			// #endregion
			return;
		}
		BlockEntity raw = chunk.getBlockEntities().get(pos);
		if (!(raw instanceof DsFigurineBlockEntity fig)) {
			// #region agent log
			DsNdjson.log("G", "DsFigurineZoomPacket.apply", "zoom-be-miss",
					"{\"x\":" + pos.getX() + ",\"y\":" + pos.getY() + ",\"z\":" + pos.getZ() + "}");
			// #endregion
			return;
		}
		fig.zoom = zoom;
		fig.setChanged();
		DsFigurineZoomPacket out = new DsFigurineZoomPacket(pos, zoom);
		DsFigurineChannel.sendTracking(level, pos, out);
		DsFigurineChannel.sendToClient(player, out);
		// #region agent log
		DsNdjson.log("G", "DsFigurineZoomPacket.apply", "zoom-ok",
				"{\"zoom\":" + zoom + ",\"x\":" + pos.getX() + ",\"y\":" + pos.getY() + ",\"z\":" + pos.getZ() + "}");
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
