/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets;

import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

public class BlockBoundClientPacket
extends BlockBoundPacket {
    private BlockBoundClientPacket(BlockPos boundPos, RegisteredPacketType type, List<Double> doubles, List<Long> longs, List<String> utf8s, List<Boolean> booleans) {
        super(boundPos, type, doubles, longs, utf8s, booleans);
    }

    public BlockBoundClientPacket(FriendlyByteBuf buf) {
        super(buf);
    }

    @Override
    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            LocalPlayer player = Minecraft.m_91087_().f_91074_;
            Level world = player.m_9236_();
            if (world == null || !world.m_46749_(this.getBoundPos())) {
                return;
            }
            BlockEntity patt1373$temp = world.getExistingBlockEntity(this.getBoundPos());
            if (patt1373$temp instanceof IPacketHandler) {
                IPacketHandler handler = (IPacketHandler)patt1373$temp;
                handler.handleClient(context, this);
            }
        });
        return true;
    }

    public static class builder {
        private final BlockPos boundPos;
        private final RegisteredPacketType type;
        private List<Double> doubles = new ArrayList<Double>();
        private List<Long> longs = new ArrayList<Long>();
        private List<String> utf8s = new ArrayList<String>();
        private List<Boolean> booleans = new ArrayList<Boolean>();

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

        public BlockBoundClientPacket build() {
            return new BlockBoundClientPacket(this.boundPos, this.type, this.doubles, this.longs, this.utf8s, this.booleans);
        }
    }
}

