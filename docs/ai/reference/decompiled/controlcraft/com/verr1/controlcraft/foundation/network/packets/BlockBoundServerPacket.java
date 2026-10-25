/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets;

import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

public class BlockBoundServerPacket
extends BlockBoundPacket {
    private BlockBoundServerPacket(BlockPos boundPos, RegisteredPacketType type, List<Double> doubles, List<Long> longs, List<String> utf8s, List<Boolean> booleans) {
        super(boundPos, type, doubles, longs, utf8s, booleans);
    }

    public BlockBoundServerPacket(FriendlyByteBuf buf) {
        super(buf);
    }

    @Override
    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            BlockEntity be = context.getSender().m_9236_().m_7702_(this.getBoundPos());
            if (be instanceof IPacketHandler) {
                IPacketHandler handler = (IPacketHandler)be;
                handler.handleServer(context, this);
            }
        });
        return true;
    }

    public static class builder {
        private final BlockPos boundPos;
        private final RegisteredPacketType type;
        private final List<Double> doubles = new ArrayList<Double>();
        private final List<Long> longs = new ArrayList<Long>();
        private final List<String> utf8s = new ArrayList<String>();
        private final List<Boolean> booleans = new ArrayList<Boolean>();

        public builder(BlockPos pos, RegisteredPacketType type) {
            this.boundPos = pos;
            this.type = type;
        }

        public builder withDouble(double d) {
            this.doubles.add(d);
            return this;
        }

        public builder withLong(long l) {
            this.longs.add(l);
            return this;
        }

        public builder withUtf8(String s) {
            this.utf8s.add(s);
            return this;
        }

        public builder withBoolean(boolean b) {
            this.booleans.add(b);
            return this;
        }

        public BlockBoundServerPacket build() {
            return new BlockBoundServerPacket(this.boundPos, this.type, this.doubles, this.longs, this.utf8s, this.booleans);
        }
    }
}

