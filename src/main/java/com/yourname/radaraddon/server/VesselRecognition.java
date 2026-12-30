package com.yourname.radaraddon.server;

import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.ai.ground.guards.N1000BatterySensor;
import com.yourname.radaraddon.vessel.VesselKind;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.valkyrienskies.core.api.ships.Ship;

/** Equipment comes from the existing yard scan. Contact probes use only resident world columns. */
final class VesselRecognition {
    private boolean flight,rotor,wing,drive,marine,chassis,mount;
    private int gear,heading=-1,priority;
    private final BlockPos.MutableBlockPos probe=new BlockPos.MutableBlockPos();

    void observe(String name,BlockState state,boolean root,int exhaust) {
        boolean pilot=name.equals("seatblock") || name.equals("bvr_air_brain") || name.equals("bvr_fighter_brain");
        boolean helm=name.equals("ship_ai_core") || name.equals("naval_navigator") || name.equals("ship_helm");
        boolean driver=name.equals("ground_ai_core") || name.equals("tank_command_seat");
        flight|=pilot;
        marine|=helm || name.equals("naval_core") || name.equals("engine_telegraph") || name.equals("ship_propeller");
        chassis|=driver;
        rotor|=name.contains("heli_rotor") || name.equals("helirotor") || name.equals("tail_rotor") || name.equals("heli_ai_core")
                || name.equals("helicopter_core");
        wing|=name.equals("wing") || name.startsWith("wing_") || name.endsWith("_wing") || name.contains("flap_bearing");
        drive|=exhaust!=0 || name.contains("propeller") || name.contains("jet_engine");
        mount|=name.startsWith("tank_cannon_") || name.endsWith("cannon_mount") || name.equals("turret_base");
        if (name.startsWith("track_light") || name.startsWith("track_heavy") || name.equals("standard_wheel")
                || name.equals("drive_wheel") || name.equals("suspension_wheel")) gear++;
        int rank=driver || helm ? 3 : pilot ? 2 : exhaust!=0 ? 1 : 0;
        if (!root || rank<=priority) return;
        Direction facing=state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? state.getValue(BlockStateProperties.HORIZONTAL_FACING)
                : state.hasProperty(BlockStateProperties.FACING) ? state.getValue(BlockStateProperties.FACING) : null;
        if (facing!=null && facing.getAxis().isHorizontal()) {
            priority=rank;
            heading=(facing.get2DDataValue()+2)&3;
        }
    }

    int classify(ServerLevel level,Ship ship) {
        var box=VsPhysics.worldBounds(ship);
        var local=ship.getShipAABB();
        if (box==null || local==null) return 0;
        var scale=ship.getTransform().getShipToWorldScaling();
        double x=(local.maxX()-local.minX()+1)*scale.x(),z=(local.maxZ()-local.minZ()+1)*scale.z();
        int nose=heading>=0?heading:x>z?1:0;
        double length=(nose&1)==0?z:x,beam=(nose&1)==0?x:z;
        if (!flight && !rotor && !marine && !chassis && !mount && gear<2 && !wing && length<12) return 0;
        double clearance=Double.NaN;
        boolean water=false;
        int bottom=(int)Math.floor(box.minY);
        var center=box.getCenter();
        for(int i=0;i<5;i++) {
            int px=(int)Math.floor(center.x+(i==1?.32:i==2?-.32:0)*box.getXsize());
            int pz=(int)Math.floor(center.z+(i==3?.32:i==4?-.32:0)*box.getZsize());
            var chunk=level.getChunkSource().getChunkNow(px>>4,pz>>4);
            if (chunk==null) continue;
            if (Double.isNaN(clearance)) clearance=5;
            for (int y=Math.max(level.getMinBuildHeight(),bottom-4);
                    y<=Math.min(level.getMaxBuildHeight()-1,Math.min(bottom+5,(int)Math.floor(box.maxY)));y++) {
                probe.set(px,y,pz);
                var state=chunk.getBlockState(probe);
                if (y>=bottom-1 && state.getFluidState().is(FluidTags.WATER)) water=true;
                if (y<=bottom && state.isFaceSturdy(chunk,probe,Direction.UP))
                    clearance=Math.min(clearance,Math.max(0,box.minY-y-1));
            }
        }
        VesselKind kind=VesselKind.identify(flight,rotor,wing,drive,marine,chassis,gear,mount,
                length,beam,water,clearance,ship.getVelocity().length());
        boolean dim=kind==VesselKind.GROUND_ARMOR && (GroundGuardCombat.engaged(level,ship.getId())
                || N1000BatterySensor.recentlyFired(level,ship.getId()));
        return kind.signal(nose,dim);
    }
}
