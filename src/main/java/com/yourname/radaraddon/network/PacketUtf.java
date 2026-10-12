package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;

/** 短字符串。长度字节对不上时不要读，否则会把人踢下线。 */
public final class PacketUtf {
    private PacketUtf() {}

    public static boolean fits(FriendlyByteBuf buf, int maxChars) {
        if (buf == null || maxChars < 1) return false;
        int avail = buf.readableBytes();
        if (avail < 1) return false;
        int mark = buf.getByte(buf.readerIndex()) & 0xFF;
        if ((mark & 0x80) != 0) return false;
        return mark <= maxChars && avail >= 1 + mark;
    }
}
