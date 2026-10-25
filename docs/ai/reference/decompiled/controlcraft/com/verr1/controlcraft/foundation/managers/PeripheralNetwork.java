/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.foundation.managers;

import com.verr1.controlcraft.content.blocks.receiver.PeripheralInterfaceBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class PeripheralNetwork {
    private final ConcurrentHashMap<WorldBlockPos, PeripheralKey> p2k = new ConcurrentHashMap();
    private final ConcurrentHashMap<PeripheralKey, WorldBlockPos> k2p = new ConcurrentHashMap();
    private final ConcurrentHashMap<WorldBlockPos, Integer> lives = new ConcurrentHashMap();
    static int TICKS_BEFORE_EXPIRED = 10;

    public void forceOnline(@NotNull PeripheralKey key, @NotNull WorldBlockPos pos) {
        if (key.equals(PeripheralKey.NULL)) {
            return;
        }
        this.offline(key);
        this.offline(pos);
        this.onlineUnchecked(key, pos);
        this.activate(pos);
    }

    private void offlineUnchecked(@NotNull PeripheralKey key, @NotNull WorldBlockPos pos) {
        this.p2k.remove(pos);
        this.k2p.remove(key);
    }

    private void onlineUnchecked(@NotNull PeripheralKey key, @NotNull WorldBlockPos pos) {
        this.p2k.put(pos, key);
        this.k2p.put(key, pos);
    }

    public void offline(@NotNull PeripheralKey key) {
        Optional.ofNullable(this.k2p.get(key)).ifPresent(pos -> this.offlineUnchecked(key, (WorldBlockPos)pos));
    }

    public void offline(@NotNull WorldBlockPos pos) {
        Optional.ofNullable(this.p2k.get(pos)).ifPresent(key -> this.offlineUnchecked((PeripheralKey)key, pos));
    }

    public void softOnline(@NotNull PeripheralKey key, @NotNull WorldBlockPos pos) {
        if (this.k2p.containsKey(key) && !this.k2p.get(key).equals(pos)) {
            return;
        }
        this.forceOnline(key, pos);
    }

    public void activate(@NotNull WorldBlockPos pos) {
        if (!this.p2k.containsKey(pos)) {
            return;
        }
        this.lives.put(pos, TICKS_BEFORE_EXPIRED);
    }

    public void tick() {
        this.lives.forEach((k, v) -> {
            if (v < 0) {
                this.offline((WorldBlockPos)k);
            }
        });
        this.lives.entrySet().removeIf(e -> (Integer)e.getValue() < 0);
        this.lives.entrySet().forEach(e -> e.setValue((Integer)e.getValue() - 1));
    }

    public boolean isRegistered(PeripheralKey key) {
        return this.k2p.containsKey(key);
    }

    public boolean isRegistered(WorldBlockPos pos) {
        return this.p2k.containsKey(pos);
    }

    public void free(PeripheralKey key) {
        if (!this.isRegistered(key)) {
            return;
        }
        WorldBlockPos pos = this.k2p.get(key);
        BlockEntityGetter.INSTANCE.getBlockEntityAt(pos.globalPos(), PeripheralInterfaceBlockEntity.class).ifPresent(p -> {
            p.setForced(false);
            p.offline();
        });
    }

    @NotNull
    public PeripheralKey valid(WorldBlockPos pos) {
        return this.p2k.getOrDefault(pos, PeripheralKey.NULL);
    }

    @Nullable
    public WorldBlockPos valid(PeripheralKey key) {
        return this.k2p.getOrDefault(key, null);
    }

    public record PeripheralKey(Long protocol, String name) {
        public static PeripheralKey NULL = new PeripheralKey(0L, "null");

        @Override
        public int hashCode() {
            return Long.hashCode(this.protocol);
        }

        public CompoundTag serialize() {
            return CompoundTagBuilder.create().withCompound("name", SerializeUtils.STRING.serialize(this.name)).withCompound("protocol", SerializeUtils.LONG.serialize(this.protocol)).build();
        }

        @NotNull
        public static PeripheralKey deserialize(@NotNull CompoundTag tag) {
            if (!tag.m_128441_("name") || !tag.m_128441_("protocol")) {
                return NULL;
            }
            String name = SerializeUtils.STRING.deserialize(tag.m_128469_("name"));
            long protocol = SerializeUtils.LONG.deserialize(tag.m_128469_("protocol"));
            return new PeripheralKey(protocol, name);
        }
    }
}

