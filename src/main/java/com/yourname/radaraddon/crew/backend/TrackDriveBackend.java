package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.crew.CrewDrive;
import com.yourname.radaraddon.crew.CrewDriveBackend;
import com.yourname.radaraddon.crew.CrewDriveIntent;
import com.yourname.radaraddon.crew.CrewDriveRules;
import com.yourname.radaraddon.vehicle.wheel.GroundDriveOverride;
import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * CREW-P2 (card 3.1, TK-018 4b / 8 / 9): the crew driver's power back end for our tracks and CT-1 tyres - the only crew class
 * that touches track / ground-AI types. Speed and turn limits from the identified ground models ({@link GroundModel#T72} for
 * tracks, {@link GroundModel#IFV_W} for tyre-only vehicles, as the AI core picks them); writes {@link GroundDriveOverride} every
 * tick as a MANUAL override (no AI_DRIVE: the RB-1 reverse brake applies as on any player vehicle). Never applies forces itself.
 * Installs itself at common setup. Server thread. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TrackDriveBackend implements CrewDriveBackend {
    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent e) {
        e.enqueueWork(() -> CrewDrive.setBackend(new TrackDriveBackend()));
    }

    @Override
    public boolean aiCore(ServerLevel level, Object ship) {
        return GroundPilots.pilot(VsPhysics.shipId(ship)) != null;
    }

    @Override
    public boolean drive(ServerLevel level, Object ship, Direction forward, CrewDriveIntent in, long tick) {
        VsWheelInducer ind = VsPhysics.wheelControllerIfPresent(ship);
        WheelBodyState b = ind == null ? null : ind.lastState();
        if (b == null) return false;                                 // no wheels / tracks on it, or physics not stepped yet
        WheelVec fwd = new WheelVec(forward.getStepX(), 0, forward.getStepZ());
        GroundDriveOverride o;
        if (ind.tiresOnly()) {
            GroundModel m = GroundModel.IFV_W;
            double[] c = CrewDriveRules.car(in, m.maxSpeed(), m.maxReverse(), m.wheelbase, m.effTrack, m.steerMax);
            o = GroundDriveOverride.driveCar(c[0], c[1], c[2], c[3], fwd, b.comShip(), tick);
        } else {
            GroundModel m = GroundModel.T72;
            double vRev = m.maxSpeed(2);                                // reverse in the low gears
            double v = CrewDriveRules.speed(in.throttle(), m.maxSpeed(), vRev);
            // full steering: the model's turn rate at this speed × half the effective track; on the spot capped at first gear
            double side = Math.min(m.maxSpeed(1), m.pivotRate(v) * m.effTrack / 2);
            double[] t = CrewDriveRules.tracks(in, m.maxSpeed(), vRev, side);
            o = GroundDriveOverride.drive(t[0], t[1], t[2], fwd, b.comShip(), tick);
        }
        ind.setGroundDrive(o.manual());
        if (in.brake() < 1 && (Math.abs(o.left()) > 0.05 || Math.abs(o.right()) > 0.05)) VsPhysics.wake(ship);
        return true;
    }

    @Override
    public void park(ServerLevel level, Object ship, Direction forward, long tick) {
        VsPhysics.groundDrive(ship, GroundDriveOverride.park(new WheelVec(forward.getStepX(), 0, forward.getStepZ()), tick));
    }
}
