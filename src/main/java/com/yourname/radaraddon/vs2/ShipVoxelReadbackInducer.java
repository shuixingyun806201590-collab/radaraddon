package com.yourname.radaraddon.vs2;

import java.util.concurrent.atomic.AtomicReference;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;
import org.valkyrienskies.physics_api.PhysicsBodyReference;
import org.valkyrienskies.physics_api.VoxelShapeReference;
import org.valkyrienskies.physics_api_krunch.voxel.KrunchVoxelChunk16;

/** Opt-in readiness diagnostic, idle unless explicitly requested. Never wakes or loads a ship. */
public final class ShipVoxelReadbackInducer implements ShipForcesInducer {
    private final AtomicReference<ShipVoxelReadback> pending = new AtomicReference<>();
    public ShipVoxelReadbackInducer() {}
    static ShipVoxelReadback request(Object ship, int x, int y, int z) {
        return request(ship, VsPhysics.shipId(ship), x, y, z);
    }
    static ShipVoxelReadback request(Object ship, long targetShip, int x, int y, int z) {
        ShipVoxelReadback request=new ShipVoxelReadback(targetShip,x,y,z);
        Object loaded=ship==null?null:VS2ReflectionHelper.asLoadedServerShip(ship);
        if (!(loaded instanceof LoadedServerShip s)) { request.result="ship-not-loaded"; return request; }
        // VS 2.3 Aq skips both force callbacks for static bodies. An absent callback is not absent voxel data.
        if (s.isStatic()) { request.result="static-ship-callback-not-supported"; return request; }
        try {
            ShipVoxelReadbackInducer reader=s.getAttachment(ShipVoxelReadbackInducer.class);
            if(reader==null){reader=new ShipVoxelReadbackInducer();s.setAttachment(ShipVoxelReadbackInducer.class,reader);}
            ShipVoxelReadback old=reader.pending.get();
            if(old!=null && System.nanoTime()>old.deadline)reader.pending.compareAndSet(old,null);
            if(!reader.pending.compareAndSet(null,request))request.result="busy";
        } catch(RuntimeException failure){request.result="attachment-error:"+failure.getClass().getSimpleName();}
        return request;
    }
    @Override public void applyForces(PhysShip ship) { }
    @Override public void applyForcesAndLookupPhysShips(PhysShip driver, kotlin.jvm.functions.Function1<? super Long, ? extends PhysShip> lookup) {
        ShipVoxelReadback request=pending.getAndSet(null);
        if(request==null)return;
        if(System.nanoTime()>request.deadline){request.result="expired";return;}
        try {
            PhysShip ship=driver.getId()==request.targetShip?driver:lookup.invoke(request.targetShip);
            if(ship==null){request.result="target-absent-in-physics-world";return;}
            var method=ship.getClass().getMethod("getRigidBodyReference");
            var body=(PhysicsBodyReference<?>)method.invoke(ship);
            if(!(body.getCollisionShape() instanceof VoxelShapeReference shape)){request.result="not-voxel-shape";return;}
            int x=request.x>>4,y=request.y>>4,z=request.z>>4;
            if(!shape.voxel16ChunkExists(x,y,z)){request.result="physics-section-absent";return;}
            try(var copy=shape.copyVoxel16Chunk(x,y,z)) {
                if(!(copy instanceof KrunchVoxelChunk16 voxel)){request.result="unsupported-voxel-backend";return;}
                request.result="physics-section-present solidId="+voxel.getLod1SolidBlockStateId(request.x&15,request.y&15,request.z&15);
            }
        } catch(Exception failure){request.result="physics-read-error:"+failure.getClass().getSimpleName();}
    }
}
