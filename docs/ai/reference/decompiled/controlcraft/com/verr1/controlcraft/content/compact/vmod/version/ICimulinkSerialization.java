/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.block.state.BlockState
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3d
 *  org.valkyrienskies.core.api.ships.ServerShip
 */
package com.verr1.controlcraft.content.compact.vmod.version;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import java.util.List;
import java.util.Map;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ServerShip;

public interface ICimulinkSerialization {
    public CompoundTag onCopy(@NotNull ServerLevel var1, @NotNull BlockPos var2, @NotNull BlockState var3, @Nullable BlockEntity var4, @NotNull List<? extends ServerShip> var5, @NotNull Map<Long, ? extends Vector3d> var6);

    public CompoundTag onPaste(@NotNull ServerLevel var1, @NotNull BlockPos var2, @NotNull BlockState var3, @NotNull Map<Long, Long> var4, @NotNull Map<Long, ? extends Pair<? extends Vector3d, ? extends Vector3d>> var5, @Nullable CompoundTag var6);

    public void finalize(@NotNull CimulinkBlockEntity<?> var1, @NotNull CompoundTag var2);
}

