package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * LIMB-11: a limb control station - the token of the one helmet that works ({@link #NBT_TOKEN}; never sent to clients) and
 * who took it ({@link #NBT_HOLDER}); giving out a new helmet makes a new token, the old helmets stop working (user 11-18
 * 「这个头盔是独一无二的」). Its settings (LimbStationRules: swing, attack, stand-by pose, automatic grab; saved add-only,
 * shown on its screen) go to its ship's tentacles every few ticks while it is on a ship (LimbStation#publish), and the
 * automatic grab runs from here (LimbStation#intercept). Top-level class.
 */
public final class LimbStationBlockEntity extends BlockEntity implements MenuProvider {
	static final String NBT_TOKEN = "HelmetToken", NBT_HOLDER = "HelmetHolder", NBT_SWING = "Swing", NBT_ATTACK = "Attack", NBT_STANDBY = "Standby", NBT_AUTO = "Auto";
	@Nullable
	private UUID token;
	private String holder = "";
	private int swing = 100, attack = 100, standby = LimbStationRules.STANDBY_SCORPION, auto=LimbStationRules.AUTO_MOBS;

	public LimbStationBlockEntity(BlockPos pos, BlockState state) {
		super(LimbRegistry.STATION_BE.get(), pos, state);
	}

	/** On a ship (VS structure): only then does it command anything. */
	public boolean onShip() {
		return level != null && VsPhysics.shipAt(level, worldPosition) != null;
	}

	public String holder() {
		return holder;
	}

	public int swing() {
		return swing;
	}

	public int attack() {
		return attack;
	}

	public int standby() {
		return standby;
	}

	public int auto() {
		return auto;
	}

	/** Whether a helmet with {@code t} is the working one. */
	public boolean accepts(@Nullable UUID t) {
		return token != null && token.equals(t);
	}

	/** A new working helmet for {@code p}: a new token (the old helmets stop working); the caller hands it over. */
	ItemStack issue(ServerPlayer p) {
		token = UUID.randomUUID();
		holder = p.getGameProfile().getName();
		changed();
		return LimbHelmetItem.bound(worldPosition, level == null ? "" : level.dimension().location().toString(), token);
	}

	/** A setting from the screen (LimbStationPacket op), clamped. */
	void set(int op, int value) {
		switch (op) {
			case LimbStationPacket.SWING -> swing = LimbStationRules.clampSwing(value);
			case LimbStationPacket.ATTACK -> attack = LimbStationRules.clampAttack(value);
			case LimbStationPacket.STANDBY -> standby = LimbStationRules.clampStandby(value);
			case LimbStationPacket.AUTO -> auto = LimbStationRules.clampAuto(value);
			default -> {
				return;
			}
		}
		changed();
	}

	private void changed() {
		setChanged();
		if (level != null) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
		}
	}

	/** Server tick (LimbStationBlock's ticker): every LimbStationRules#INTERCEPT_TICKS its settings to its ship, the automatic grab. */
	public static void serverTick(Level level, BlockPos pos, BlockState state, LimbStationBlockEntity be) {
		if (level instanceof ServerLevel sl && sl.getGameTime() % LimbStationRules.INTERCEPT_TICKS == Math.floorMod(pos.asLong(), LimbStationRules.INTERCEPT_TICKS)) {
			LimbStation.publish(sl, be);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		if (token != null) {
			tag.putUUID(NBT_TOKEN, token);
		}
		tag.putString(NBT_HOLDER, holder);
		writeSettings(tag);
	}

	private void writeSettings(CompoundTag tag) {
		tag.putInt(NBT_SWING, swing);
		tag.putInt(NBT_ATTACK, attack);
		tag.putInt(NBT_STANDBY, standby);
		tag.putInt(NBT_AUTO, auto);
	}

	private void readShared(CompoundTag tag) {
		holder = tag.getString(NBT_HOLDER);
		swing = tag.contains(NBT_SWING) ? LimbStationRules.clampSwing(tag.getInt(NBT_SWING)) : 100;
		attack = tag.contains(NBT_ATTACK) ? LimbStationRules.clampAttack(tag.getInt(NBT_ATTACK)) : 100;
		standby = LimbStationRules.clampStandby(tag.getInt(NBT_STANDBY));
		if (tag.contains(NBT_AUTO)) auto = LimbStationRules.clampAuto(tag.getInt(NBT_AUTO));
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		token = tag.hasUUID(NBT_TOKEN) ? tag.getUUID(NBT_TOKEN) : null;
		readShared(tag);
	}

	/** To clients: the holder's name and the settings (never the token). */
	@Override
	public CompoundTag getUpdateTag() {
		CompoundTag t = new CompoundTag();
		t.putString(NBT_HOLDER, holder);
		writeSettings(t);
		return t;
	}

	@Override
	public void handleUpdateTag(CompoundTag tag) {
		readShared(tag);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public void onDataPacket(net.minecraft.network.Connection net, ClientboundBlockEntityDataPacket pkt) {
		CompoundTag t = pkt.getTag();
		readShared(t == null ? new CompoundTag() : t);
	}

	@Override
	public Component getDisplayName() {
		return Component.translatable("block.radaraddon.limb_station");
	}

	@Override
	public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
		return new LimbStationMenu(id, inv, worldPosition);
	}
}
