package com.yourname.radaraddon.bread.network;

import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.Capability;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.Direction;

import com.yourname.radaraddon.bread.MianbaosModernwarfareMod;
import com.yourname.radaraddon.network.SafeClientDispatch;

import java.util.function.Supplier;

@Mod.EventBusSubscriber(bus = Mod.EventBusSubscriber.Bus.MOD)
public class MianbaosModernwarfareModVariables {
	public static boolean drone_spawn = false;

	@SubscribeEvent
	public static void init(FMLCommonSetupEvent event) {
		MianbaosModernwarfareMod.addNetworkMessage(PlayerVariablesSyncMessage.class, PlayerVariablesSyncMessage::buffer, PlayerVariablesSyncMessage::new, PlayerVariablesSyncMessage::handler);
	}

	@SubscribeEvent
	public static void init(RegisterCapabilitiesEvent event) {
		event.register(PlayerVariables.class);
	}

	@Mod.EventBusSubscriber
	public static class EventBusVariableHandlers {
		@SubscribeEvent
		public static void onPlayerLoggedInSyncPlayerVariables(PlayerEvent.PlayerLoggedInEvent event) {
			if (!event.getEntity().level().isClientSide())
				((PlayerVariables) event.getEntity().getCapability(PLAYER_VARIABLES_CAPABILITY, null).orElse(new PlayerVariables())).syncPlayerVariables(event.getEntity());
		}

		@SubscribeEvent
		public static void onPlayerRespawnedSyncPlayerVariables(PlayerEvent.PlayerRespawnEvent event) {
			if (!event.getEntity().level().isClientSide())
				((PlayerVariables) event.getEntity().getCapability(PLAYER_VARIABLES_CAPABILITY, null).orElse(new PlayerVariables())).syncPlayerVariables(event.getEntity());
		}

		@SubscribeEvent
		public static void onPlayerChangedDimensionSyncPlayerVariables(PlayerEvent.PlayerChangedDimensionEvent event) {
			if (!event.getEntity().level().isClientSide())
				((PlayerVariables) event.getEntity().getCapability(PLAYER_VARIABLES_CAPABILITY, null).orElse(new PlayerVariables())).syncPlayerVariables(event.getEntity());
		}

		@SubscribeEvent
		public static void clonePlayer(PlayerEvent.Clone event) {
			event.getOriginal().revive();
			PlayerVariables original = ((PlayerVariables) event.getOriginal().getCapability(PLAYER_VARIABLES_CAPABILITY, null).orElse(new PlayerVariables()));
			PlayerVariables clone = ((PlayerVariables) event.getEntity().getCapability(PLAYER_VARIABLES_CAPABILITY, null).orElse(new PlayerVariables()));
			if (!event.isWasDeath()) {
				clone.UCAVtime = original.UCAVtime;
				clone.UCAVlogic = original.UCAVlogic;
				clone.UCAVcoorX = original.UCAVcoorX;
				clone.UCAVcoorY = original.UCAVcoorY;
				clone.UCAVcoorZ = original.UCAVcoorZ;
				clone.laserpointerchange = original.laserpointerchange;
				clone.flash_time = original.flash_time;
				clone.flashed = original.flashed;
				clone.camera_shake = original.camera_shake;
				clone.camera_shake_time = original.camera_shake_time;
				clone.nuke_fog = original.nuke_fog;
				clone.nuke_fog_time = original.nuke_fog_time;
				clone.nuclear_camera_shake = original.nuclear_camera_shake;
			}
		}
	}

	public static final Capability<PlayerVariables> PLAYER_VARIABLES_CAPABILITY = CapabilityManager.get(new CapabilityToken<PlayerVariables>() {
	});

	@Mod.EventBusSubscriber
	private static class PlayerVariablesProvider implements ICapabilitySerializable<Tag> {
		@SubscribeEvent
		public static void onAttachCapabilities(AttachCapabilitiesEvent<Entity> event) {
			if (event.getObject() instanceof Player && !(event.getObject() instanceof FakePlayer))
				event.addCapability(new ResourceLocation("radaraddon", "player_variables"), new PlayerVariablesProvider());
		}

		private final PlayerVariables playerVariables = new PlayerVariables();
		private final LazyOptional<PlayerVariables> instance = LazyOptional.of(() -> playerVariables);

