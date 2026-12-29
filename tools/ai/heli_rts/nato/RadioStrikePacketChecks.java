package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radionet.AirSupportCatalog;
import com.yourname.radaraddon.radionet.AirSupportClock;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

public final class RadioStrikePacketChecks {
    public static void main(String[] args) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        var pos = new BlockPos(-9, 70, 94);
        int n = 0;
        try {
            for (int h = 0; h <= 12; h++) {
                for (String match : new String[]{"", AirSupportClock.CLUSTER, AirSupportClock.JDAM}) {
                    var request = match.isEmpty() ? RadioNetOpPacket.supportStrike(pos, 42, h)
                            : RadioNetOpPacket.supportStrike(pos, 42, h, match);
                    RadioNetOpPacket.encode(request, buf);
                    var result = RadioNetOpPacket.decode(buf);
                    if (buf.isReadable() || result.op != RadioNetOpPacket.OP_SUPPORT_STRIKE
                            || result.callId != 42 || result.mission != h || !result.radio.equals(pos)
                            || !match.equals(result.phrases)) throw new AssertionError("strike codec");
                    for (int i = 0; i < AirSupportCatalog.BLUEPRINTS.size(); i++) {
                        boolean expected = match.isEmpty() || (match.equals(AirSupportClock.JDAM) ? i == 2 : i == 4);
                        if (AirSupportClock.accepts(result.phrases, AirSupportCatalog.BLUEPRINTS.get(i)) != expected)
                            throw new AssertionError("wrong loadout " + i);
                    }
                    n++;
                }
            }
            System.out.println("PASS OP_SUPPORT_STRIKE packets=" + n + " blueprint checks=" + 6 * n);
        } finally {
            buf.release();
        }
    }
}
