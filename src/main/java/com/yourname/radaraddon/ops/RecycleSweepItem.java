package com.yourname.radaraddon.ops;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/** 清扫进回收站的掉落物：普通玩家可取出，10 分钟后自动消失。 */
public final class RecycleSweepItem {

	public static final long TTL_MS = 10L * 60L * 1000L;

	public final UUID id;
	public final CompoundTag stackTag;
	public final String name;
	public final int count;
	public final long collectedAtMs;
	public final long expiresAtMs;

	public RecycleSweepItem(UUID id, CompoundTag stackTag, String name, int count,
			long collectedAtMs, long expiresAtMs) {
		this.id = id == null ? UUID.randomUUID() : id;
		this.stackTag = stackTag == null ? new CompoundTag() : stackTag.copy();
		this.name = name == null || name.isEmpty() ? "?" : name;
		this.count = Math.max(1, count);
		this.collectedAtMs = collectedAtMs;
		this.expiresAtMs = expiresAtMs;
	}

	public static RecycleSweepItem of(ItemStack stack, long now) {
		CompoundTag tag = new CompoundTag();
		stack.save(tag);
		String name = stack.getHoverName().getString();
		if (name.isEmpty()) name = stack.getItem().toString();
		return new RecycleSweepItem(UUID.randomUUID(), tag, name, stack.getCount(), now, now + TTL_MS);
	}

	public ItemStack toStack() {
		ItemStack s = ItemStack.of(stackTag);
		if (!s.isEmpty() && count > 0) s.setCount(Math.min(count, s.getMaxStackSize()));
		return s;
	}

	public boolean expired(long now) {
		return now >= expiresAtMs;
	}

	public CompoundTag save() {
		CompoundTag t = new CompoundTag();
		t.putUUID("id", id);
		t.put("stack", stackTag);
		t.putString("name", name);
		t.putInt("count", count);
		t.putLong("at", collectedAtMs);
		t.putLong("exp", expiresAtMs);
		return t;
	}

	public static RecycleSweepItem load(CompoundTag t) {
		if (t == null || !t.contains("stack")) return null;
		UUID id = t.hasUUID("id") ? t.getUUID("id") : UUID.randomUUID();
		return new RecycleSweepItem(id, t.getCompound("stack"), t.getString("name"),
				Math.max(1, t.getInt("count")), t.getLong("at"), t.getLong("exp"));
	}

	public void writeMeta(FriendlyByteBuf buf) {
		buf.writeUUID(id);
		buf.writeUtf(name, 48);
		buf.writeVarInt(count);
		buf.writeLong(expiresAtMs);
	}

	public static RecycleSweepItem readMeta(FriendlyByteBuf buf) {
		UUID id = buf.readUUID();
		String name = buf.readUtf(48);
		int count = buf.readVarInt();
		long exp = buf.readLong();
		return new RecycleSweepItem(id, new CompoundTag(), name, count, exp - TTL_MS, exp);
	}
}
