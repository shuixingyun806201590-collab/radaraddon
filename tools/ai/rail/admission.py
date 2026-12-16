"""Offline regression of production rail admission and part buffer selection. Pass the fastutil jar."""
from pathlib import Path
import os
import subprocess
import sys
import tempfile

root = Path('src/main/java/com/yourname/radaraddon')
defs = {
'com.yourname.radaraddon.RadarAddonMod': '''public class RadarAddonMod {
    public static RadarAddonMod LOGGER = new RadarAddonMod();
    public void info(String s,Object... a){}
}''',
'com.yourname.radaraddon.vs2.VS2ReflectionHelper': '''public class VS2ReflectionHelper {
    public static boolean isLiveMinecraftLevel(Object o){return true;}
}''',
'com.yourname.radaraddon.campaign.CampaignRailBlocks': '''class CampaignRailBlocks {
    static int axes(net.minecraft.world.level.block.state.BlockState state){return state.axes;}
}''',
'net.minecraft.world.ticks.TickPriority': 'public enum TickPriority { HIGH, NORMAL }',
'net.minecraft.core.BlockPos': '''public class BlockPos {
    int x,z;
    public BlockPos(int x,int z){this.x=x; this.z=z;}
    public int getX(){return x;}
    public int getY(){return 64;}
    public int getZ(){return z;}
    public long asLong(){return ((long)x << 38) | ((z & 0x3ffffffL) << 12) | 64;}
    public static class MutableBlockPos extends BlockPos {
        public MutableBlockPos(){super(0,0);}
        public BlockPos set(int x,int y,int z){this.x=x;this.z=z;return this;}
    }
}''',
'net.minecraft.world.level.block.state.BlockState': '''public class BlockState {
    public int axes=1;
    public Object getBlock(){return this;}
}''',
'net.minecraft.world.level.chunk.LevelChunk': '''import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
public class LevelChunk {
    public int x,z;
    public BlockState state;
    public LevelChunk getPos(){return this;}
    public BlockState getBlockState(BlockPos p){
        if ((p.getX()>>4)!=x || (p.getZ()>>4)!=z)throw new AssertionError();
        return state;
    }
}''',
'net.minecraft.server.level.ServerLevel': '''import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.ticks.TickPriority;
public class ServerLevel {
    public long time;
    public boolean cold;
    public final LevelChunk chunk=new LevelChunk();
    public Map<Long,List<BlockPos>> queue=new TreeMap<>();
    public ServerLevel getServer(){return this;}
    public ServerLevel getLevel(int i){return this;}
    public int dimension(){return 0;}
    public boolean isSameThread(){return true;}
    public ServerLevel getChunkSource(){return this;}
    public LevelChunk getChunkNow(int x,int z){
        if(cold && (x!=0 || z!=0))return null;
        chunk.x=x;chunk.z=z;return chunk;
    }
    public long getGameTime(){return time;}
    public void scheduleTick(BlockPos pos,Object block,int delay,TickPriority priority){
        if (delay<1 || delay>11)throw new AssertionError();
        queue.computeIfAbsent(time+delay,k->new ArrayList<>()).add(pos);
    }
}''',
'com.yourname.radaraddon.client.perf.FrameCostLog': '''public class FrameCostLog {
    public static int batches;
    public static void partBatch(){batches++;}
}''',
'net.minecraft.client.Minecraft': '''public class Minecraft {
    static Minecraft instance=new Minecraft();
    public Object source;
    public static Minecraft getInstance(){return instance;}
    public Minecraft renderBuffers(){return this;}
    public Object bufferSource(){return source;}
}'''
}
src = (root/'client/CranePartRenderer.java').read_text(encoding='utf8')
selector = src[src.index('    private static final boolean BATCH'):src.index('public CranePartRenderer(')]
defs['test.Admission'] = '''import java.util.*;
import com.yourname.radaraddon.campaign.RailTickBudget;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
public class Admission {
    interface MultiBufferSource {
        int getBuffer(int type);
        class BufferSource implements MultiBufferSource {
            public int getBuffer(int type){return type+1;}
        }
    }
    static class CranePartEntity {
        boolean name;
        List<Integer> bes=new ArrayList<>(), actors=new ArrayList<>();
        CranePartEntity getContraption(){return this;}
        boolean hasCustomName(){return name;}
        List<Integer> getSpecialRenderedBEs(){return bes;}
        List<Integer> getActors(){return actors;}
    }
    ''' + selector + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String...args){
        var a=new Admission();
        var src=new MultiBufferSource.BufferSource();
        var e=new CranePartEntity();
        net.minecraft.client.Minecraft.getInstance().source=src;
        var wrapped=a.partSource(e,src);
        check(!(wrapped instanceof MultiBufferSource.BufferSource));
        for(int i=0;i<2048;i++)check(a.partSource(e,src)==wrapped && wrapped.getBuffer(i)==i+1);
        var foreign=new MultiBufferSource.BufferSource();
        check(a.partSource(e,foreign)==foreign);
        e.bes.add(1); check(a.partSource(e,src)==src);e.bes.clear();
        e.actors.add(1);check(a.partSource(e,src)==src);e.actors.clear();
        e.name=true;check(a.partSource(e,src)==src);
        System.out.println("Part batch routing and 2048 forwarded types OK");
        ServerLevel level=new ServerLevel();
        BlockState state=new BlockState();
        level.chunk.state=state;level.cold=true;
        var edge=new BlockPos(0,0);
        check(RailTickBudget.defer(level,edge,state));
        level.time=level.queue.keySet().iterator().next();
        check(level.time>=8 && RailTickBudget.defer(level,level.queue.remove(level.time).get(0),state));
        level.cold=false;
        level.time=level.queue.keySet().iterator().next();
        check(!RailTickBudget.defer(level,level.queue.remove(level.time).get(0),state));
        RailTickBudget.completed(level);
        level.cold=true;
        long since=++level.time;
        check(RailTickBudget.defer(level,edge,state));
        while(!level.queue.isEmpty()){
            level.time=level.queue.keySet().iterator().next();
            check(level.time-since<=90);
            if(!RailTickBudget.defer(level,level.queue.remove(level.time).get(0),state)){
                check(level.time-since>=80);
                RailTickBudget.completed(level);
            }
        }
        state.axes=0;check(!RailTickBudget.defer(level,edge,state));state.axes=1;
        level.cold=false;
        level.time++;
        var start=new ArrayList<BlockPos>();
        for(int i=0;i<2048;i++)start.add(new BlockPos(i-1024,i));
        level.queue.put(level.time,start);
        Set<Long> done=new HashSet<>();
        int peak=0;
        for(int i=0;i<512&&!level.queue.isEmpty();i++,level.time++){
            int ran=0;
            var work=level.queue.remove(level.time);
            if(work==null)continue;
            for(var p:work)if(!RailTickBudget.defer(level,p,state)){
                check(done.add(p.asLong()));
                RailTickBudget.completed(level);ran++;
            }
            peak=Math.max(peak,ran);
        }
        check(level.queue.isEmpty() && done.size()==2048 && peak<=32);
        System.out.println("2048 distinct ticks drained exactly once, peak="+peak+"; cold retry and unknown shapes OK");
    }
}'''
with tempfile.TemporaryDirectory() as tmp:
    files = []
    for cls, body in defs.items():
        f = Path(tmp, cls.replace('.', '/')+'.java')
        f.parent.mkdir(parents=True, exist_ok=True)
        f.write_text('package '+cls.rsplit('.',1)[0]+';\n'+body, encoding='utf8')
        files.append(f)
    subprocess.run(['javac','-proc:none','-encoding','UTF-8','-d',tmp,'-cp',sys.argv[1],
                    root/'campaign/RailTickBudget.java', *files],check=True)
    subprocess.run(['java','-cp',tmp+os.pathsep+sys.argv[1],'test.Admission'], check=True)
