/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.server.level.ServerLevel
 *  org.jetbrains.annotations.Nullable
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 */
package com.verr1.controlcraft.content.blocks.loader;

import com.verr1.controlcraft.ControlCraftServer;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public record WorldChunkPos(String dimensionID, long chunkPosLong) {
    @Override
    public boolean equals(Object o) {
        if (o instanceof WorldChunkPos) {
            WorldChunkPos other = (WorldChunkPos)o;
            return this.dimensionID.equals(other.dimensionID) && this.chunkPosLong == other.chunkPosLong;
        }
        return false;
    }

    @Nullable
    public ServerLevel serverLevel() {
        return Optional.ofNullable(ControlCraftServer.INSTANCE).map(s -> s.m_129880_(VSGameUtilsKt.getResourceKey((String)this.dimensionID))).orElse(null);
    }

    @Override
    public int hashCode() {
        return Long.hashCode(this.chunkPosLong) ^ this.dimensionID.hashCode();
    }
}

