package com.yourname.radaraddon.campaign.soldier.client;

import com.yourname.radaraddon.network.SiegeFxPacket;
import static com.yourname.radaraddon.network.SiegeFxPacket.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

public final class BattleWireCheck {
    private static int count;
    private static void require(boolean ok) { if (!ok) throw new AssertionError("case " + count); count++; }

    public static void main(String[] args) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        for (int type = 0; type <= DUST; type++) for (int flags = 0; flags < 16; flags++) {
            Vec3 a = new Vec3(-29001234.345, 175.625, 123467.15);
            Vec3 b = a.add(121.984, -4.5443, 26.734802);
            var p = new SiegeFxPacket(type, flags, a, b, flags * 137103);
            buf.clear();
            encode(p, buf);
            require(buf.readableBytes() == 42);
            var q = decode(buf);
            require(q.type() == type && q.detail() == flags && q.seed() == p.seed() && buf.readableBytes() == 0);
            require(q.from().equals(a) && q.to().distanceTo(b) < 1e-5);
            BattleEffect e = new BattleEffect(q);
            require(e.point(-1).equals(q.from()) && e.point(2).distanceTo(q.to()) < 1e-8);
            require(e.mg == (type == SHOT && (flags & MG) != 0));
            if (type == MORTAR || type == DISTANT) {
                require(e.point(.5).y > Math.max(a.y,b.y) + 21 && e.duration >= 30);
                require(e.point(.25).y > e.point(0).y && e.point(.8).y > e.point(1).y);
            } else require(e.lift == 0);
        }
        for (int i = 0; i < 6; i++) {
            buf.clear();
            encode(new SiegeFxPacket(SHOT, MG, Vec3.ZERO, Vec3.ZERO, 41), buf);
            switch (i) {
                case 0 -> buf.setByte(0, 255);
                case 1 -> buf.setByte(1, 16);
                case 2 -> buf.setFloat(26, Float.POSITIVE_INFINITY);
                case 3 -> buf.setFloat(30, Float.NaN);
                case 4 -> buf.setDouble(2, Double.MAX_VALUE);
                case 5 -> buf.setFloat(34, 257);
            }
            try { decode(buf); throw new AssertionError("invalid packet " + i); }
            catch (IllegalArgumentException expected) { count++; }
        }
        buf.release();
        System.out.println("PASS city FX 42-byte packet, malformed input and clipped arcs " + count);
    }
}