		@Override
		public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
			return cap == PLAYER_VARIABLES_CAPABILITY ? instance.cast() : LazyOptional.empty();
		}

		@Override
		public Tag serializeNBT() {
			return playerVariables.writeNBT();
		}

		@Override
		public void deserializeNBT(Tag nbt) {
			playerVariables.readNBT(nbt);
		}
	}

	public static class PlayerVariables {
		public double UCAVtime = 0;
		public boolean UCAVlogic = false;
		public double UCAVcoorX = 0;
		public double UCAVcoorY = 0;
		public double UCAVcoorZ = 0;
		public double laserpointerchange = 0;
		public double flash_time = 0.0;
		public boolean flashed = false;
		public boolean camera_shake = false;
		public double camera_shake_time = 0;
		public boolean nuke_fog = false;
		public double nuke_fog_time = 0;
		public boolean nuclear_camera_shake = false;

		public void syncPlayerVariables(Entity entity) {
			if (entity instanceof ServerPlayer serverPlayer)
				MianbaosModernwarfareMod.PACKET_HANDLER.send(PacketDistributor.PLAYER.with(() -> serverPlayer), new PlayerVariablesSyncMessage(this));
		}

		public Tag writeNBT() {
			CompoundTag nbt = new CompoundTag();
			nbt.putDouble("UCAVtime", UCAVtime);
			nbt.putBoolean("UCAVlogic", UCAVlogic);
			nbt.putDouble("UCAVcoorX", UCAVcoorX);
			nbt.putDouble("UCAVcoorY", UCAVcoorY);
			nbt.putDouble("UCAVcoorZ", UCAVcoorZ);
			nbt.putDouble("laserpointerchange", laserpointerchange);
			nbt.putDouble("flash_time", flash_time);
			nbt.putBoolean("flashed", flashed);
			nbt.putBoolean("camera_shake", camera_shake);
			nbt.putDouble("camera_shake_time", camera_shake_time);
			nbt.putBoolean("nuke_fog", nuke_fog);
			nbt.putDouble("nuke_fog_time", nuke_fog_time);
			nbt.putBoolean("nuclear_camera_shake", nuclear_camera_shake);
			return nbt;
		}

		public void readNBT(Tag tag) {
			CompoundTag nbt = (CompoundTag) tag;
			UCAVtime = nbt.getDouble("UCAVtime");
			UCAVlogic = nbt.getBoolean("UCAVlogic");
			UCAVcoorX = nbt.getDouble("UCAVcoorX");
			UCAVcoorY = nbt.getDouble("UCAVcoorY");
			UCAVcoorZ = nbt.getDouble("UCAVcoorZ");
			laserpointerchange = nbt.getDouble("laserpointerchange");
			flash_time = nbt.getDouble("flash_time");
			flashed = nbt.getBoolean("flashed");
			camera_shake = nbt.getBoolean("camera_shake");
			camera_shake_time = nbt.getDouble("camera_shake_time");
			nuke_fog = nbt.getBoolean("nuke_fog");
			nuke_fog_time = nbt.getDouble("nuke_fog_time");
			nuclear_camera_shake = nbt.getBoolean("nuclear_camera_shake");
		}
	}

	public static class PlayerVariablesSyncMessage {
		private final PlayerVariables data;

		public PlayerVariablesSyncMessage(FriendlyByteBuf buffer) {
			this.data = new PlayerVariables();
			this.data.readNBT(buffer.readNbt());
		}

		public PlayerVariablesSyncMessage(PlayerVariables data) {
			this.data = data;
		}

		public static void buffer(PlayerVariablesSyncMessage message, FriendlyByteBuf buffer) {
			buffer.writeNbt((CompoundTag) message.data.writeNBT());
		}

		public static void handler(PlayerVariablesSyncMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
			NetworkEvent.Context context = contextSupplier.get();
			context.enqueueWork(() -> {
				if (!context.getDirection().getReceptionSide().isServer()) {
					SafeClientDispatch.run(
							"com.yourname.radaraddon.client.BreadPlayerVarsClient",
							"apply",
							PlayerVariables.class,
							message.data);
				}
			});
			context.setPacketHandled(true);
		}
	}
}
