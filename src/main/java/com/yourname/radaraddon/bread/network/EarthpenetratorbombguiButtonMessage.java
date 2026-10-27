
package com.yourname.radaraddon.bread.network;

import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import com.yourname.radaraddon.network.NetworkGuards;

import com.yourname.radaraddon.bread.world.inventory.EarthpenetratorbombguiMenu;
import com.yourname.radaraddon.bread.procedures.EarthpenetratorbombrangeresetProcedure;
import com.yourname.radaraddon.bread.procedures.EarthpenetratorbombrangeplusProcedure;
import com.yourname.radaraddon.bread.procedures.EarthpenetratorbombrangeminusProcedure;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;

import java.util.function.Supplier;
import java.util.HashMap;

@Mod.EventBusSubscriber(bus = Mod.EventBusSubscriber.Bus.MOD)
public class EarthpenetratorbombguiButtonMessage {
	private final int buttonID, x, y, z;

	public EarthpenetratorbombguiButtonMessage(FriendlyByteBuf buffer) {
		this.buttonID = buffer.readInt();
		this.x = buffer.readInt();
		this.y = buffer.readInt();
		this.z = buffer.readInt();
	}

	public EarthpenetratorbombguiButtonMessage(int buttonID, int x, int y, int z) {
		this.buttonID = buttonID;
		this.x = x;
		this.y = y;
		this.z = z;
	}

	public static void buffer(EarthpenetratorbombguiButtonMessage message, FriendlyByteBuf buffer) {
		buffer.writeInt(message.buttonID);
		buffer.writeInt(message.x);
		buffer.writeInt(message.y);
		buffer.writeInt(message.z);
	}

	public static void handler(EarthpenetratorbombguiButtonMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
		NetworkEvent.Context context = contextSupplier.get();
		context.enqueueWork(() -> {
			Player entity = context.getSender();
			int buttonID = message.buttonID;
			int x = message.x;
			int y = message.y;
			int z = message.z;
			handleButtonAction(entity, buttonID, x, y, z);
		});
		context.setPacketHandled(true);
	}

	public static void handleButtonAction(Player entity, int buttonID, int x, int y, int z) {
		Level world = entity.level();
		HashMap guistate = EarthpenetratorbombguiMenu.guistate;
		// security measure to prevent arbitrary chunk generation
		if (!world.hasChunkAt(new BlockPos(x, y, z)))
			return;
		// 服务端：须开着同一坐标的界面，或人在方块旁（防远程按键）
		if (entity instanceof ServerPlayer _sp) {
			boolean _menuHere = _sp.containerMenu instanceof EarthpenetratorbombguiMenu _m && _m.x == x && _m.y == y && _m.z == z;
			if (!_menuHere && !NetworkGuards.requireNearBlock(_sp, new BlockPos(x, y, z)))
				return;
		}
		if (buttonID == 0) {

			EarthpenetratorbombrangeminusProcedure.execute(world, x, y, z);
		}
		if (buttonID == 1) {

			EarthpenetratorbombrangeresetProcedure.execute(world, x, y, z);
		}
		if (buttonID == 2) {

			EarthpenetratorbombrangeplusProcedure.execute(world, x, y, z);
		}
	}

	@SubscribeEvent
	public static void registerMessage(FMLCommonSetupEvent event) {
		MianbaosModernwarfareMod.addNetworkMessage(EarthpenetratorbombguiButtonMessage.class, EarthpenetratorbombguiButtonMessage::buffer, EarthpenetratorbombguiButtonMessage::new, EarthpenetratorbombguiButtonMessage::handler);
	}
}
