package com.yourname.radaraddon.item;

import com.yourname.radaraddon.magazine.MagazineMountBind;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** 手持弹药库对准炮架右键，把这门炮写进物品，放下后并入弹药区。 */
public class MagazineBlockItem extends BlockItem {
    public MagazineBlockItem(Block block, Item.Properties properties) {
        super(block, properties);
    }

    public static boolean isBindTarget(Block block) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
        if (id == null) return false;
        String path = id.getPath();
        if ("createbigcannons".equals(id.getNamespace())
                && ("cannon_mount".equals(path) || "fixed_cannon_mount".equals(path))) {
            return true;
        }
        return "taov_core".equals(id.getNamespace()) && "cannon_companion".equals(path);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();
        if (!isBindTarget(level.getBlockState(pos).getBlock()) || ctx.getItemInHand().isEmpty()) {
            return super.useOn(ctx);
        }
        if (!level.isClientSide && ctx.getPlayer() != null) {
            ItemStack hand = ctx.getItemInHand();
            CompoundTag tag = hand.getOrCreateTag();
            ListTag list = tag.getList("MagBinds", Tag.TAG_COMPOUND);
            long ship = 0L;
            try {
                ship = VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(level, pos));
            } catch (Throwable ignored) {
            }
            boolean exists = false;
            for (int i = 0; i < list.size(); i++) {
                CompoundTag old = list.getCompound(i);
                if (old.getLong("Ship") == ship
                        && net.minecraft.nbt.NbtUtils.readBlockPos(old.getCompound("Pos")).equals(pos)) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                list.add(new MagazineMountBind(pos, ship).save());
                tag.put("MagBinds", list);
            }
            ctx.getPlayer().displayClientMessage(Component.literal(
                    (exists ? "这门炮已经绑过" : "已绑定炮架") + "  共 " + list.size() + " 门"), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        int n = 0;
        if (stack.hasTag()) n = stack.getTag().getList("MagBinds", Tag.TAG_COMPOUND).size();
        if (n > 0) tip.add(Component.literal("已绑定 " + n + " 门炮架"));
        else tip.add(Component.literal("右键炮架可绑定，可连续绑多门"));
    }
}
