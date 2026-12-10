#!/usr/bin/env python3
"""Real grass residency helper and wrapper, with actual Forge call-site verification."""
from pathlib import Path
import tempfile
import test_read_scopes
from contact_adapter_probe import java_block
from track_probe import compile_probe, run

ROOT = Path(__file__).resolve().parents[3]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
PACK = Path('C:/Users/3k9s/Desktop/mcmc/.minecraft')

FIXTURES = {
    'net/minecraft/core/BlockPos': '''package net.minecraft.core;public record BlockPos(int x,int z){public int getX(){return x;}public int getZ(){return z;}}''',
    'net/minecraft/server/level/ServerLevel': '''package net.minecraft.server.level;
import java.util.*;public class ServerLevel {
 public boolean same=true;public ServerLevel getServer(){return this;}public boolean isSameThread(){return same;}
 public final Cache cache=new Cache();public Cache getChunkSource(){return cache;}
 public static class Cache {public final Set<Long> missing=new HashSet<>();public final List<Long> reads=new ArrayList<>();public Object getChunkNow(int x,int z){long key=((long)x<<32)|(z&0xffffffffL);reads.add(key);return missing.contains(key)?null:this;}}
}''',
}

JAVA = r'''
import java.util.*;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import com.yourname.radaraddon.world.ReadyGrassArea;
public class GrassReadyProbe {
 static int checks;interface Operation<T>{T call(Object...args);}static class Hook {__WRAPPER__}
 static void check(boolean ok,String label){checks++;if(!ok)throw new AssertionError(label);}
 static long key(long x,long z){return (x<<32)|(z&0xffffffffL);}
 static Set<Long> expected(BlockPos p,int radius){Set<Long> result=new HashSet<>();for(long x=Math.floorDiv((long)p.x()-radius,16);x<=Math.floorDiv((long)p.x()+radius,16);x++)for(long z=Math.floorDiv((long)p.z()-radius,16);z<=Math.floorDiv((long)p.z()+radius,16);z++)result.add(key(x,z));return result;}
 public static void main(String[] args){
  Hook hook=new Hook();ServerLevel level=new ServerLevel();BlockPos center=new BlockPos(15,15);int[] calls={0};
  check(!hook.radaraddon$readyArea(level,center,1,a->{calls[0]++;check(a.length==3&&a[0]==level&&a[1]==center&&a[2].equals(1),"original exact arguments");return false;}),"original false retained");
  check(calls[0]==1&&level.cache.reads.isEmpty(),"original false short circuits residency checks");
  level.cache.missing.add(key(1,1));
  check(!hook.radaraddon$readyArea(level,center,1,a->{calls[0]++;return true;}),"ticket true without FULL deferred");check(calls[0]==2,"original called once for missing case");
  level.cache.missing.clear();check(hook.radaraddon$readyArea(level,center,1,a->true),"all ready retained");
  int[] coords={Integer.MIN_VALUE,Integer.MIN_VALUE+1,-33,-32,-31,-17,-16,-15,-4,-3,-1,0,1,3,4,14,15,16,17,31,32,33,Integer.MAX_VALUE-1,Integer.MAX_VALUE};
  for(int radius:new int[]{1,3})for(int x:coords)for(int z:coords){
   BlockPos p=new BlockPos(x,z);Set<Long> wanted=expected(p,radius);level.cache.reads.clear();
   check(ReadyGrassArea.ready(level,p,radius),"loaded positive");check(wanted.equals(new HashSet<>(level.cache.reads)),"all and only radius columns, signed and int boundaries");
   check(level.cache.reads.size()==wanted.size()&&wanted.size()<=4,"at most four unique nonwaiting reads");
   for(long absent:wanted){level.cache.missing.add(absent);level.cache.reads.clear();check(!ReadyGrassArea.ready(level,p,radius),"each absent FULL rejects area");check(wanted.containsAll(level.cache.reads)&&level.cache.reads.size()<=4,"missing early exit remains bounded");level.cache.missing.clear();}
  }
  level.cache.reads.clear();level.same=false;check(hook.radaraddon$readyArea(level,center,3,a->true)&&level.cache.reads.isEmpty(),"off-thread original true retained without residency access");check(!hook.radaraddon$readyArea(level,center,3,a->false),"off-thread original false retained");level.same=true;
  ServerLevel special=new ServerLevel(){};check(hook.radaraddon$readyArea(special,center,3,a->true)&&special.cache.reads.isEmpty(),"special world original true retained");check(!hook.radaraddon$readyArea(special,center,3,a->false),"special world original false retained");
  for(int radius:new int[]{Integer.MIN_VALUE,-1,0,2,4,Integer.MAX_VALUE}){level.cache.reads.clear();check(hook.radaraddon$readyArea(level,center,radius,a->true)&&level.cache.reads.isEmpty(),"unknown radius left original");}
  RuntimeException failure=new RuntimeException("original");try{hook.radaraddon$readyArea(level,center,1,a->{throw failure;});throw new AssertionError("original exception swallowed");}catch(RuntimeException ex){check(ex==failure,"original exception identity retained");}
  System.out.println("PASS "+checks+" production grass helper/wrapper checks");
 }
}
'''


def main():
    jar = PACK / 'libraries/net/minecraftforge/forge/1.20.1-47.3.32/forge-1.20.1-47.3.32-client.jar'
    output = run(['javap', '-p', '-c', '-classpath', str(jar), 'net.minecraft.world.level.block.SpreadingSnowyDirtBlock']).stdout
    target = output[output.index('public void m_213898_('):]
    call = 'Method net/minecraft/server/level/ServerLevel.isAreaLoaded:(Lnet/minecraft/core/BlockPos;I)Z'
    assert target.count(call) == 2
    assert target.rindex(call) < target.index('InterfaceMethod net/minecraft/util/RandomSource.')
    wrapper = (SRC / 'mixin/MixinGrassReadyArea.java').read_text(encoding='utf-8')
    assert 'require = 2, allow = 2' in wrapper and 'remap = false' in wrapper
    assert 'Lnet/minecraft/server/level/ServerLevel;isAreaLoaded(Lnet/minecraft/core/BlockPos;I)Z' in wrapper
    print('PASS actual Forge 47.3.32 randomTick has exactly two target calls before RNG; wrapper requires both')
    harness = JAVA.replace('__WRAPPER__', java_block(wrapper, 'private boolean radaraddon$readyArea('))
    with tempfile.TemporaryDirectory(prefix='grass-ready-review-') as td:
        for fixture in FIXTURES:
            (Path(td) / fixture).parent.mkdir(parents=True, exist_ok=True)
        classes = compile_probe(Path(td), [SRC / 'world/ReadyGrassArea.java'], {**FIXTURES, 'GrassReadyProbe': harness})
        print(run(['java', '-Xverify:all', '-cp', str(classes), 'GrassReadyProbe']).stdout.strip())
    print('NOT_RUN full Mixin weaving or gameplay. Real helper/wrapper use explicit residency fixtures; no random-tick method simulation.')


if __name__ == '__main__':
    main()
