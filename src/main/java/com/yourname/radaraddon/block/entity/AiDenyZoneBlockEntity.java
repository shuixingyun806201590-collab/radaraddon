package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.harbor.AiDenyZoneStorage;
import com.yourname.radaraddon.menu.AiDenyZoneMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class AiDenyZoneBlockEntity extends BlockEntity implements MenuProvider {

	public static final int DEFAULT_RADIUS = 64;

	private int radius = DEFAULT_RADIUS;
	private boolean enabled = false;

	public AiDenyZoneBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.AI_DENY_ZONE_ENTITY.get(), pos, state);
	}

	public int getRadius() {
		return radius;
	}

	public boolean isEnabled() {
		return enabled;
	}

	public void setRadius(int radius) {
		this.radius = Mth.clamp(radius, AiDenyZoneStorage.RADIUS_MIN, AiDenyZoneStorage.RADIUS_MAX);
		syncStorage();
		setChanged();
		pushUpdate();
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
		syncStorage();
		setChanged();
		pushUpdate();
	}

	public void toggleEnabled() {
		setEnabled(!this.enabled);
	}

	private void syncStorage() {
		if (!(level instanceof ServerLevel sl)) return;
		if (enabled) {
			AiDenyZoneStorage.get(sl).put(worldPosition, radius);
		} else {
			AiDenyZoneStorage.get(sl).remove(worldPosition);
		}
	}

	private void pushUpdate() {
		if (level != null && !level.isClientSide()) {
			BlockState st = getBlockState();
			level.sendBlockUpdated(worldPosition, st, st, 3);
		}
	}

	@Override
	public void onLoad() {
		super.onLoad();
		syncStorage();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putInt("Radius", radius);
		tag.putBoolean("Enabled", enabled);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		if (tag.contains("Radius")) {
			radius = Mth.clamp(tag.getInt("Radius"), AiDenyZoneStorage.RADIUS_MIN, AiDenyZoneStorage.RADIUS_MAX);
		} else {
			radius = DEFAULT_RADIUS;
		}
		enabled = tag.getBoolean("Enabled");
	}

	@Override
	public CompoundTag getUpdateTag() {
		CompoundTag tag = super.getUpdateTag();
		saveAdditional(tag);
		return tag;
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public Component getDisplayName() {
		return Component.translatable("block.radaraddon.ai_deny_zone");
	}

	@Nullable
	@Override
	public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
		return new AiDenyZoneMenu(id, worldPosition, radius, enabled);
	}
}
