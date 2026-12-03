"""Run the actual guard against controlled chunks; not a game TPS/weaving test."""
from pathlib import Path
import argparse, shutil, subprocess, tempfile
ROOT=Path(__file__).resolve().parents[2]
REL='src/main/java/com/yourname/radaraddon/mixin/taov/MixinTaovAvoidedStructureNoBlock.java'
S={
'org/spongepowered/asm/mixin/Mixin.java':'package org.spongepowered.asm.mixin; public @interface Mixin {String[] targets(); boolean remap() default true;}',
'org/spongepowered/asm/mixin/Unique.java':'package org.spongepowered.asm.mixin; public @interface Unique {}',
'org/spongepowered/asm/mixin/injection/At.java':'package org.spongepowered.asm.mixin.injection; public @interface At {String value();}',
'org/spongepowered/asm/mixin/injection/Inject.java':'package org.spongepowered.asm.mixin.injection; public @interface Inject {String method(); At at(); boolean cancellable(); boolean remap(); int require();}',
'org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable.java':'''package org.spongepowered.asm.mixin.injection.callback;
public class CallbackInfoReturnable<T> {public boolean cancelled; public T value; public void setReturnValue(T v){value=v;cancelled=true;}}''',
'net/minecraft/core/BlockPos.java':'package net.minecraft.core; public record BlockPos(int x,int y,int z){public int getX(){return x;} public int getZ(){return z;}}',
'net/minecraft/tags/TagKey.java':'package net.minecraft.tags; public class TagKey<T>{}',
'net/minecraft/world/level/ChunkPos.java':'''package net.minecraft.world.level; public class ChunkPos {
public final int x,z; public ChunkPos(int x,int z){this.x=x;this.z=z;} public ChunkPos(long k){x=(int)k;z=(int)(k>>>32);}
public long toLong(){return ((long)z<<32)|(x&0xffffffffL);}}''',
'net/minecraft/world/level/levelgen/structure/Structure.java':'''package net.minecraft.world.level.levelgen.structure;
import net.minecraft.tags.TagKey; public class Structure {public final TagKey<Structure> tag; public Structure(TagKey<Structure> t){tag=t;}}''',
'net/minecraft/core/Holder.java':'''package net.minecraft.core; import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.Structure;
public class Holder<T extends Structure> {T value; public Holder(T v){value=v;} public boolean is(TagKey<T> t){return value.tag==t;}}''',
'net/minecraft/core/Registry.java':'''package net.minecraft.core; import java.util.*; import net.minecraft.world.level.levelgen.structure.Structure;
public class Registry<T extends Structure> {private final List<T> all=new ArrayList<>(); public int getId(T v){if(!all.contains(v))all.add(v);return all.indexOf(v);}
public Optional<Holder<T>> getHolder(int id){return Optional.of(new Holder<>(all.get(id)));}}''',
'net/minecraft/core/RegistryAccess.java':'''package net.minecraft.core; import net.minecraft.world.level.levelgen.structure.Structure;
public class RegistryAccess {Registry<Structure> r=new Registry<>(); public Registry<Structure> registryOrThrow(Object key){return r;}}''',
'net/minecraft/core/registries/Registries.java':'package net.minecraft.core.registries; public class Registries {public static final Object STRUCTURE=new Object();}',
'net/minecraft/world/level/chunk/LevelChunk.java':'''package net.minecraft.world.level.chunk; import java.util.*; import net.minecraft.world.level.levelgen.structure.Structure;
public class LevelChunk {public final Map<Structure,Set<Long>> refs=new LinkedHashMap<>(); public Map<Structure,Set<Long>> getAllReferences(){return refs;}}''',
'net/minecraft/server/level/TicketType.java':'''package net.minecraft.server.level; import java.util.Comparator;
public class TicketType<T> {public static <T> TicketType<T> create(String n,Comparator<T> c,int t){return new TicketType<>();}}''',
'net/minecraft/server/level/ServerChunkCache.java':'''package net.minecraft.server.level; import java.util.*;
import net.minecraft.world.level.ChunkPos; import net.minecraft.world.level.chunk.LevelChunk;
public class ServerChunkCache {public final Map<Long,LevelChunk> loaded=new HashMap<>(); public final Set<Long> tickets=new HashSet<>();public int added,removed;
public LevelChunk getChunkNow(int x,int z){return loaded.get(new ChunkPos(x,z).toLong());}
public <T> void addRegionTicket(TicketType<T> t,ChunkPos p,int r,T a){added++;tickets.add(p.toLong());}
public <T> void removeRegionTicket(TicketType<T> t,ChunkPos p,int r,T a){removed++;tickets.remove(p.toLong());}}''',
'net/minecraft/server/level/ServerLevel.java':'''package net.minecraft.server.level; import net.minecraft.core.RegistryAccess;
public class ServerLevel {public long tick;public final ServerChunkCache source=new ServerChunkCache(); RegistryAccess registry=new RegistryAccess();
public ServerChunkCache getChunkSource(){return source;} public RegistryAccess registryAccess(){return registry;}public long getGameTime(){return tick;}}''',
}
HARNESS=r'''import java.lang.reflect.*;import java.util.*;
import net.minecraft.server.level.*;import net.minecraft.core.*;import net.minecraft.tags.*;import net.minecraft.world.level.*;
import net.minecraft.world.level.chunk.*;import net.minecraft.world.level.levelgen.structure.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
public class Probe {
static int checks; static Method hook;static final TagKey<Structure> TAG=new TagKey<>(),OTHER=new TagKey<>();
static void ck(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
static long key(int x,int z){return new ChunkPos(x,z).toLong();}
static LevelChunk ready(ServerLevel l,int x,int z){LevelChunk c=new LevelChunk();l.source.loaded.put(key(x,z),c);return c;}
static CallbackInfoReturnable<Boolean> call(ServerLevel l,int x,int z)throws Exception {var c=new CallbackInfoReturnable<Boolean>();hook.invoke(null,l,new BlockPos(x*16,64,z*16),TAG,c);return c;}
public static void main(String[] args)throws Exception {
Class<?> c=Class.forName("com.yourname.radaraddon.mixin.taov.MixinTaovAvoidedStructureNoBlock");
hook=c.getDeclaredMethod("radar$noBlockingLoad",ServerLevel.class,BlockPos.class,TagKey.class,CallbackInfoReturnable.class);hook.setAccessible(true);
ServerLevel refs=new ServerLevel();LevelChunk centre=ready(refs,0,0);
centre.refs.put(new Structure(TAG),new LinkedHashSet<>(List.of(key(-1,0),key(2,1))));
var r=call(refs,0,0);ck(r.cancelled&&Boolean.TRUE.equals(r.value),"loaded centre with missing protected start must not enter blocking vanilla path");
ck(refs.source.added==2,"both unresolved starts requested");ready(refs,-1,0);ready(refs,2,1);
ck(!call(refs,0,0).cancelled,"all starts ready: exact original verdict preserved");
ServerLevel unrelated=new ServerLevel();ready(unrelated,0,0).refs.put(new Structure(OTHER),Set.of(key(999,999)));
ck(!call(unrelated,0,0).cancelled&&unrelated.source.added==0,"unrelated tags never loaded or deferred");
ServerLevel empty=new ServerLevel();ready(empty,-5,-7);ck(!call(empty,-5,-7).cancelled,"negative coordinates, empty refs");
ServerLevel cold=new ServerLevel();r=call(cold,0,0);ck(r.cancelled&&r.value,"cold centre is avoided");ck(cold.source.added==1,"cold centre queued");
call(cold,0,0);ck(cold.source.added==1,"duplicate does not refresh ticket");
for(int i=1;i<100;i++){r=call(cold,i,0);ck(r.cancelled&&r.value,"budget refusal stays avoided");}ck(cold.source.added==2,"per tick at most two new chunks");
for(int t=1;t<30;t++){cold.tick=t;for(int i=0;i<20;i++)call(cold,100+t*20+i,0);}ck(cold.source.tickets.size()==32&&cold.source.added==32,"max 32 outstanding");
cold.tick=201;call(cold,9999,0);ck(cold.source.removed>=2&&cold.source.tickets.size()<=32,"expired requests release capacity");
cold.tick=-1;call(cold,-9999,0);ck(cold.source.tickets.size()==1,"clock rollback releases requests");
ServerLevel fast=new ServerLevel();for(int i=0;i<8;i++){call(fast,i,0);ready(fast,i,0);}ck(fast.source.added==2,"completion cannot bypass tick limit");
fast.tick++;call(fast,9,0);ck(fast.source.added==3,"new tick can request again");ServerLevel other=new ServerLevel();call(other,20,20);ck(other.source.added==1,"independent worlds");
ServerLevel many=new ServerLevel();LevelChunk m=ready(many,0,0);Set<Long> starts=new LinkedHashSet<>();for(int i=1;i<=40;i++)starts.add(key(i,1));
m.refs.put(new Structure(TAG),starts);r=call(many,0,0);ck(r.cancelled&&r.value&&many.source.added==2,"many references obey budget and stay unknown");
System.out.println("PASS actual guard: "+checks+" checks; no FPS/TPS claim");}}
'''
def run(source):
 with tempfile.TemporaryDirectory(prefix='taov-spawn-guard-') as tmp:
  root=Path(tmp);entries=dict(S);entries['com/yourname/radaraddon/mixin/taov/MixinTaovAvoidedStructureNoBlock.java']=source;entries['Probe.java']=HARNESS;files=[]
  for name,text in entries.items():
   dest=root/name;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_text(text,encoding='utf-8');files.append(str(dest))
  c=subprocess.run([shutil.which('javac'),'-encoding','UTF-8','-d',str(root/'out'),*files],capture_output=True,text=True)
  if c.returncode:raise RuntimeError(c.stderr)
  return subprocess.run([shutil.which('java'),'-cp',str(root/'out'),'Probe'],capture_output=True,text=True)
if __name__=='__main__':
 parser=argparse.ArgumentParser();parser.add_argument('--baseline',action='store_true');args=parser.parse_args()
 source=(ROOT/REL).read_text(encoding='utf-8')
 if args.baseline:source=subprocess.check_output(['git','show','cf9c5b88b:'+REL],cwd=ROOT).decode('utf-8')
 result=run(source)
 print(result.stdout+result.stderr,end='')
 if args.baseline:
  assert result.returncode!=0 and 'loaded centre with missing protected start' in result.stderr
  print('EXPECTED BASELINE FAILURE: unresolved protected start reaches blocking vanilla path')
 else:
  if result.returncode:raise SystemExit(result.returncode)
  for old,new,expected in [('if (missing) cir.setReturnValue(true);','if (missing) cir.setReturnValue(false);','loaded centre with missing protected start'),('if (budget[1] >= 2) return;','','per tick at most two')]:
   assert old in source
   result=run(source.replace(old,new))
   assert result.returncode!=0 and expected in result.stderr,result.stdout+result.stderr
   print('EXPECTED MUTANT FAILURE:',expected)
