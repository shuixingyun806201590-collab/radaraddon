/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.fml.ModList
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.compact.tweak;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.compact.tweak.ITweakedControllerComponentGetter;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

public class TweakControllerCompact {
    public static ITweakedControllerComponentGetter getter;

    @Nullable
    public static NamedComponent tweakedControllerPlant(ServerLevel level, BlockPos pos) {
        if (getter == null) {
            return null;
        }
        return getter.tweakedControllerPlant(level, pos);
    }

    public static BlockState lecternBlock() {
        if (getter == null) {
            return null;
        }
        return getter.lecternBlock();
    }

    public static boolean tweakControllerInHand(Player player) {
        if (getter == null) {
            return false;
        }
        return getter.tweakControllerInHand(player);
    }

    public static void init() {
        if (!ModList.get().isLoaded("create_tweaked_controllers")) {
            return;
        }
        try {
            Class<?> clazz = Class.forName("com.verr1.controlcraft.content.compact.tweak.impl.ITweakedControllerComponentGetterImpl");
            getter = (ITweakedControllerComponentGetter)clazz.getDeclaredConstructor(new Class[0]).newInstance(new Object[0]);
        }
        catch (Exception e) {
            ControlCraft.LOGGER.error("Failed to initialize TweakControllerCompact", (Throwable)e);
        }
    }
}

