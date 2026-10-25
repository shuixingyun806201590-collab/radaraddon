/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets;

import com.verr1.controlcraft.foundation.network.handler.ServerGenericPacketHandler;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

public class GenericServerPacket
extends BlockBoundPacket {
    protected GenericServerPacket(BlockPos boundPos, RegisteredPacketType type, List<Double> doubles, List<Long> longs, List<String> utf8s, List<Boolean> booleans) {
        super(boundPos, type, doubles, longs, utf8s, booleans);
    }

    public GenericServerPacket(FriendlyByteBuf buf) {
        super(buf);
    }

    @Override
    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> ServerGenericPacketHandler.dispatchPacket(this, context));
        return true;
    }

    public static class builder {
        private final BlockPos boundPos;
        private final RegisteredPacketType type;
        private List<Double> doubles = new ArrayList<Double>();
        private List<Long> longs = new ArrayList<Long>();
        private List<String> utf8s = new ArrayList<String>();
        private List<Boolean> booleans = new ArrayList<Boolean>();

        public builder(RegisteredPacketType type) {
            this.boundPos = BlockPos.f_121853_;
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

        public GenericServerPacket build() {
            return new GenericServerPacket(this.boundPos, this.type, this.doubles, this.longs, this.utf8s, this.booleans);
        }
    }
}

