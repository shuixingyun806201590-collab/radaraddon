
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

import com.yourname.radaraddon.bread.world.inventory.Rackcontrolterminalgui1newMenu;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalorder9Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalorder8Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalorder7Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalorder6Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalorder5Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalorder4Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalorder3Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalorder2Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalorder1Procedure;
import com.yourname.radaraddon.bread.procedures.Rackcontrolterminalorder0Procedure;
import com.yourname.radaraddon.bread.procedures.RackcontrolterminalcormoderesetProcedure;
import com.yourname.radaraddon.bread.procedures.RackcontrolterminalcormodenewProcedure;
import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;

import java.util.function.Supplier;
import java.util.HashMap;

@Mod.EventBusSubscriber(bus = Mod.EventBusSubscriber.Bus.MOD)
public class Rackcontrolterminalgui1newButtonMessage {
	private final int buttonID, x, y, z;

	public Rackcontrolterminalgui1newButtonMessage(FriendlyByteBuf buffer) {
		this.buttonID = buffer.readInt();
		this.x = buffer.readInt();
		this.y = buffer.readInt();
		this.z = buffer.readInt();
	}

	public Rackcontrolterminalgui1newButtonMessage(int buttonID, int x, int y, int z) {
		this.buttonID = buttonID;
		this.x = x;
		this.y = y;
		this.z = z;
	}

	public static void buffer(Rackcontrolterminalgui1newButtonMessage message, FriendlyByteBuf buffer) {
		buffer.writeInt(message.buttonID);
		buffer.writeInt(message.x);
		buffer.writeInt(message.y);
		buffer.writeInt(message.z);
	}

	public static void handler(Rackcontrolterminalgui1newButtonMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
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
		HashMap guistate = Rackcontrolterminalgui1newMenu.guistate;
		// security measure to prevent arbitrary chunk generation
		if (!world.hasChunkAt(new BlockPos(x, y, z)))
			return;
		// 服务端：须开着同一坐标的界面，或人在方块旁（防远程按键）
		if (entity instanceof ServerPlayer _sp) {
			boolean _menuHere = _sp.containerMenu instanceof Rackcontrolterminalgui1newMenu _m && _m.x == x && _m.y == y && _m.z == z;
			if (!_menuHere && !NetworkGuards.requireNearBlock(_sp, new BlockPos(x, y, z)))
				return;
		}
		if (buttonID == 0) {

			Rackcontrolterminalorder0Procedure.execute(world, x, y, z);
		}
		if (buttonID == 1) {

			Rackcontrolterminalorder1Procedure.execute(world, x, y, z);
		}
		if (buttonID == 2) {

			Rackcontrolterminalorder2Procedure.execute(world, x, y, z);
		}
		if (buttonID == 3) {

			Rackcontrolterminalorder3Procedure.execute(world, x, y, z);
		}
		if (buttonID == 4) {

			Rackcontrolterminalorder4Procedure.execute(world, x, y, z);
		}
		if (buttonID == 5) {

			Rackcontrolterminalorder5Procedure.execute(world, x, y, z);
		}
		if (buttonID == 6) {

			Rackcontrolterminalorder6Procedure.execute(world, x, y, z);
		}
		if (buttonID == 7) {

			Rackcontrolterminalorder7Procedure.execute(world, x, y, z);
		}
		if (buttonID == 8) {

			Rackcontrolterminalorder8Procedure.execute(world, x, y, z);
		}
		if (buttonID == 9) {

			Rackcontrolterminalorder9Procedure.execute(world, x, y, z);
		}
		if (buttonID == 10) {

			RackcontrolterminalcormoderesetProcedure.execute(world, x, y, z);
		}
		if (buttonID == 11) {

			RackcontrolterminalcormodenewProcedure.execute(world, x, y, z);
		}
	}

	@SubscribeEvent
	public static void registerMessage(FMLCommonSetupEvent event) {
		MianbaosModernwarfareMod.addNetworkMessage(Rackcontrolterminalgui1newButtonMessage.class, Rackcontrolterminalgui1newButtonMessage::buffer, Rackcontrolterminalgui1newButtonMessage::new, Rackcontrolterminalgui1newButtonMessage::handler);
	}
}
