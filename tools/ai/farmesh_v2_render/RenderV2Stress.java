package com.yourname.radaraddon.dhground.client;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.world.phys.Vec3;

/** Synchronous ingress bounds and actual multi-LOD meshes for a two kilometre, layered/cave-heavy known scene. */
public final class RenderV2Stress {
    static long checksum;
    static DhGroundObjectChunk complex(int cx,int cz,int spans,long revision){
        int n=256*spans;int[] offsets=new int[257],colors=new int[n];short[] bottom=new short[n],top=new short[n];byte[] kinds=new byte[n];
        for(int col=0;col<256;col++){offsets[col]=col*spans;int shift=(col/128+col%16/8+cx+cz)&3;
            for(int j=0;j<spans;j++){int i=col*spans+j;bottom[i]=(short)(-64+j*5+j/8+shift);top[i]=(short)(bottom[i]+5);kinds[i]=1;
                colors[i]=0x42642b+((cx*79+cz*137+col/128*911+col%16/8*43+j*131)&0x1f1f1f);}}
        offsets[256]=n;return new DhGroundObjectChunk(cx,cz,-64,320,revision,offsets,bottom,top,colors,kinds);
    }
    static Object read(String name)throws Exception{Field f=DhGroundObjectCoarse.class.getDeclaredField(name);f.setAccessible(true);return f.get(null);}
    static void metric(String label,long[] times){Arrays.sort(times);System.out.printf(Locale.ROOT,"%s n=%d p50=%.4fms p95=%.4fms p99=%.4fms max=%.4fms%n",label,times.length,times[times.length/2]/1e6,times[(int)(times.length*.95)]/1e6,times[(int)(times.length*.99)]/1e6,times[times.length-1]/1e6);}
    static void require(boolean pass,String detail){if(!pass)throw new AssertionError(detail);}
    public static void main(String[]args)throws Exception{
        DhGroundObjectChunk worst=complex(0,0,32,1);require(worst.size()==8192,"fixture uses the actual new cap");
        for(int i=0;i<1000;i++)checksum+=new DhGroundObjectCoarseChunk(worst,true,i%2==0).bytes;
        long[] reduce=new long[4000];for(int i=0;i<reduce.length;i++){long at=System.nanoTime();DhGroundObjectCoarseChunk c=new DhGroundObjectCoarseChunk(worst,true,i%2==0);reduce[i]=System.nanoTime()-at;checksum+=c.bytes;}
        metric("8192-span synchronous reduction (alternating expanded/compact)",reduce);
        long[] ingress=new long[2000];for(int i=0;i<ingress.length;i++){DhGroundObjectChunk c=complex(i%64-32,i/64-16,32,1);long at=System.nanoTime();DhGroundObjectCoarse.accept(c,true,Vec3.ZERO);ingress[i]=System.nanoTime()-at;}
        metric("8192-span full coarse ingress including shadow queue",ingress);DhGroundObjectCoarse.clear();DhGroundObjectShadows.clear();
        long start=System.nanoTime();Set<Long> pages=new HashSet<>();int expected=0;int rejected=0;
        for(int x=-128;x<128;x++)for(int z=-128;z<128;z++)if(Math.hypot(x*16+8,z*16+8)<=2048){
            if(!DhGroundObjectCoarse.accept(complex(x,z,32,1),true,Vec3.ZERO))rejected++;
            expected++;pages.add(DhGroundObjectChunk.key(Math.floorDiv(x,16),Math.floorDiv(z,16)));}
        @SuppressWarnings("unchecked") Map<Long,DhGroundObjectCoarseChunk> cache=(Map<Long,DhGroundObjectCoarseChunk>)read("CACHE");
        require(rejected==0&&cache.size()==expected,"complex 2km source must retain every known chunk; actual "+cache.size()+"/"+expected+" reject="+rejected);
        Method members=DhGroundObjectCoarse.class.getDeclaredMethod("members",long.class);members.setAccessible(true);
        Method desired=DhGroundObjectCoarse.class.getDeclaredMethod("step",long.class,int.class);desired.setAccessible(true);
        Method quotaMethod=DhGroundObjectCoarse.class.getDeclaredMethod("pageQuota");quotaMethod.setAccessible(true);long quota=(Long)quotaMethod.invoke(null);
        long bytes=0;int known=0;Map<Integer,Integer> levels=new TreeMap<>();
        for(long key:pages){DhGroundObjectCoarseChunk[] chunks=(DhGroundObjectCoarseChunk[])members.invoke(null,key);int step=(Integer)desired.invoke(null,key,8);
            for(DhGroundObjectCoarseChunk c:chunks)if(c!=null&&c.compact)step=Math.max(step,16);
            DhGroundObjectBuilt built=null;
            for(;step<=256;step*=2){try{built=DhGroundObjectMeshBuild.coarse(1,key,1,chunks,()->false,Map.of(),step);}catch(IllegalArgumentException over){if(step==256)throw over;continue;}
                if(built.bytes<=quota||step==256)break;built.release();built=null;}
            require(built!=null,"adaptive page produces a complete result");known+=built.chunks.length;bytes+=built.bytes;levels.merge(step,1,Integer::sum);built.release();}
        long cpu=(Long)read("cpuBytes");long compact=cache.values().stream().filter(c->c.compact).count();
        require(known==expected,"adaptive GPU membership cannot silently drop a chunk");require(bytes<DhGroundObjectCoarse.MAX_GPU_BYTES,"complex radius must fit coarse GPU budget");
        System.out.printf(Locale.ROOT,"2km all-8192-span layered/cave fixture: %d chunks / %d pages; compact=%d; CPU=%.2f MiB mesh=%.2f MiB; quota=%d bytes; levels=%s; elapsed=%.2fs%n",known,pages.size(),compact,cpu/1048576.0,bytes/1048576.0,quota,levels,(System.nanoTime()-start)/1e9);
        // One near complex parent can exceed the ordinary page quota without a 32->16->32 dependency loop.
        DhGroundObjectCoarseChunk[] near=new DhGroundObjectCoarseChunk[256];for(int x=0;x<16;x++)for(int z=0;z<16;z++)near[x*16+z]=new DhGroundObjectCoarseChunk(complex(x,z,32,1),true);
        DhGroundObjectBuilt parent=DhGroundObjectMeshBuild.coarse(1,0,1,near,()->false,Map.of(),16);
        require(parent.bytes>quota&&parent.bytes+500000<DhGroundObjectCoarse.MAX_GPU_BYTES,"fine parent has bounded reserved room beyond ordinary per-page quota");
        DhGroundObjectChunk[] nearFine=new DhGroundObjectChunk[16];for(int x=0;x<4;x++)for(int z=0;z<4;z++)nearFine[x*4+z]=complex(x,z,32,1);
        DhGroundObjectBuilt fine=DhGroundObjectMeshBuild.build(1,0,1,nearFine,()->false);
        require(fine.bytes<DhGroundObjectClient.MAX_GPU_BYTES,"near complex fine geometry remains buildable");
        System.out.printf(Locale.ROOT,"One near complex parent + 223 ordinary far pages: parent16=%.2f MiB (%d parts), fine=%.2f MiB; ordinary page quota bypassed for pending fine%n",parent.bytes/1048576.0,parent.parts.size(),fine.bytes/1048576.0);
        parent.release();fine.release();DhGroundObjectCoarse.clear();DhGroundObjectShadows.clear();
        System.out.println("RenderV2Stress PASS; controlled CPU timing and exact mesh sizes, not a Minecraft FPS result; checksum="+checksum);
    }
}
