package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.AamLaunchDirPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.multiplayer.ClientLevel;

/** Start on this frame's displayed pylon. Advance only the motion relative to the hull for the first two ticks. */
final class ClientRackDeparture {
    private final AamLaunchDirPacket shot;
    private final long received;
    int movementPackets;

    ClientRackDeparture(AamLaunchDirPacket shot, long received) {
        this.shot = shot;
        this.received = received;
    }

    boolean sample(ClientLevel level, float partial, long now, MunitionTrack track, double[] out) {
        double age = RackDropVisual.clientTick() - received + partial;
        if (age < 0 || age > 2 || movementPackets > 2) return false;
        var ship = VS2ReflectionHelper.getShipById(level, shot.shipId);
        var local = shot.shipLocal;
        var at = VS2ReflectionHelper.shipyardPosToWorld(ship, local.x, local.y, local.z);
        if (at == null) return false;
        var relative = shot.relativeVelocity;
        double lead = Math.max(0, Math.min(MunitionTrack.LEAD_MAX, (now - track.at) / track.period));
        out[0] = at.x + relative.x * age;
        out[1] = at.y + relative.y * age;
        out[2] = at.z + relative.z * age;
        track.align(track.sx + track.vx * lead, track.sy + track.vy * lead, track.sz + track.vz * lead,
                out[0], out[1], out[2], now);
        return true;
    }
}
