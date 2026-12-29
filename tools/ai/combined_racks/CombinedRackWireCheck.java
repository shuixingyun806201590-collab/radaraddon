import com.yourname.radaraddon.LaserPodRackScan.Slot;
import com.yourname.radaraddon.network.*;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import java.util.List;
import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.guidance.aam.AamKind;

/** Runs only data objects and packet codecs from the compiled mod, without a game instance. */
public final class CombinedRackWireCheck {
    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        BlockPos p = new BlockPos(7, 42, -3);
        byte[] kinds = {2, 13, 16, 20, 14, 17, 72, 73, 74, 80, 81, 82, 83, 84};
        int[] families = {13, 16, 16, 20, 5};
        for (int i = 0; i < families.length; i++) {
            require(FleetRackKinds.base(80 + i) == families[i], "imported seeker family");
            require(FleetRackKinds.nameKey(80 + i) != null, "imported display identity");
        }
        require("air_medium_antiship".equals(FleetRackKinds.roundId(84)), "airborne antiship identity");
        require(!FleetRackKinds.roundId(84).equals(FleetRackKinds.roundId(60)), "no naval Harpoon substitution");
        require(FleetRackKinds.isFleetRadarKind(84) && FleetRackKinds.isAntiShip(84), "antiship targeting");
        require(FleetRackKinds.envelope(84, 299) == 2 && FleetRackKinds.envelope(84, 8000) == 0
                && FleetRackKinds.envelope(84, 8001) == 1, "airborne antiship range boundaries");
        int layouts = 0;
        for (int n = 2; n <= 4; n++) {
            for (int v = 0; v < (int)Math.pow(kinds.length, n); v++) {
                int packed = 0, digits = v;
                for (int r = 0; r < n; r++, digits /= kinds.length)
                    packed |= kinds[digits % kinds.length] << (8 * r);
                Slot slot = new Slot(p, true, 1, (byte)13, packed);
                var shots = AirbornePylonSnap.fromScan(List.of(slot));
                require(shots.size() == n, "capacity " + n);
                for (int r = 1; r <= n; r++) {
                    byte kind = slot.railKind(r);
                    var shot = shots.get(r - 1);
                    require(shot.rail == r && shot.kind == kind && shot.loaded == (kind != 2), "order");
                    for (byte request : kinds)
                        require((slot.selectedRail(r, request) != null) == (kind != 2 && kind == request), "stale or empty");
                }
                require(slot.selectedRail(0, (byte)13) == null && slot.selectedRail(n + 1, (byte)13) == null, "range");
                layouts++;
            }
        }
        var shots = AirbornePylonSnap.fromScan(List.of(new Slot(p, true, 2, (byte)13, 0x110d020d),
                new Slot(p.above(), true, 1, (byte)20)));
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (byte code : new byte[]{13, 16, 88}) {
                var single = AirbornePylonSnap.fromScan(List.of(new Slot(p, true, 1, code))).get(0);
                AirbornePylonSnap.write(buf, single);
                var copy = AirbornePylonSnap.read(buf);
                require(copy.kind == code && copy.rail == 0 && copy.loaded && copy.count == 1 && p.equals(copy.pos),
                        "IR single rack round trip " + code);
                require(copy.aamFamily() && copy.irAam() && !copy.radarAam(), "IR single family " + code);
                require(copy.aamKind() == AamKind.IR_FOX2, "IR single seeker " + code);
                require(copy.hudTag().equals(code == 13 ? "AAM-C" : code == 16 ? "AAM-C2" : "AAM-C3"),
                        "IR single HUD " + code);
            }
            for (byte code : new byte[]{20, 83, 87}) {
                var single = AirbornePylonSnap.fromScan(List.of(new Slot(p, true, 1, code))).get(0);
                AirbornePylonSnap.write(buf, single);
                var copy = AirbornePylonSnap.read(buf);
                require(copy.kind == code && copy.rail == 0 && copy.aamFamily() && copy.radarAam() && !copy.irAam(),
                        "medium single rack round trip " + code);
                AamKind expected = code == 20 ? AamKind.SARH_FOX1
                        : code == 83 ? AamKind.ARH_FOX3_MED : AamKind.ARH_FOX3_MED_2;
                require(copy.aamKind() == expected, "medium single seeker");
                require(copy.hudTag().equals(code == 20 ? "AAM-M" : code == 83 ? "RAD-A" : "RAD-D"), "medium HUD");
            }
            require(!FleetRackKinds.imported(85) && !FleetRackKinds.imported(86), "other single and quad racks");
            for (byte kind : kinds) {
                AirborneRackFirePacket.encode(new AirborneRackFirePacket(p.above(), p, 91L, 4, kind), buf);
                require(AirborneRackFirePacket.decode(buf).expectedKind == kind, "all cockpit kinds wire");
                FcrWeaponActionPacket.encode(new FcrWeaponActionPacket(p.above(), p, 1, 3, kind), buf);
                require(FcrWeaponActionPacket.decode(buf).expectedKind == kind, "all FCR kinds wire");
            }
            for (var s : shots) AirbornePylonSnap.write(buf, s);
            for (var s : shots) {
                var decoded = AirbornePylonSnap.read(buf);
                require(s.pos.equals(decoded.pos) && s.kind == decoded.kind && s.rail == decoded.rail &&
                        s.loaded == decoded.loaded && s.count == decoded.count, "snapshot wire");
            }
            var fire = new AirborneRackFirePacket(p.above(), p, 91L, 4, (byte)17);
            AirborneRackFirePacket.encode(fire, buf);
            var fired = AirborneRackFirePacket.decode(buf);
            require(fired.rackPos.equals(p) && fired.rail == 4 && fired.expectedKind == 17 && fired.seekerShipId == 91, "cockpit fire");
            var fcr = new FcrWeaponActionPacket(p.above(), p, 1, 3, (byte)13);
            FcrWeaponActionPacket.encode(fcr, buf);
            var action = FcrWeaponActionPacket.decode(buf);
            require(action.rail == 3 && action.expectedKind == 13 && action.action == 1, "FCR fire");
            var cue = new SetHudCuesPacket(p.above(), List.of(7L), true, p, 0L, 7L, 1, 2, 3);
            SetHudCuesPacket.encode(cue, buf);
            var observed = SetHudCuesPacket.decode(buf);
            require(observed.rail == 3 && observed.sessionEpoch == 2 && observed.ids.equals(List.of(7L)), "observe");
            var entry = new FcrWeaponListEntry(p, "test", true, (byte)17, (byte)100, (byte)1, (byte)1,
                    (byte)-1, (byte)-1, "test", null, 4);
            FcrWeaponListPacket.encode(new FcrWeaponListPacket(p.above(), List.of(entry)), buf);
            var decoded = FcrWeaponListPacket.decode(buf).entries.get(0);
            require(decoded.rail() == 4 && decoded.kind() == 17 && decoded.rackPos().equals(p), "FCR list");
            require(buf.readableBytes() == 0, "wire trailing bytes");
        } finally {
            buf.release();
        }
        System.out.println("PASS " + layouts + " mixed loadouts, IR 13/16/88 and radar 20/83/87 single racks, exact selections and five production codecs");
    }
}
