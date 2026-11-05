package com.yourname.radaraddon.network;

import com.yourname.radaraddon.RadarAddonLog;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * WP-1 P3 每船批量视觉同步（S2C，{@link TrackNetwork} 编号 3）：同一 tick、同一区块内所有车轮 / 履带 / 起落架格的高频视觉状态一个包
 * （{@code PacketDistributor.TRACKING_CHUNK}）。薄壳：字节布局与量化全在 {@link WheelVisualsCodec}，客户端赋值在
 * {@code WheelBlockEntityBase#applyVisualEntry}（与 NBT 路径共用同一个赋值方法）。解码越界（条数 &gt; 256 / 截断）丢整包并只记一次日志。
 */
public final class WheelVisualsPacket {
	private static boolean warned;

	private final List<WheelVisualEntry> entries;

	public WheelVisualsPacket(List<WheelVisualEntry> entries) {
		this.entries = entries;
	}

	public List<WheelVisualEntry> entries() {
		return entries;
	}

	public static void encode(WheelVisualsPacket p, FriendlyByteBuf buf) {
		ByteBuffer bb = ByteBuffer.allocate(WheelVisualsCodec.size(p.entries));
		WheelVisualsCodec.encode(p.entries, bb);
		buf.writeBytes(bb.array(), 0, bb.position());
	}

	public static WheelVisualsPacket decode(FriendlyByteBuf buf) {
		byte[] raw = new byte[buf.readableBytes()];
		buf.readBytes(raw);
		List<WheelVisualEntry> list = WheelVisualsCodec.decode(ByteBuffer.wrap(raw));
		if (list == null) {
			if (!warned) {
				warned = true;
				RadarAddonLog.warn("[WheelVisuals] dropped a malformed wheel visuals packet (%d bytes, more than %d entries or truncated); logged once",
						raw.length, WheelVisualsCodec.MAX_ENTRIES);
			}
			list = List.of();
		}
		return new WheelVisualsPacket(list);
	}

	public static void handle(WheelVisualsPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
				() -> () -> com.yourname.radaraddon.client.WheelVisualsClient.apply(pkt.entries)));
		ctx.get().setPacketHandled(true);
	}
}
