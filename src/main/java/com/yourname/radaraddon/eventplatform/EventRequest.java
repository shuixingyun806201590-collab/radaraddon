package com.yourname.radaraddon.eventplatform;

import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** The client can only send a bounded flat form, never player or item NBT. */
record EventRequest(String op, CompoundTag args) {
    static void encode(EventRequest r,FriendlyByteBuf b) {
        b.writeUtf(r.op,32);
        b.writeVarInt(r.args.size());
        for (String key : r.args.getAllKeys()) {
            b.writeUtf(key,32);
            int kind=r.args.getTagType(key);
            b.writeByte(kind);
            switch (kind) {
                case Tag.TAG_BYTE -> b.writeBoolean(r.args.getBoolean(key));
                case Tag.TAG_INT -> b.writeInt(r.args.getInt(key));
                case Tag.TAG_LONG -> b.writeLong(r.args.getLong(key));
                case Tag.TAG_DOUBLE -> b.writeDouble(r.args.getDouble(key));
                case Tag.TAG_FLOAT -> b.writeFloat(r.args.getFloat(key));
                case Tag.TAG_STRING -> b.writeUtf(r.args.getString(key),220);
                default -> throw new IllegalArgumentException("Invalid form value");
            }
        }
    }

    static EventRequest decode(FriendlyByteBuf b) {
        if (b.readableBytes()>2048) throw new IllegalArgumentException("Oversized form");
        String op=b.readUtf(32);
        var data=new CompoundTag();
        int count=b.readVarInt();
        if (count<0 || count>16) throw new IllegalArgumentException("Invalid form size");
        for (int i=0;i<count;i++) {
            String key=b.readUtf(32);
            if (data.contains(key)) throw new IllegalArgumentException("Repeated field");
            switch (b.readByte()) {
                case Tag.TAG_BYTE -> data.putBoolean(key,b.readBoolean());
                case Tag.TAG_INT -> data.putInt(key,b.readInt());
                case Tag.TAG_LONG -> data.putLong(key,b.readLong());
                case Tag.TAG_DOUBLE -> data.putDouble(key,b.readDouble());
                case Tag.TAG_FLOAT -> data.putFloat(key,b.readFloat());
                case Tag.TAG_STRING -> data.putString(key,b.readUtf(220));
                default -> throw new IllegalArgumentException("Invalid form value");
            }
            if (data.contains(key,Tag.TAG_ANY_NUMERIC) && !Double.isFinite(data.getDouble(key)))
                throw new IllegalArgumentException("Invalid coordinate");
        }
        return new EventRequest(op,data);
    }

    static void handle(EventRequest r,Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        var player=ctx.getSender();
        if (player!=null) ctx.enqueueWork(()->EventPlatform.action(player,r.op,r.args));
        ctx.setPacketHandled(true);
    }
}
