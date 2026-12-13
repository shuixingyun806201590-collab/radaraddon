package com.yourname.radaraddon.bread.network;

import com.yourname.radaraddon.bread.block.BreadHmgControl;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/** Appended last so the three new bread_mw messages keep stable ids after the existing ones. */
@Mod.EventBusSubscriber(bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BreadHmgNetwork {
	private BreadHmgNetwork() {}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void init(FMLCommonSetupEvent event) {
		MianbaosModernwarfareMod.addNetworkMessage(HeavymachinegunguiButtonMessage.class, HeavymachinegunguiButtonMessage::buffer, HeavymachinegunguiButtonMessage::new, HeavymachinegunguiButtonMessage::handler);
		MianbaosModernwarfareMod.addNetworkMessage(BreadHmgTriggerPacket.class, BreadHmgTriggerPacket::buffer, BreadHmgTriggerPacket::new, BreadHmgTriggerPacket::handler);
		MianbaosModernwarfareMod.addNetworkMessage(BreadHmgReloadPacket.class, BreadHmgReloadPacket::buffer, BreadHmgReloadPacket::new, BreadHmgReloadPacket::handler);
		// BREAD-B2A: appended after every existing bread_mw message (id 6), protocol 2 -> 3
		com.yourname.radaraddon.bread.rpg.BreadRpgReloadPacket.register();
	}

	public static final class HeavymachinegunguiButtonMessage {
		private final BlockPos pos;
		public HeavymachinegunguiButtonMessage(BlockPos pos) { this.pos = pos; }
		public HeavymachinegunguiButtonMessage(FriendlyByteBuf buf) { pos = buf.readBlockPos(); }
		public static void buffer(HeavymachinegunguiButtonMessage msg, FriendlyByteBuf buf) { buf.writeBlockPos(msg.pos); }
		public static void handler(HeavymachinegunguiButtonMessage msg, java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context> ctx) {
			ctx.get().enqueueWork(() -> {
				ServerPlayer player = ctx.get().getSender();
				if (player != null && player.containerMenu instanceof com.yourname.radaraddon.bread.world.inventory.HeavymachinegunguiMenu menu
                        && (menu.position().equals(msg.pos) || menu.block != null && menu.block.getBlockPos().equals(msg.pos)) && menu.stillValid(player)
                        && menu.block instanceof com.yourname.radaraddon.bread.block.BreadHmgGun gun) {
                    gun.setFiringFlash(!gun.firingFlash());
                    com.yourname.radaraddon.bread.block.BreadHmgAccess.changed(menu.block);
                }
			});
			ctx.get().setPacketHandled(true);
		}
	}

	public static final class BreadHmgTriggerPacket {
		private final BlockPos pos;
		private final boolean held;
		public BreadHmgTriggerPacket(BlockPos pos, boolean held) { this.pos = pos; this.held = held; }
		public BreadHmgTriggerPacket(FriendlyByteBuf buf) { pos = buf.readBlockPos(); held = buf.readBoolean(); }
		public static void buffer(BreadHmgTriggerPacket msg, FriendlyByteBuf buf) { buf.writeBlockPos(msg.pos); buf.writeBoolean(msg.held); }
		public static void handler(BreadHmgTriggerPacket msg, java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context> ctx) {
			ctx.get().enqueueWork(() -> {
				ServerPlayer player = ctx.get().getSender();
				if (player != null) BreadHmgControl.trigger(player, msg.pos, msg.held);
			});
			ctx.get().setPacketHandled(true);
		}
	}

	public static final class BreadHmgReloadPacket {
		private final BlockPos pos;
		public BreadHmgReloadPacket(BlockPos pos) { this.pos = pos; }
		public BreadHmgReloadPacket(FriendlyByteBuf buf) { pos = buf.readBlockPos(); }
		public static void buffer(BreadHmgReloadPacket msg, FriendlyByteBuf buf) { buf.writeBlockPos(msg.pos); }
		public static void handler(BreadHmgReloadPacket msg, java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context> ctx) {
			ctx.get().enqueueWork(() -> {
				ServerPlayer player = ctx.get().getSender();
				if (player != null) BreadHmgControl.reload(player, msg.pos);
			});
			ctx.get().setPacketHandled(true);
		}
	}
}
