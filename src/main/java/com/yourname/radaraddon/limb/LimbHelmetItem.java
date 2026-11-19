package com.yourname.radaraddon.limb;

import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * LIMB-11 (user 11-18 「里面的gui会自带给予一个帽子或者说头盔 这个头盔是独一无二的 玩家可以带在头上」): the limb control helmet.
 * Only a limb control station gives it out (no recipe), bound to that station by item NBT {@link #TAG} (add-only): the
 * station's position, its dimension and a token; the station keeps only the newest token, so of the helmets it gave out
 * only the newest works (LimbStationRules). Worn on the head it shows the control HUD and takes the control keys. Top-level
 * class.
 */
public final class LimbHelmetItem extends ArmorItem {
	/** The binding (item NBT, add-only): {@code Pos} long, {@code Dim} string, {@code Token} UUID. */
	public static final String TAG = "LimbStation";
	static final String POS = "Pos", DIM = "Dim", TOKEN = "Token";

	public LimbHelmetItem() {
		super(LimbHelmetMaterial.INSTANCE, ArmorItem.Type.HELMET, new Item.Properties().stacksTo(1));
	}

	@Override
	public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
		return "radaraddon:textures/models/armor/limb_helmet_layer_1.png";
	}

	/** A helmet bound to the station at {@code pos} in {@code dim} with {@code token}. */
	public static ItemStack bound(BlockPos pos, String dim, UUID token) {
		ItemStack s = new ItemStack(LimbRegistry.HELMET.get());
		CompoundTag t = new CompoundTag();
		t.putLong(POS, pos.asLong());
		t.putString(DIM, dim);
		t.putUUID(TOKEN, token);
		s.getOrCreateTag().put(TAG, t);
		return s;
	}

	/** The helmet {@code p} wears (empty: none). */
	public static ItemStack worn(Player p) {
		ItemStack s = p == null ? ItemStack.EMPTY : p.getItemBySlot(EquipmentSlot.HEAD);
		return s.getItem() instanceof LimbHelmetItem ? s : ItemStack.EMPTY;
	}

	@Nullable
	private static CompoundTag binding(ItemStack s) {
		CompoundTag t = s.getTag();
		return t != null && t.contains(TAG) ? t.getCompound(TAG) : null;
	}

	/** Its station's position, null unbound. */
	@Nullable
	public static BlockPos station(ItemStack s) {
		CompoundTag t = binding(s);
		return t == null || !t.contains(POS) ? null : BlockPos.of(t.getLong(POS));
	}

	/** Its station's dimension ("" unbound). */
	public static String dimension(ItemStack s) {
		CompoundTag t = binding(s);
		return t == null ? "" : t.getString(DIM);
	}

	/** Its token, null unbound. */
	@Nullable
	public static UUID token(ItemStack s) {
		CompoundTag t = binding(s);
		return t == null || !t.hasUUID(TOKEN) ? null : t.getUUID(TOKEN);
	}

	@Override
	public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
		BlockPos at = station(stack);
		if (at == null) {
			tip.add(Component.translatable("item.radaraddon.limb_helmet.unbound").withStyle(ChatFormatting.GRAY));
		} else {
			tip.add(Component.translatable("item.radaraddon.limb_helmet.bound", at.getX(), at.getY(), at.getZ()).withStyle(ChatFormatting.GREEN));
		}
		tip.add(Component.translatable("item.radaraddon.limb_helmet.hint").withStyle(ChatFormatting.DARK_GRAY));
	}
}
