package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.crew.CrewDrive;
import com.yourname.radaraddon.crew.CrewDriveBackend;
import com.yourname.radaraddon.crew.CrewDriveIntent;
import com.yourname.radaraddon.vehicle.wheel.GroundDriveOverride;
import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelKind;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * CREW-P2 (card 3.1, TK-018 4b / 8 / 9): the crew driver's power back end for all our ground wheels - tracks (light / heavy /
 * giant), CT-1 tyres, standard wheels (user 11-17) - the only crew package that touches track / ground-AI types. What drives
 * how: {@link CrewWheelMapping} (limits from the identified models, T72 / IFV_W); writes {@link GroundDriveOverride} every
 * tick as a MANUAL override (no AI_DRIVE: the RB-1 reverse brake applies as on any player vehicle). Never applies forces itself.
 * Installs itself at common setup. Server thread. Top-level.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TrackDriveBackend implements CrewDriveBackend {
    @Override public boolean scriptController(net.minecraft.world.level.block.entity.BlockEntity be) {
        String type=be.getClass().getName();
        return type.equals("com.verr1.controlcraft.content.links.integration.LuaBlockEntity")
                || type.startsWith("dan200.computercraft.shared.computer.blocks.");
    }
    @Override public boolean isDriveUnit(net.minecraft.world.level.block.entity.BlockEntity be) {
        return be instanceof com.yourname.radaraddon.vehicle.wheel.WheelBlockEntityBase unit && !unit.kind().retractable;
    }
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
        // every drivable wheel of ours: tracks (light / heavy / giant), CT-1 tyres, standard wheels; never landing gear
        int kind = CrewWheelMapping.kindOf(ind.any(WheelKind::isTrack), ind.any(k -> k.isTire() || k == WheelKind.STANDARD));
        double vNow = com.yourname.radaraddon.ai.ground.GroundState.of(b, fwd).speed();
        GroundDriveOverride o;
        switch (kind) {
            case CrewWheelMapping.TRACKS -> {
                double[] t = CrewWheelMapping.tracks(in, GroundModel.T72, vNow);
                o = GroundDriveOverride.drive(t[0], t[1], t[2], fwd, b.comShip(), tick);
            }
            case CrewWheelMapping.CAR, CrewWheelMapping.MIXED -> {
                double[] c = kind == CrewWheelMapping.CAR ? CrewWheelMapping.car(in, GroundModel.IFV_W) : CrewWheelMapping.mixed(in, GroundModel.T72, vNow);
                o = GroundDriveOverride.driveCar(c[0], c[1], c[3], c[2], fwd, b.comShip(), tick);
            }
            default -> {
                return false;                                        // only landing gear: nothing a crew drives
            }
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
