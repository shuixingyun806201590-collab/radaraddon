import com.yourname.radaraddon.crew.CrewAmmoSelectPacket;
import com.yourname.radaraddon.crew.CrewGunStatusPacket;
import com.yourname.radaraddon.crew.CrewRadarPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

/** Run with the project's compiled runtime classpath; tests the real serializers, including signed bit 128. */
public final class CrewAmmoPacketsTest {
    public static void main(String[] args) {
        int checks = 0;
        for (int choice : new int[]{0, 1, 2, 255}) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            CrewAmmoSelectPacket.encode(new CrewAmmoSelectPacket(9876543210L, choice,12345678987654321L), buf);
            var p = CrewAmmoSelectPacket.decode(buf);
            if (p.ship() != 9876543210L || p.choice() != choice || p.weaponEpoch()!=12345678987654321L || buf.isReadable()) throw new AssertionError("selection round trip");
            buf.release(); checks++;
        }
        for(long ship:new long[]{0,1,-1,9876543210L}) {
            FriendlyByteBuf b=new FriendlyByteBuf(Unpooled.buffer());
            CrewRadarPacket.encode(new CrewRadarPacket(ship),b);
            if(CrewRadarPacket.decode(b).ship()!=ship || b.isReadable()) throw new AssertionError("radar packet");
            b.release(); checks++;
        }
        for (int controls=0;controls<128;controls++) for (int flags = 0; flags < 256; flags++) {
            for (boolean designate : new boolean[]{false, true}) {
                for (boolean enabled : new boolean[]{false, true}) {
                    FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
                    var p = new CrewGunStatusPacket(84L, (byte) 5, (byte) flags, (short) 12, (short) 7, (short) 19,
                            1, 2, 3, (byte) 0, designate, 40, 50, 60, enabled,(byte)controls,12345678987654321L);
                    CrewGunStatusPacket.encode(p, buf);
                    var q = CrewGunStatusPacket.decode(buf);
                    if (q.shipId != 84L || q.flags != (byte) flags || q.ap != 12 || q.he != 7 || q.carts != 19
                            || q.controls!=controls || q.ammoSelection != enabled || q.designated != designate || q.weaponEpoch!=12345678987654321L || buf.isReadable()
                            || designate && (q.dx != 40 || q.dy != 50 || q.dz != 60)) throw new AssertionError("status round trip " + flags);
                    buf.release(); checks++;
                }
            }
        }
        System.out.println("PASS " + checks + " production packet round trips");
    }
}
