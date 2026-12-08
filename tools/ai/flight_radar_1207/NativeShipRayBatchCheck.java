package com.yourname.radaraddon.vs2;

import java.lang.reflect.Proxy;
import java.util.*;
import org.joml.Matrix4d;
import org.joml.Vector3i;
import org.joml.primitives.AABBi;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.core.impl.collision.Lod1SolidShapeUtils;
import org.valkyrienskies.physics_api.*;
import org.valkyrienskies.physics_api.voxel.*;
import org.valkyrienskies.physics_api.voxel.updates.DenseVoxelShapeUpdate;
import org.valkyrienskies.physics_api_krunch.KrunchBootstrap;

/** Real Krunch shape through the production queue; proxy replaces only the owning ship wrapper. */
public final class NativeShipRayBatchCheck {
    static int checks;
    static void check(boolean value) { checks++; if(!value)throw new AssertionError("check "+checks); }
    static NativeShipRayRequest submit(String dim) { return NativeShipRayBatch.submit(dim,7,.5,4.5,5.5,10.5,4.5,5.5); }
    public static void main(String[] args) throws Exception {
        KrunchBootstrap.INSTANCE.loadNativeBinariesTesting("KrunchJni64");
        var f=KrunchBootstrap.INSTANCE.getKrunchFactories();
        var buf=f.getVsByteBufferFactory().createVSByteBuffer(16*1024*1024);
        var registry=f.getLod1BlockRegistryFactory().createLod1BlockRegistry(buf);
        var cube=Lod1SolidShapeUtils.INSTANCE.generateShapeFromBoxes(List.of(LodBlockBoundingBox.Companion.createFullVSBoundingBox()));
        registry.registerLod1SolidBlockState(new Lod1SolidBlockState(cube,0f,.5f,1f,1),buf);
        registry.registerLod1BlockState(1,0,1);
        var shape=f.getCollisionShapeFactory().makeVoxelShapeReference(new Vector3i(0),new Vector3i(15),new AABBi(0,0,0,15,15,15),registry);
        var chunk=f.getVoxelChunk16Factory().createEmptyVoxelChunk16(registry);
        var update=new DenseVoxelShapeUpdate(0,0,0,new int[4096]);update.setVoxel(3,4,5,1);
        chunk.queueUpdate(update);chunk.bakeChunk(buf);shape.insertChunk(0,0,0,chunk);shape.bakeVoxelShape();
        var loader=NativeShipRayBatchCheck.class.getClassLoader();
        var body=Proxy.newProxyInstance(loader,new Class[]{PhysicsBodyReference.class},(p,m,a)->{
            if(m.getName().equals("getCollisionShape"))return shape;
            throw new AssertionError("unexpected body mutation/access "+m);
        });
        var transform=Proxy.newProxyInstance(loader,new Class[]{ShipTransform.class},(p,m,a)->{
            if(m.getName().equals("getWorldToShip"))return new Matrix4d();
            throw new AssertionError("unexpected transform access "+m);
        });
        var ship=Proxy.newProxyInstance(loader,new Class[]{PhysShip.class,NativeRayTestBody.class},(p,m,a)->{
            return switch(m.getName()) {
                case "getRigidBodyReference" -> body;
                case "getTransform" -> transform;
                case "isStatic" -> true;
                case "getId" -> 7L;
                default -> throw new AssertionError("unexpected ship force/wake/access "+m);
            };
        });
        var worlds=Map.of("A",Map.of(7L,ship));
        NativeShipRayBatch.clear();
        var staticHit=submit("A");NativeShipRayBatch.drain(worlds);
        check(staticHit.result()!=null && staticHit.result().hit());
        check(Math.abs(staticHit.result().worldX()-3)<1e-9);
        // Target sweeps across a stationary world point. Looking only at its current
        // pose misses; delayed physics consumption must use the captured relative ray.
        var previous=new Matrix4d().translation(10,0,0);
        var current=new Matrix4d();
        var frame=NativeShipRayFrame.capture(previous,current,.5,4.5,5.5,.5,4.5,5.5);
        previous.translation(1000,0,0);current.translation(2000,0,0);
        check(frame.ax()==10.5 && frame.bx()==.5);
        var moving=new NativeShipRayRequest(7,.5,4.5,5.5,.5,4.5,5.5,frame);
        NativeShipRayBatch.submit("A",moving);NativeShipRayBatch.drain(worlds);
        check(moving.result()!=null && moving.result().hit());
        check(Math.abs(moving.result().worldX()-.5)<1e-9);
        check(Math.abs(moving.result().localX()-4)<1e-9 && Math.abs(moving.result().localY()-4.5)<1e-9);
        var retry=new NativeShipRayRequest(7,.5,4.5,5.5,.5,4.5,5.5,moving.frame);
        moving.cancel();NativeShipRayBatch.submit("A",retry);NativeShipRayBatch.drain(worlds);
        check(retry.result()!=null && retry.result().hit());
        var rotation=NativeShipRayFrame.capture(new Matrix4d(),new Matrix4d().rotationZ(Math.PI/2),1,0,0,1,0,0);
        check(Math.abs(rotation.ax()-1)<1e-9 && Math.abs(rotation.bx())<1e-9 && Math.abs(rotation.by()-1)<1e-9);
        var wrongDimension=submit("B");NativeShipRayBatch.drain(worlds);
        check("target-absent".equals(wrongDimension.result().status()));
        var removed=submit("A");removed.cancel();NativeShipRayBatch.drain(worlds);
        check("cancelled".equals(removed.result().status()));
        check("invalid-segment".equals(NativeShipRayBatch.submit("A",7,Double.NaN,0,0,1,0,0).result().status()));
        var requests=new ArrayList<NativeShipRayRequest>();
        for(int i=0;i<64;i++)requests.add(submit("A"));
        check("queue-full".equals(submit("A").result().status()));
        NativeShipRayBatch.drain(worlds);
        check(requests.stream().filter(r->r.result()!=null).count()<=4);
        for(int i=0;i<64 && requests.stream().anyMatch(r->r.result()==null);i++)NativeShipRayBatch.drain(worlds);
        check(requests.stream().allMatch(r->r.result()!=null&&r.result().hit()));
        var shutdown=submit("A");NativeShipRayBatch.clear();
        check("cancelled".equals(shutdown.result().status())&&!NativeShipRayBatch.available());
        shape.close();registry.close();
        System.out.println("NativeShipRayBatchCheck PASS "+checks+"; real voxel/static wrapper, dimension isolation, bounds, cancellation, no force calls");
    }
}
