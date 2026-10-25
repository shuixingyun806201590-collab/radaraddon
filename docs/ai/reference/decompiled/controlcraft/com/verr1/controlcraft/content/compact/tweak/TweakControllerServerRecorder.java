/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.getitemfromblock.create_tweaked_controllers.item.ModItems
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.item.Item
 *  net.minecraft.world.item.ItemStack
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.compact.tweak;

import com.getitemfromblock.create_tweaked_controllers.item.ModItems;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.links.tweakerminal.TweakerminalBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class TweakControllerServerRecorder {
    public static final Map<UUID, PlayerInput> RECORDED_INPUTS = new HashMap<UUID, PlayerInput>();

    public static void receiveAxis(UUID uuid, List<Double> axisValues) {
        if (axisValues.size() != 6) {
            return;
        }
        PlayerInput input = RECORDED_INPUTS.computeIfAbsent(uuid, k -> new PlayerInput());
        for (int i = 0; i < 6; ++i) {
            input.axes[i] = axisValues.get(i);
        }
        TweakControllerServerRecorder.notifyUpdate(uuid, input);
    }

    public static void receiveButtons(UUID uuid, List<Boolean> buttonValues) {
        if (buttonValues.size() != 15) {
            return;
        }
        PlayerInput input = RECORDED_INPUTS.computeIfAbsent(uuid, k -> new PlayerInput());
        for (int i = 0; i < 15; ++i) {
            input.buttons[i] = buttonValues.get(i);
        }
        TweakControllerServerRecorder.notifyUpdate(uuid, input);
    }

    @Nullable
    public static WorldBlockPos linkOf(UUID user) {
        ServerPlayer player = ControlCraftServer.INSTANCE.m_6846_().m_11259_(user);
        if (player == null) {
            return null;
        }
        ItemStack stack = player.m_21205_();
        if (!stack.m_150930_((Item)ModItems.TWEAKED_LINKED_CONTROLLER.get())) {
            return null;
        }
        CompoundTag tag = stack.m_41784_();
        if (!tag.m_128441_("link_pos")) {
            return null;
        }
        long bp = tag.m_128454_("link_pos");
        return WorldBlockPos.of(player.m_9236_(), BlockPos.m_122022_((long)bp));
    }

    public static void notifyUpdate(UUID uuid, PlayerInput input) {
        WorldBlockPos pos = TweakControllerServerRecorder.linkOf(uuid);
        if (pos == null) {
            return;
        }
        BlockEntityGetter.INSTANCE.getBlockEntityAt(pos, TweakerminalBlockEntity.class).filter(be -> be.getUserUUID().equals(uuid)).ifPresent(be -> be.updateWith(input));
    }

    public static class PlayerInput {
        public static final PlayerInput EMPTY = new PlayerInput();
        public boolean[] buttons = new boolean[15];
        public double[] axes = new double[6];

        public double lx() {
            return this.axes[0];
        }

        public double ly() {
            return this.axes[1];
        }

        public double rx() {
            return this.axes[2];
        }

        public double ry() {
            return this.axes[3];
        }

        public double lt() {
            return this.axes[4];
        }

        public double rt() {
            return this.axes[5];
        }

        public List<Double> asAxisList() {
            return List.of(Double.valueOf(this.lx()), Double.valueOf(this.ly()), Double.valueOf(this.rx()), Double.valueOf(this.ry()), Double.valueOf(this.lt()), Double.valueOf(this.rt()));
        }
    }
}

