package com.yourname.radaraddon.bread.network;

import com.yourname.radaraddon.RadarAddonMod;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * BREAD-B1 §3.4: read-only bridge for the old capability key {@code mianbaos_modernwarfare:player_variables}.
 * <p>
 * A player saved by the original mianbao mod carries the bread player variables under the old key. This provider
 * is attached under that key, so Forge hands it the old tag; it merges the tag into the current
 * {@code radaraddon:player_variables} capability <b>only while that one is still at its defaults</b> (a player
 * already saved by this mod keeps its own values). It never writes the old data back: serialization is an empty
 * tag, and an empty tag is ignored on read.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BreadLegacyPlayerVariables implements ICapabilitySerializable<Tag> {
	public static final ResourceLocation LEGACY_KEY = new ResourceLocation("mianbaos_modernwarfare", "player_variables");

	private final Player player;

	private BreadLegacyPlayerVariables(Player player) {
		this.player = player;
	}

	@SubscribeEvent
	public static void onAttach(AttachCapabilitiesEvent<Entity> event) {
		// The original mianbao jar still installed beside the port attaches its own provider under this very key:
		// adding ours too throws "Duplicate Capability Key" for every player (user log 11-20). Its data is live then.
		if (event.getObject() instanceof Player player && !(player instanceof FakePlayer)
				&& !event.getCapabilities().containsKey(LEGACY_KEY)) {
			event.addCapability(LEGACY_KEY, new BreadLegacyPlayerVariables(player));
		}
	}

	@Override
	public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
		return LazyOptional.empty();
	}

	@Override
	public Tag serializeNBT() {
		return new CompoundTag();
	}

	@Override
	public void deserializeNBT(Tag tag) {
		if (!(tag instanceof CompoundTag old) || old.isEmpty()) {
			return;
		}
		player.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(current -> {
			if (isDefault(current)) {
				current.readNBT(old);
			}
		});
	}

	static boolean isDefault(MianbaosModernwarfareModVariables.PlayerVariables vars) {
		return vars.writeNBT().equals(new MianbaosModernwarfareModVariables.PlayerVariables().writeNBT());
	}
}
