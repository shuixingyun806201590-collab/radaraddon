package com.yourname.radaraddon.vs2;

import java.util.concurrent.ArrayBlockingQueue;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;
import org.valkyrienskies.physics_api.PhysicsBodyReference;
import org.valkyrienskies.physics_api.VoxelShapeReference;

/** Transient, opt-in attachment on a moving carrier. No game-world access on physics thread. */
public final class NativeShipRayInducer implements ShipForcesInducer {
    private final ArrayBlockingQueue<NativeShipRayRequest> queue=new ArrayBlockingQueue<>(32);
    public NativeShipRayInducer() {}
    static NativeShipRayRequest submit(Object driver,long target,double ax,double ay,double az,double bx,double by,double bz){
        var request=new NativeShipRayRequest(target,ax,ay,az,bx,by,bz);
        return submit(driver,request);
    }
    static NativeShipRayRequest submit(Object driver,NativeShipRayRequest request){
        for(double v:new double[]{request.ax,request.ay,request.az,request.bx,request.by,request.bz})if(!Double.isFinite(v)||Math.abs(v)>100_000_000){request.fail("invalid-segment");return request;}
        Object loaded=driver==null?null:VS2ReflectionHelper.asLoadedServerShip(driver);
        if(!(loaded instanceof LoadedServerShip ship)||ship.isStatic()){request.fail("no-active-driver");return request;}
        try{
            var reader=ship.getAttachment(NativeShipRayInducer.class);
            if(reader==null){reader=new NativeShipRayInducer();ship.setAttachment(NativeShipRayInducer.class,reader);}
            reader.queue.removeIf(old->{if(old.inactive()){old.fail("expired");return true;}return false;});
            if(!reader.queue.offer(request))request.fail("queue-full");
        }catch(RuntimeException failure){request.fail("attachment-error:"+failure.getClass().getSimpleName());}
        return request;
    }
    @Override public void applyForces(PhysShip ship) {}
    @Override public void applyForcesAndLookupPhysShips(PhysShip driver,kotlin.jvm.functions.Function1<? super Long,? extends PhysShip> lookup){
        long start=System.nanoTime();
        for(int count=0;count<2 && System.nanoTime()-start<2_000_000L;count++){
            var request=queue.poll();if(request==null)return;
            if(request.inactive()){request.fail("expired");continue;}
            try{
                PhysShip target=driver.getId()==request.targetShip?driver:lookup.invoke(request.targetShip);
                if(target==null){request.fail("target-absent");continue;}
                read(request,target);
            }catch(Exception failure){request.fail("read-error:"+failure.getClass().getSimpleName());}
        }
    }
    static void read(NativeShipRayRequest request, PhysShip target) {
        if (request.inactive()) { request.fail("expired"); return; }
        try {
                var body=(PhysicsBodyReference<?>)target.getClass().getMethod("getRigidBodyReference").invoke(target);
                if(!(body.getCollisionShape() instanceof VoxelShapeReference shape)){request.fail("unsupported-shape");return;}
                var frame=request.frame;
                if(frame==null){
                    var transform=target.getTransform();
                    frame=NativeShipRayFrame.capture(transform.getWorldToShip(),transform.getWorldToShip(),
                            request.ax,request.ay,request.az,request.bx,request.by,request.bz);
                }
                var hit=NativeVoxelRay.trace(shape,frame.ax(),frame.ay(),frame.az(),frame.bx(),frame.by(),frame.bz());
                if(request.inactive()){request.fail("expired");return;}
                if(!hit.complete()){request.fail("incomplete");return;}
                if(!hit.hit()){request.complete(new NativeShipRayResult("miss",hit,0,0,0));return;}
                double t=hit.fraction();
                request.complete(new NativeShipRayResult("hit",hit,request.ax+(request.bx-request.ax)*t,request.ay+(request.by-request.ay)*t,request.az+(request.bz-request.az)*t,
                        frame.ax()+(frame.bx()-frame.ax())*t,frame.ay()+(frame.by()-frame.ay())*t,frame.az()+(frame.bz()-frame.az())*t));
        } catch(Exception failure) { request.fail("read-error:"+failure.getClass().getSimpleName()); }
    }

}
