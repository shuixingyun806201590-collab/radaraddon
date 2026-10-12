package com.yourname.radaraddon.munition;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;

/**
 * CC 海龟 place/attack 对弹药的强制冷却。反射软耦合，缺 CC 时 mixin 不启用。
 */
public final class TurtleLaunchGuard {

    public static final int CD_TICKS = 200;
    public static final String CD_KEY = "radar_turtle_cd";

    private TurtleLaunchGuard() {}

    public static void atHead(Object turtle, CallbackInfoReturnable<?> cir) {
        if (turtle == null || cir == null) return;
        try {
            Level level = (Level) turtle.getClass().getMethod("getLevel").invoke(turtle);
            BlockPos pos = (BlockPos) turtle.getClass().getMethod("getPosition").invoke(turtle);
            if (level == null || pos == null || level.isClientSide) return;
            if (!holdingMunition(turtle)) return;
            BlockEntity be = level.getBlockEntity(pos);
            if (be == null) return;
            long until = be.getPersistentData().getLong(CD_KEY);
            if (level.getGameTime() < until) {
                Object fail = failure("radaraddon: turtle cooldown");
                if (fail != null) {
                    @SuppressWarnings("unchecked")
                    CallbackInfoReturnable<Object> typed = (CallbackInfoReturnable<Object>) cir;
                    typed.setReturnValue(fail);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static void atReturn(Object turtle, CallbackInfoReturnable<?> cir) {
        if (turtle == null || cir == null) return;
        try {
            Object result = cir.getReturnValue();
            if (result == null) return;
            Method ok = result.getClass().getMethod("isSuccess");
            if (!Boolean.TRUE.equals(ok.invoke(result))) return;
            if (!holdingMunition(turtle)) return;
            Level level = (Level) turtle.getClass().getMethod("getLevel").invoke(turtle);
            BlockPos pos = (BlockPos) turtle.getClass().getMethod("getPosition").invoke(turtle);
            if (level == null || pos == null || level.isClientSide) return;
            BlockEntity be = level.getBlockEntity(pos);
            if (be == null) return;
            CompoundTag data = be.getPersistentData();
            data.putLong(CD_KEY, level.getGameTime() + CD_TICKS);
            be.setChanged();
        } catch (Throwable ignored) {
        }
    }

    private static boolean holdingMunition(Object turtle) {
        try {
            int slot = (Integer) turtle.getClass().getMethod("getSelectedSlot").invoke(turtle);
            Object inv = turtle.getClass().getMethod("getInventory").invoke(turtle);
            ItemStack stack = (ItemStack) inv.getClass().getMethod("getItem", int.class).invoke(inv, slot);
            if (stack == null || stack.isEmpty()) return false;
            var key = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (key == null) return false;
            if ("radaraddon".equals(key.getNamespace())) return true;
            String p = key.getPath();
            return p.contains("missile") || p.contains("bomb") || p.contains("jdam") || p.contains("torpedo");
        } catch (Throwable t) {
            return false;
        }
    }

    private static Object failure(String msg) {
        try {
            Class<?> c = Class.forName("dan200.computercraft.api.turtle.TurtleCommandResult");
            return c.getMethod("failure", String.class).invoke(null, msg);
        } catch (Throwable t) {
            return null;
        }
    }
}
