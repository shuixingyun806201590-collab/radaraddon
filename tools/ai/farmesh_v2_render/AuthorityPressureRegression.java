package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.VertexBuffer;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.phys.Vec3;

/** Real bounded CPU admission, real lifecycle/geometry, existing explicit GL/model/network fixture.
 * The filler has 512 distinct, actually used material descriptors; no byte counter is injected.
 */
@SuppressWarnings("unchecked")
public final class AuthorityPressureRegression {
    private static final Class<?> C = DhGroundObjectClient.class, L = DhGroundObjectCoarse.class, R = RetirementV2Checks.class;
    private static int checks;
    private static Object fixture(String name, Class<?>[] types, Object... args) throws Exception {
        return LifecycleV2Checks.invoke(R, name, types, args);
    }
    private static <T> T get(Class<?> type, String field) throws Exception { return LifecycleV2Checks.get(type, field); }
    private static void check(boolean value, String reason) { checks++; if (!value) throw new AssertionError(reason); }
    private static void accept(DhGroundObjectChunk chunk) throws Exception {
        DhGroundObjectClient.accept("minecraft:overworld", 1, LifecycleV2Checks.token(), chunk);
    }
    private static void fine(long group) throws Exception {
        fixture("finishFine", new Class[]{DhGroundObjectBuilt.class}, fixture("buildFine", new Class[]{long.class}, group));
    }
    private static void coarse(long page) throws Exception {
        fixture("finishCoarse", new Class[]{DhGroundObjectBuilt.class}, fixture("buildCoarse", new Class[]{long.class}, page));
    }
    private static DhGroundObjectChunk filler(int x, int z) {
        int[] offsets = new int[257], colors = new int[512]; short[] bottom = new short[512], top = new short[512], materials = new short[512];
        byte[] kinds = new byte[512], lights = new byte[512*6]; String[] palette = new String[512]; byte[] tints = new byte[512];
        java.util.Arrays.fill(lights, (byte)0xf0);
        for (int col = 0; col < 256; col++) {
            offsets[col] = col * 2;
            for (int j = 0; j < 2; j++) {
                int i = col * 2 + j; bottom[i] = (short)(j == 0 ? -64 : -32); top[i] = (short)(j == 0 ? -32 : 64);
                colors[i] = 0x557733; kinds[i] = 1; materials[i] = (short)i;
                String prefix = "fixture:material_"+i+"_";
                palette[i] = prefix + "x".repeat(256-prefix.length());
            }
        }
        offsets[256] = 512;
        return new DhGroundObjectChunk(x,z,-64,320,1,offsets,bottom,top,colors,kinds,palette,tints,materials,lights);
    }
    private static DhGroundObjectChunk larger(int x, int z, long revision) {
        int[] offsets = new int[257], colors = new int[8192]; short[] bottom = new short[8192], top = new short[8192]; byte[] kinds = new byte[8192];
        for (int col=0;col<256;col++) {
            offsets[col]=col*32;
            for(int j=0;j<32;j++) {int i=col*32+j;bottom[i]=(short)(-64+j*3);top[i]=(short)(bottom[i]+1);colors[i]=0x557733;kinds[i]=1;}
        }
        offsets[256]=8192;
        return new DhGroundObjectChunk(x,z,-64,320,revision,offsets,bottom,top,colors,kinds);
    }
    private static long actualBytes() throws Exception {
        Map<Long,DhGroundObjectChunk> cache=get(C,"CACHE"); long actual=cache.values().stream().mapToLong(DhGroundObjectChunk::estimatedBytes).sum();
        check(actual == (long)get(C,"cpuBytes") && actual<=DhGroundObjectClient.MAX_CPU_BYTES, "CPU accounting exactly matches retained complete samples within budget");
        return actual;
    }
    private static void scenario(boolean priorServer, boolean uploadFails) throws Exception {
        fixture("reset",new Class[]{});
        int count=0;
        outer: for(int x=-8;x<=8;x++)for(int z=-8;z<=8;z++) {accept(filler(x,z));if(++count==229)break outer;}
        DhGroundObjectChunk old=LifecycleV2Checks.flat(64,0,priorServer?19:9000), next=larger(64,0,20);
        long key=old.key(),group=DhGroundObjectChunk.key(16,0),page=DhGroundObjectChunk.key(4,0);
        if(priorServer)accept(old);
        else check(DhGroundObjectClient.acceptImported(LifecycleV2Checks.MC.level,LifecycleV2Checks.MC.getConnection().getConnection(),old),"fixture imports original DH source9000");
        fine(group);
        Map<Long,DhGroundObjectChunk> cache=get(C,"CACHE");Map<Long,DhGroundObjectLive> live=get(C,"LIVE"),parents=get(L,"LIVE");
        DhGroundObjectLive before=live.get(group);long initialBytes=actualBytes();
        check(before!=null && cache.get(key)==old,"prior source is present in CPU and actual published fine VBO");
        check(initialBytes-old.estimatedBytes()+next.estimatedBytes()>DhGroundObjectClient.MAX_CPU_BYTES,"real retained samples leave insufficient space for larger far update");
        accept(next);
        check(DhGroundObjectCoarse.cached(64,0).revision==20 && DhGroundObjectCoarse.cached(64,0).authoritative,"new authoritative source20 accepted by real coarse cache");
        check(cache.get(key)!=next,"fine capacity rejects the larger update while all other chunks are closer");
        check(live.get(group)==before && (LifecycleV2Checks.ownership(64,0)&4)!=0 && !parents.containsKey(page),"old fine remains visible until new coarse VBO really commits");
        long afterAdmission=actualBytes();
        // Consume only actual scheduled target work. A valid empty retirement must wait, not expose a hole.
        if(((Set<Long>)get(C,"DIRTY")).contains(group))fine(group);
        check(live.get(group)==before && (LifecycleV2Checks.ownership(64,0)&4)!=0,"pre-parent retirement attempt retains original fine geometry");
        if(uploadFails)VertexBuffer.FAIL_AT=VertexBuffer.UPLOADS+1;
        coarse(page);VertexBuffer.FAIL_AT=-1;
        if(uploadFails) {
            check((Boolean)get(L,"blocked") && !parents.containsKey(page),"injected actual parent upload failed without publishing proof");
            for(int tick=0;tick<120;tick++) {LifecycleV2Checks.tick(Vec3.ZERO);for(int slot=0;slot<4;slot++)DhGroundObjectClient.uploadStep();Thread.sleep(1);}
            check(live.get(group)==before && (LifecycleV2Checks.ownership(64,0)&4)!=0,"failed parent upload never retires original fine during stationary retries");
        } else {
            DhGroundObjectLive parent=parents.get(page);
            check(parent!=null && parent.proof.replaces(before.proof,key),"new server20 GPU parent can truly replace prior source");
            long deadline=System.nanoTime()+8_000_000_000L;
            while(live.get(group)==before && System.nanoTime()<deadline) {LifecycleV2Checks.tick(Vec3.ZERO);for(int slot=0;slot<4;slot++)DhGroundObjectClient.uploadStep();Thread.sleep(1);}
            int owners=LifecycleV2Checks.ownership(64,0);DhGroundObjectLive current=live.get(group);
            boolean validFine=current!=null && current.proof.replaces(parent.proof,key);
            System.out.println("PRESSURE source="+(priorServer?"server19":"DH9000")+" initialBytes="+initialBytes+" afterAdmission="+afterAdmission+" oldFineRetained="+(current==before)+" owners="+owners+" replacementFineValid="+validFine+" dirty="+((Set<Long>)get(C,"DIRTY")).contains(group)+" waiting="+((Set<Long>)get(C,"WAITING_ROOM")).contains(group));
            check((owners&8)!=0 && ((owners&4)==0 || validFine),"stationary automatic completion must stop obsolete fine masking committed server20 without new packets");
        }
        actualBytes();
        System.out.println("PRESSURE_PASS source="+(priorServer?"server19":"DH9000")+" parentUpload="+(uploadFails?"failed-retained":"committed-replaced")+" noNewPackets=true");
        DhGroundObjectClient.forget();
    }
    public static void main(String[] args)throws Exception {
        String selected=args.length==0?"all":args[0];
        if(selected.equals("all")||selected.equals("server"))scenario(true,false);
        if(selected.equals("all")||selected.equals("dh"))scenario(false,false);
        if(selected.equals("all")||selected.equals("server-failure"))scenario(true,true);
        if(selected.equals("all")||selected.equals("dh-failure"))scenario(false,true);
        System.out.println("AuthorityPressureRegression PASS "+checks+" assertions; four source/upload cases, actual bounded retained CPU data, production geometry/lifecycle, explicit GL/model/network boundary");
    }
}
