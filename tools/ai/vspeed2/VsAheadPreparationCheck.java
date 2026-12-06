package com.yourname.radaraddon.vs2;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.valkyrienskies.core.apigame.world.chunks.*;
import org.valkyrienskies.core.impl.game.BlockTypeImpl;
import org.valkyrienskies.core.impl.shadow.Aa;
import org.valkyrienskies.core.impl.shadow.zX;
import org.valkyrienskies.physics_api.voxel.updates.DenseVoxelShapeUpdate;

public final class VsAheadPreparationCheck {
    static int checks;
    static final BlockType[] TYPES={new BlockTypeImpl(0),new BlockTypeImpl(1),new BlockTypeImpl(2),new BlockTypeImpl(3)};
    static void check(boolean ok,String message) { checks++; if(!ok) throw new AssertionError(message); }
    static VsAheadPreparation prep(VsAheadBuilderFactory factory) { return new VsAheadPreparation(factory,TYPES[0],TYPES[1],TYPES[2],TYPES[3]); }
    static VsAheadColumn column(byte[][] kinds) { return new VsAheadColumn(-19,33,-4,-4+kinds.length,kinds,false,10); }
    static int[] data(TerrainUpdate update) { return ((DenseVoxelShapeUpdate)((Aa)update).a()).getVoxelDataRaw(); }
    static int[] original(byte[] kinds,int sy) {
        var b=new zX(-19,sy,33);
        // Deliberately different iteration order from the candidate; compare the native packed output.
        for(int x=0;x<16;x++) for(int z=0;z<16;z++) for(int y=0;y<16;y++) {
            int k=kinds.length==1?kinds[0]:kinds[x+16*z+256*y];
            b.addBlock(x,y,z,k>=1 && k<=3?TYPES[k]:TYPES[0]);
        }
        return data(b.build());
    }
    public static void main(String[] args) throws Exception {
        var p=prep(zX::new); var random=new Random(742011);
        long voxels=0;
        for(int trial=0;trial<600;trial++) {
            byte[][] kinds=new byte[1+random.nextInt(16)][];
            for(int i=0;i<kinds.length;i++) {
                int form=trial<5?trial:random.nextInt(6);
                if(form==0)continue;
                kinds[i]=new byte[form<5?1:4096];
                if(form<5)kinds[i][0]=(byte)(form-1);
                else random.nextBytes(kinds[i]); // Unknown values also have to match the old air fallback.
            }
            var c=column(kinds);p.prepare(c);
            for(int i=0;i<kinds.length;i++) {
                byte[] d=kinds[i];
                if(d==null || d.length==1 && d[0]==0) {
                    check(c.prepared==null || c.prepared.updates[i]==null,"empty section remains server empty update");continue;
                }
                check(c.prepared!=null,"assembly missing");var u=c.prepared.updates[i];
                check(u.getChunkX()==-19 && u.getChunkY()==-4+i && u.getChunkZ()==33,"coordinates");
                check(Arrays.equals(original(d,-4+i),data(u)),"native voxel mismatch trial "+trial);voxels+=4096;
                int expected=Integer.MIN_VALUE;
                for(int j=0;j<4096;j++)if(d[d.length==1?0:j]!=0) expected=((-4+i)<<4)+(j>>8);
                check(c.prepared.highest[i]==expected,"highest block differs");
            }
            if(c.prepared!=null) {c.prepared.release();c.prepared.release();}
            check(p.reservedSections()==0,"reservation leaked after consumption/discard");
        }
        var failed=new VsAheadColumn(0,0,0,1,new byte[][]{{1}},true,0);p.prepare(failed);
        check(failed.prepared==null && p.reservedSections()==0,"failed raw result must not prepare");
        AtomicInteger builders=new AtomicInteger();
        var broken=prep((x,y,z)-> { if(builders.incrementAndGet()==2)throw new IllegalStateException("injected");return new zX(x,y,z); });
        var b=column(new byte[][]{{1},{2},{3}});
        try {broken.prepare(b);throw new AssertionError("failure not propagated");} catch(IllegalStateException expected) {}
        check(b.prepared==null && broken.reservedSections()==0,"partial assembly leaked/published");
        broken.prepare(column(new byte[][]{{1}}));check(builders.get()==2,"failure must disable worker path");
        var malformed=prep(zX::new);
        try {malformed.prepare(column(new byte[][]{new byte[2]}));throw new AssertionError("invalid input accepted");} catch(IllegalArgumentException expected) {}
        check(malformed.reservedSections()==0,"invalid input leaked");
        // Eight simultaneous producers fill the exact 128-section capacity without sharing native builders.
        var pool=Executors.newFixedThreadPool(8);var start=new CountDownLatch(1);var held=new ConcurrentLinkedQueue<VsAheadColumn>();
        var fs=new ArrayList<Future<?>>();
        for(int t=0;t<8;t++)fs.add(pool.submit(()->{start.await();for(int i=0;i<16;i++){var c=column(new byte[][]{{1}});p.prepare(c);if(c.prepared==null)throw new AssertionError("early capacity rejection");held.add(c);}return null;}));
        start.countDown();for(var f:fs)f.get(20,TimeUnit.SECONDS);pool.shutdown();
        check(held.size()==128 && p.reservedSections()==128,"atomic capacity");
        var over=column(new byte[][]{{1}});p.prepare(over);check(over.prepared==null,"over-capacity must fall back without waiting");
        int[] first=data(held.peek().prepared.updates[0]).clone();
        for(var c:held)c.prepared.release();
        var next=column(new byte[][]{{3}});p.prepare(next);check(Arrays.equals(first,data(held.peek().prepared.updates[0])),"published payload mutated/recycled");
        next.prepared.release();check(p.reservedSections()==0,"capacity failed to recover");
        System.out.println("PASS checks="+checks+" native_voxels_compared="+voxels+" concurrent_columns=128 queued_payload_cap_bytes="+(128*4096*4));
    }
}
