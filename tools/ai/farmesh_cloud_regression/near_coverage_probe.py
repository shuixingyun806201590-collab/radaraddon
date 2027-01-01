#!/usr/bin/env python3
"""Run the actual near-column sampler, atlas, and vanilla reflection boundary.

Stateful Minecraft fixtures model loaded chunks, mutable packed heightmaps,
recycled renderer slots, and the verified Embeddium public contract. They do
not replace a Forge/Mixin transformation or an in-game flight measurement.
"""
from pathlib import Path
import argparse
import hashlib
import json
import shutil
import subprocess
import tempfile

from coverage_probe import STUBS
from texture_probe import SOURCES as TEXTURE_STUBS

ROOT = Path(__file__).resolve().parents[3]
PACKAGE = "com/yourname/radaraddon/dhground/client"
SOURCES = {name: text for name, text in STUBS.items() if name.startswith("net/minecraftforge/")}
SOURCES["com/yourname/radaraddon/RadarAddonMod.java"] = STUBS["com/yourname/radaraddon/RadarAddonMod.java"]
SOURCES["net/minecraft/world/phys/Vec3.java"] = STUBS["net/minecraft/world/phys/Vec3.java"]
SOURCES["net/minecraft/client/renderer/ShaderInstance.java"] = TEXTURE_STUBS["net/minecraft/client/renderer/ShaderInstance.java"]
SOURCES.update({
    PACKAGE + "/DhGroundMesh.java": """
package com.yourname.radaraddon.dhground.client;
final class DhGroundMesh {
    static boolean fast=true;
    static boolean nearBackfill(){return fast;}
}
""",
    "com/yourname/radaraddon/dhground/DhGroundConfig.java": """
package com.yourname.radaraddon.dhground;
public final class DhGroundConfig {
    public static boolean loaded=true;
    public static boolean meshYieldLoaded(){return loaded;}
}
""",
    PACKAGE + "/DhGroundFlightRadius.java": """
package com.yourname.radaraddon.dhground.client;
final class DhGroundFlightRadius {
    static boolean off;
    static boolean suspended(){return off;}
}
""",
    "org/spongepowered/asm/mixin/Mixin.java": "package org.spongepowered.asm.mixin; public @interface Mixin {Class<?>[] value();}",
    "org/spongepowered/asm/mixin/gen/Accessor.java": "package org.spongepowered.asm.mixin.gen; public @interface Accessor {String value();}",
    "org/spongepowered/asm/mixin/gen/Invoker.java": "package org.spongepowered.asm.mixin.gen; public @interface Invoker {String value();}",
    "net/minecraft/core/BlockPos.java": r'''
package net.minecraft.core;
public class BlockPos {
    public int x,y,z;
    public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
    public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
    public boolean equals(Object other){return other instanceof BlockPos p && p.x==x && p.y==y && p.z==z;}
    public int hashCode(){return (x*31+y)*31+z;}
    public static class MutableBlockPos extends BlockPos {
        public MutableBlockPos(){super(0,0,0);}
        public MutableBlockPos set(int x,int y,int z){this.x=x;this.y=y;this.z=z;return this;}
    }
}
''',
    "net/minecraft/world/level/levelgen/Heightmap.java": r'''
package net.minecraft.world.level.levelgen;
public final class Heightmap {
    public enum Types {WORLD_SURFACE}
    public final int[] surface = new int[256];
    // 1.20.1's 384-block world uses nine bits, seven entries per packed long.
    public final long[] raw = new long[37];
    public Heightmap(int y){for(int z=0;z<16;z++)for(int x=0;x<16;x++)set(x,z,y);}
    public void set(int x,int z,int y){
        int index=z*16+x,word=index/7,shift=(index%7)*9;
        surface[index]=y; raw[word]=(raw[word]&~(511L<<shift))|((long)(y+65)&511)<<shift;
    }
    public long[] getRawData(){return raw;}
}
''',
    "net/minecraft/world/level/chunk/LevelChunk.java": r'''
package net.minecraft.world.level.chunk;
import net.minecraft.world.level.levelgen.Heightmap;
public final class LevelChunk {
    public static int heightReads;
    public int max=320;
    public boolean empty,primed=true;
    public final Heightmap heightmap;
    public LevelChunk(int y){heightmap=new Heightmap(y);}
    public boolean isEmpty(){return empty;}
    public int getMinBuildHeight(){return -64;} public int getMaxBuildHeight(){return max;}
    public boolean hasPrimedHeightmap(Heightmap.Types type){return primed;}
    public Heightmap getOrCreateHeightmapUnprimed(Heightmap.Types type){
        if(!primed)throw new AssertionError("sampler tried to create an absent heightmap");return heightmap;
    }
    public int getHeight(Heightmap.Types type,int x,int z){heightReads++;return heightmap.surface[z*16+x];}
}
''',
    "net/minecraft/client/multiplayer/ClientChunkCache.java": r'''
package net.minecraft.client.multiplayer;
import java.util.*;
import net.minecraft.world.level.chunk.LevelChunk;
public final class ClientChunkCache {
    public final Map<Long,LevelChunk> loaded=new HashMap<>();
    public static long key(int x,int z){return ((long)x<<32)^(z&0xffffffffL);}
    public int queries;
    public LevelChunk getChunkNow(int x,int z){queries++;return loaded.get(key(x,z));}
}
''',
    "net/minecraft/client/multiplayer/ClientLevel.java": r'''
package net.minecraft.client.multiplayer;
public final class ClientLevel {
    public final ClientChunkCache source=new ClientChunkCache();
    public ClientChunkCache getChunkSource(){return source;}
}
''',
    "net/minecraft/client/renderer/chunk/ChunkRenderDispatcher.java": r'''
package net.minecraft.client.renderer.chunk;
import net.minecraft.core.BlockPos;
public final class ChunkRenderDispatcher {
    public static final class CompiledChunk {public static final CompiledChunk UNCOMPILED=new CompiledChunk();}
    public static final class RenderChunk {
        public final BlockPos origin;
        public CompiledChunk compiled;
        public RenderChunk(BlockPos pos,boolean ready){origin=pos;compiled=ready?new CompiledChunk():CompiledChunk.UNCOMPILED;}
        public BlockPos getOrigin(){return origin;} public CompiledChunk getCompiledChunk(){return compiled;}
    }
}
''',
    "net/minecraft/client/renderer/ViewArea.java": r'''
package net.minecraft.client.renderer;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher.RenderChunk;
public class ViewArea {
    public static final class Injected extends ViewArea {}
    public final Map<String,RenderChunk> slots=new HashMap<>();
    public static int lookups;
    public static String key(int x,int y,int z){return x+","+y+","+z;}
    public RenderChunk getRenderChunkAt(BlockPos pos){
        lookups++;return slots.get(key(pos.getX()>>4,pos.getY()>>4,pos.getZ()>>4));
    }
}
''',
    "net/minecraft/client/renderer/LevelRenderer.java": r'''
package net.minecraft.client.renderer;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher.CompiledChunk;
public class LevelRenderer {
    public static final class Injected extends LevelRenderer {}
    public ViewArea viewArea=new ViewArea.Injected();
    public boolean isChunkCompiled(BlockPos pos){
        var section=viewArea.getRenderChunkAt(pos);
        return section!=null && section.getCompiledChunk()!=CompiledChunk.UNCOMPILED;
    }
}
''',
    "net/minecraft/client/Minecraft.java": r'''
package net.minecraft.client;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
public final class Minecraft {
    private static final Minecraft INSTANCE=new Minecraft();
    public static Minecraft getInstance(){return INSTANCE;}
    public ClientLevel level=new ClientLevel();
    public LevelRenderer levelRenderer=new LevelRenderer.Injected();
    public final Options options=new Options();
    public static final class Options {public int rd=32;public int getEffectiveRenderDistance(){return rd;}}
}
''',
    PACKAGE + "/NearCoverageProbe.java": r'''
package com.yourname.radaraddon.dhground.client;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;

public final class NearCoverageProbe {
    static int checks;
    static final Minecraft mc=Minecraft.getInstance();
    static Vec3 camera=new Vec3(8,72,8);
    static void check(boolean ok,String label){checks++;if(!ok)throw new AssertionError(label);}
    static void setup(int rd){
        mc.level=new ClientLevel();mc.levelRenderer=new LevelRenderer.Injected();mc.options.rd=rd;
        DhGroundMesh.fast=true; // Original strict proof remains required in flight.
        com.yourname.radaraddon.dhground.DhGroundConfig.loaded=true;
        camera=new Vec3(8,72,8);DhGroundNearCoverage.reset();nextFrame();
    }
    static void nextFrame(){
        var e=new TickEvent.RenderTickEvent();e.phase=TickEvent.Phase.START;
        DhGroundNearCoverage.renderTick(e);LevelChunk.heightReads=0;ViewArea.lookups=0;
    }
    static void sample(){check(DhGroundNearCoverage.sample(camera),"supported sample: "+DhGroundNearCoverage.status());}
    static LevelChunk chunk(int x,int z,int y){
        LevelChunk chunk=new LevelChunk(y);mc.level.source.loaded.put(ClientChunkCache.key(x,z),chunk);return chunk;
    }
    static RenderChunk compiled(int x,int sy,int z,boolean ready){
        RenderChunk section=new RenderChunk(new BlockPos(x*16,sy*16,z*16),ready);
        mc.levelRenderer.viewArea.slots.put(ViewArea.key(x,sy,z),section);return section;
    }
    static LevelChunk ground(int x,int z,int y){LevelChunk c=chunk(x,z,y);compiled(x,y>>4,z,true);return c;}
    static int[] rectangles(){int[] r=new int[DhGroundNearCoverage.count()*3];DhGroundNearCoverage.copyRectangles(r,0);return r;}
    static boolean owns(int x,int z){
        int[] r=rectangles();long bx=(long)x*16,bz=(long)z*16;
        for(int i=0;i<r.length;i+=3)if(bx>=r[i] && bz>=r[i+1] && bx<(long)r[i]+r[i+2] && bz<(long)r[i+1]+r[i+2])return true;
        return false;
    }
    static int area(){int sum=0;int[] r=rectangles();for(int i=2;i<r.length;i+=3)sum+=(r[i]/16)*(r[i]/16);return sum;}
    static boolean retains(LevelChunk chunk){
        try {
            var field=DhGroundNearCoverage.class.getDeclaredField("chunks");field.setAccessible(true);
            for(Object cached:(Object[])field.get(null))if(cached==chunk)return true;
            return false;
        } catch(ReflectiveOperationException failure){throw new AssertionError(failure);}
    }
    static void extentAndSurface(){
        setup(32);ground(24,0,64);ground(-31,0,64);ground(32,32,64);ground(33,0,64);chunk(1,0,64);
        sample();check(owns(24,0)&&owns(-31,0)&&owns(32,32),"RD32 includes former outer ring and square corner");
        check(!owns(33,0)&&!owns(1,0)&&!owns(2,0),"outside view, uncompiled and unloaded columns do not own terrain");
        setup(8);LevelChunk odd=ground(0,0,64);odd.heightmap.set(3,7,96);
        sample();check(!owns(0,0),"unsampled-by-old-five-points surface requires its own compiled section");
        compiled(0,6,0,true);nextFrame();sample();check(owns(0,0),"all actual surface sections admit the column");
        check(LevelChunk.heightReads==0,"compilation progress reuses unchanged full height proof");
        odd.heightmap.set(9,9,-65);nextFrame();sample();check(!owns(0,0),"one absent surface cannot claim a complete column");
        setup(8);chunk(0,0,64);compiled(0,3,0,true);sample();check(!owns(0,0),"surface y64 requires section4, not y-1 section3");
        compiled(0,4,0,true);nextFrame();sample();check(owns(0,0),"correct occupied surface section is accepted");
        setup(8);LevelChunk absent=chunk(0,0,64);absent.primed=false;compiled(0,4,0,true);
        sample();check(!owns(0,0)&&LevelChunk.heightReads==0,"missing heightmap is not created or treated as terrain");
        absent.primed=true;absent.empty=true;nextFrame();sample();check(!owns(0,0),"empty chunk never becomes positive coverage");
    }
    static void cliffAndMissingChunks(){
        setup(6);DhGroundMesh.fast=false;
        LevelChunk cliff=chunk(1,0,64);
        for(int i=0;i<128;i++)cliff.heightmap.set(i%16,i/16,96+16*(i%10));
        sample();check(owns(1,0)&&area()==1,"valid loaded core cliff survives a compiler miss");
        check(!owns(0,0)&&!owns(2,0),"neither side of a real gap is inferred");
        var bad=chunk(0,0,64);bad.heightmap.set(8,8,-65);
        chunk(0,1,64).empty=true;chunk(0,-1,64).primed=false;
        nextFrame();sample();check(area()==1,"empty, corrupt and unprimed core chunks stay open");
        mc.level.source.loaded.remove(ClientChunkCache.key(1,0));
        nextFrame();sample();check(area()==0,"core unload revokes without a notification");
        mc.level.source.loaded.put(ClientChunkCache.key(1,0),cliff);
        camera=new Vec3(8,640,8);nextFrame();sample();
        check(area()==0,"vertically clipped ground at altitude retains backfill");
        camera=new Vec3(8,72,8);
        com.yourname.radaraddon.dhground.DhGroundConfig.loaded=false;
        nextFrame();sample();check(!owns(1,0),"opt-out disables height-only fallback");
        com.yourname.radaraddon.dhground.DhGroundConfig.loaded=true;
        DhGroundMesh.fast=true;nextFrame();sample();check(!owns(1,0),"flight never guesses uncompiled core");
        compiled(1,4,0,true);nextFrame();sample();check(!owns(1,0),"flight retains partial backfill");
        DhGroundMesh.fast=false;nextFrame();sample();check(owns(1,0),"stopping restores core policy");

        for(int max:new int[]{320,2048}){
            setup(6);DhGroundMesh.fast=false;
            LevelChunk outer=ground(-4,1,64);outer.max=max;
            // 120 compiled, 80 pending across 5 sections, 56 above the vertical limit.
            for(int i=0;i<136;i++)outer.heightmap.set(i%16,i/16,i<80?80+i/16*16:288);
            sample();check(owns(-4,1),"area majority survives many small pending and clipped sections");
            for(int i=136;i<156;i++)outer.heightmap.set(i%16,i/16,80);
            nextFrame();sample();check(!owns(-4,1),"half visible is not a majority");
            compiled(-4,5,1,true);nextFrame();sample();
            check(owns(-4,1)&&LevelChunk.heightReads==0,"additional upload wins without a height rescan");
            DhGroundMesh.fast=true;nextFrame();sample();check(!owns(-4,1),"airborne outer uploads remain strict");
        }
        setup(2);DhGroundMesh.fast=false;chunk(2,0,64);
        sample();check(area()==0,"even small views retain an unproven outer ring");
    }
    static void lifetimeAndAlias(){
        setup(32);LevelChunk c=ground(0,0,64);sample();check(owns(0,0),"initial compiled owner");
        RenderChunk stale=new RenderChunk(new BlockPos(65*16,64,0),true);
        mc.levelRenderer.viewArea.slots.put(ViewArea.key(0,4,0),stale);
        check(mc.levelRenderer.isChunkCompiled(new BlockPos(0,64,0)),"fixture reproduces vanilla modulo lookup false positive");
        nextFrame();sample();check(!owns(0,0),"renderer world origin rejects an aliased compiled slot");
        RenderChunk real=compiled(0,4,0,true);nextFrame();sample();check(owns(0,0),"real origin restores coverage");
        real.compiled=CompiledChunk.UNCOMPILED;
        check(DhGroundNearCoverage.sample(camera)&&owns(0,0),"G/W share one frozen frame snapshot");
        nextFrame();sample();check(!owns(0,0)&&LevelChunk.heightReads==0,"compiled invalidation revokes next frame without height rescan");
        real.compiled=new CompiledChunk();nextFrame();sample();check(owns(0,0),"compiled replacement recovers");
        c.heightmap.set(2,3,112);nextFrame();sample();check(!owns(0,0),"same chunk object's changed heightmap revokes old proof");
        compiled(0,7,0,true);nextFrame();sample();check(owns(0,0),"new required section completes proof");
        mc.level.source.loaded.remove(ClientChunkCache.key(0,0));nextFrame();sample();check(!owns(0,0),"unloaded chunk revokes coverage immediately");
        mc.level.source.loaded.put(ClientChunkCache.key(65,0),c);camera=new Vec3(65*16+8,72,8);
        nextFrame();sample();check(!owns(65,0),"cache slot alias 65 chunks away cannot inherit ownership");
        check(LevelChunk.heightReads==256,"same object at different world coordinate rebuilds its proof");
        compiled(65,4,0,true);compiled(65,7,0,true);nextFrame();sample();check(owns(65,0),"new coordinate owns only after its own sections compile");
        mc.level=new ClientLevel();nextFrame();sample();check(area()==0,"world switch cannot reuse old chunk ownership");
        mc.level.source.loaded.put(ClientChunkCache.key(65,0),c);nextFrame();sample();check(LevelChunk.heightReads==256,"world identity invalidates even reused object proof");
        mc.options.rd=33;nextFrame();check(!DhGroundNearCoverage.sample(camera)&&area()==0,"unsupported view distance is explicit and clears ownership");
        check(!retains(c),"unsupported view releases unused strong chunk references");
        check(DhGroundNearCoverage.status().contains("unsupported"),"unsupported extent is visible in status");
        ShaderInstance held=new ShaderInstance();DhGroundNearCoverage.bind(held,camera);
        check(held.safeGetUniform("FarNearOrigin").floats[2]==0,"fast fallback never blanks the near square");
        DhGroundMesh.fast=false;nextFrame();sampleUnavailable("unsupported stationary view");
        DhGroundNearCoverage.bind(held,camera);
        check(Arrays.equals(held.safeGetUniform("FarNearOrigin").floats,new float[]{-536,-536,-1072}),
              "unknown coverage encodes finite camera-relative near square, not a whole-scene exclusion");
    }
    static void remapAndCompression(){
        setup(32);LevelChunk leaving=ground(-32,0,64),overlap=ground(32,0,64);sample();check(owns(-32,0)&&owns(32,0),"both inclusive RD32 edges owned");
        camera=new Vec3(24,72,8);ground(33,0,64);nextFrame();sample();
        check(!owns(-32,0)&&owns(32,0)&&owns(33,0),"move by one chunk remaps overlap and replaces only exiting edge");
        check(!retains(leaving)&&retains(overlap),"moving window releases old chunk references while keeping true overlap");
        check(LevelChunk.heightReads==256,"retained overlap reuses full height proof after window motion");
        mc.options.rd=8;nextFrame();sample();check(area()==0,"shrinking radius clears old outer rectangles");
        check(!retains(overlap),"shrinking view releases out-of-window chunk references");
        mc.options.rd=32;nextFrame();sample();check(owns(32,0)&&owns(33,0),"expanding radius restores validated exact coordinates");
        setup(4);for(int z=-2;z<0;z++)for(int x=-2;x<0;x++)ground(x,z,64);sample();
        check(Arrays.equals(rectangles(),new int[]{-32,-32,32}),"negative globally aligned square compresses exactly");
        mc.level.source.loaded.remove(ClientChunkCache.key(-1,-1));nextFrame();sample();
        check(area()==3&&!owns(-1,-1),"dyadic compression never swallows a missing column");
        int[] r=rectangles();DhGroundDhCoverageAtlas atlas=new DhGroundDhCoverageAtlas();atlas.update(r,r.length/3,4096);
        for(int i=0;i<r.length;i+=3)check(r[i]%r[i+2]==0&&r[i+1]%r[i+2]==0,"rectangles preserve atlas alignment");
        ShaderInstance shader=new ShaderInstance();shader.safeGetUniform("FarNearOrigin").set(1f,2f,1f);
        DhGroundNearCoverage.bind(shader,camera);check(Arrays.equals(shader.safeGetUniform("FarNearOrigin").floats,new float[]{0,0,0}),"legacy bitmap disabled");
    }
    public static final class SodiumRenderer extends LevelRenderer {
        public Object backend=new Object();public boolean throwing;
        public final Set<String> built=new HashSet<>();
        public Object sodium$getWorldRenderer(){return backend;}
        @Override public boolean isChunkCompiled(BlockPos p){
            if(throwing)throw new NullPointerException("section manager initializing");
            return built.contains(ViewArea.key(p.getX()>>4,p.getY()>>4,p.getZ()>>4));
        }
    }
    static void sodium(){
        setup(32);chunk(24,0,64);SodiumRenderer sr=new SodiumRenderer();mc.levelRenderer=sr;
        // Embeddium retains a dummy vanilla ViewArea, which must not be used as its actual terrain ownership.
        sr.viewArea.slots.put(ViewArea.key(24,4,0),new RenderChunk(new BlockPos(24*16,64,0),true));
        sr.backend=null;sampleUnavailable("null Embeddium backend is unknown");
        sr.backend=new Object();
        check(!DhGroundNearCoverage.sample(camera),"failed G/W near snapshot is frozen until next frame too");
        nextFrame();sample();check(!owns(24,0),"dummy vanilla grid cannot claim Embeddium terrain");
        sr.built.add(ViewArea.key(24,4,0));nextFrame();sample();check(owns(24,0),"Embeddium absolute built section owns real surface");
        sr.throwing=true;nextFrame();sampleUnavailable("uninitialized Embeddium manager clears ownership, no vanilla fallback");
        sr.throwing=false;nextFrame();sample();check(owns(24,0),"transient Embeddium initialization failure recovers");
        sr.built.clear();nextFrame();sample();check(!owns(24,0),"Embeddium unbuilt invalidation revokes positive proof");
        check(DhGroundNearCoverage.status().startsWith("Embeddium"),"backend is explicit in diagnostics");
    }
    static void sampleUnavailable(String label){check(!DhGroundNearCoverage.sample(camera)&&area()==0,label);}
    static void budget(){
        setup(32);for(int z=-32;z<=32;z++)for(int x=-32;x<=32;x++)ground(x,z,64);
        sample();check(LevelChunk.heightReads==128*256&&area()==128,"cold full view has bounded complete-column work");
        check(owns(0,0)&&!owns(32,32),"unknown outer columns are not guessed owned");
        int frames=1;
        while(area()<65*65&&frames<40){nextFrame();sample();check(LevelChunk.heightReads<=128*256,"full-scan work stays bounded");frames++;}
        check(area()==65*65&&frames==34,"all RD32 columns converge without starvation");
        nextFrame();sample();check(LevelChunk.heightReads==0&&area()==65*65,"stable full view reuses complete height proofs");
        check(ViewArea.lookups==65*65,"stable columns still recheck current compilation every frame");
        setup(32);LevelChunk far=ground(32,32,64);sample();check(owns(32,32),"far column initially known");
        // These arrivals must invalidate cached misses to actually saturate
        // the per-frame budget. Missed notifications are checked separately.
        for(int z=-6;z<=6;z++)for(int x=-6;x<=6;x++){ground(x,z,64);DhGroundNearCoverage.chunkChanged(x,z);}
        far.heightmap.set(1,1,96);nextFrame();sample();
        check(!owns(32,32)&&LevelChunk.heightReads==128*256,"changed old proof revoked even when scan budget is exhausted");
    }
    static int[] gpuFixture(){
        setup(32);ground(0,0,64);ground(24,0,64);ground(-31,0,64);ground(32,0,64);chunk(1,0,64);
        sample();check(owns(0,0)&&owns(24,0)&&owns(-31,0)&&owns(32,0)&&!owns(1,0)&&!owns(2,0),"production near output ready for GPU boundary fixture");
        return rectangles();
    }
    public static void main(String[] args){
        setup(13);
        DhGroundFlightRadius.off=true;
        sample();
        for(int i=0;i<7;i++){nextFrame();sample();}
        check(mc.level.source.queries==729 && area()==0,"seven empty passes reused");
        nextFrame();sample();
        check(mc.level.source.queries==1458,"periodic refresh");
        camera=new Vec3(24,72,8);nextFrame();sample();
        check(mc.level.source.queries==1485,"crossing queries the new strip only");
        mc.options.rd=8;nextFrame();sample();
        check(mc.level.source.queries==1774,"distance invalidates");
        LevelChunk c=ground(1,0,64);
        DhGroundNearCoverage.chunksChanged();sample();
        check(owns(1,0),"arrival invalidates within the same frame");
        int mixed=mc.level.source.queries;
        c.empty=true;nextFrame();sample();check(area()==0,"revocation");
        check(mc.level.source.queries==mixed+1,"mixed window refreshes the resident column");
        c.empty=false;nextFrame();sample();check(owns(1,0),"loaded empty chunk never cached");
        mc.level.source.loaded.clear();DhGroundNearCoverage.chunksChanged();nextFrame();sample();
        check(area()==0,"unload clears proof");
        DhGroundFlightRadius.off=false;
        ground(1,0,64);nextFrame();sample();check(owns(1,0),"resume without event");
        setup(13);sample();int before=mc.level.source.queries;
        nextFrame();sample();check(mc.level.source.queries==before+25,"active view rechecks immediate 5x5");
        ground(-9,7,64);DhGroundNearCoverage.chunkChanged(-9,7);sample();
        check(owns(-9,7)&&mc.level.source.queries==before+2*25+1,"targeted arrival in active view");
        nextFrame();sample();check(owns(-9,7),"positive rechecked");
        ground(10,8,64);nextFrame();sample();nextFrame();sample();
        check(owns(10,8),"fallback refresh after missed event");
        setup(13);
        for(int z=-13;z<=13;z++)for(int x=-13;x<=13;x++)ground(x,z,64);
        for(int i=0;i<8;i++){nextFrame();sample();}
        int q=mc.level.source.queries;
        for(int i=0;i<8;i++){
            int old=mc.level.source.queries;nextFrame();sample();
            check(mc.level.source.queries-old<=145,"both rings staggered without a query burst");
            check(area()==729,"entire stable window still visible");
        }
        int queries=mc.level.source.queries-q;
        check(queries==8*25+2*144+560,"live center plus four and eight frame refresh rings");
        mc.level.source.loaded.remove(ClientChunkCache.key(3,1));
        DhGroundNearCoverage.chunkChanged(3,1);sample();
        check(!owns(3,1),"inner unload invalidates on the same frame");
        LevelChunk inner=ground(3,1,64);
        DhGroundNearCoverage.chunkChanged(3,1);sample();
        check(owns(3,1),"inner replacement is visible immediately");
        inner.heightmap.set(1,1,112);nextFrame();sample();
        check(!owns(3,1),"inner height bits checked even on cached references");
        compiled(3,7,1,true);nextFrame();sample();
        check(owns(3,1),"inner compilation checked on every frame");
        mc.level.source.loaded.remove(ClientChunkCache.key(3,1));
        for(int i=0;i<4;i++){nextFrame();sample();}
        check(!owns(3,1),"unreported inner removal expires in four frames");
        mc.level.source.loaded.remove(ClientChunkCache.key(8,2));
        for(int i=0;i<8;i++){nextFrame();sample();}
        check(!owns(8,2),"unreported outer removal expires in eight frames");
        System.err.println("8 steady samples at rd=13, source lookups="+queries);
        mc.level.source.loaded.remove(ClientChunkCache.key(-9,7));
        DhGroundNearCoverage.chunkChanged(-9,7);sample();
        check(!owns(-9,7),"unloading invalidates the exact outer proof in the same frame");
        LevelChunk far=ground(-9,7,64);
        DhGroundNearCoverage.chunkChanged(-9,7);sample();
        check(owns(-9,7),"replacement outer chunk visible immediately");
        far.heightmap.set(2,3,112);nextFrame();sample();
        check(!owns(-9,7),"height change on a reused reference revokes ownership");
        setup(13);sample();
        mc.level=new ClientLevel();ground(11,0,64);nextFrame();sample();
        check(owns(11,0),"same-position world change invalidates all absent proofs");
        extentAndSurface();cliffAndMissingChunks();lifetimeAndAlias();remapAndCompression();sodium();budget();int[] fixture=gpuFixture();
        System.out.println("{\"checks\":"+checks+",\"passed\":"+checks+",\"failed\":0,\"gpu_fixture_rectangles\":"+Arrays.toString(fixture)+"}");
    }
}
''',
})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    sources = [args.root / "src/main/java" / PACKAGE / name for name in
               ("DhGroundNearCoverage.java", "DhGroundDhCoverageAtlas.java")]
    sources.append(args.root / "src/main/java/com/yourname/radaraddon/debug/CombatPerfProbe.java")
    with tempfile.TemporaryDirectory(prefix="farmesh-near-coverage-") as work:
        work = Path(work)
        source_root = work / "src"
        for name, content in SOURCES.items():
            path = source_root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content)
        for production in sources:
            destination = source_root / production.relative_to(args.root / "src/main/java")
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(production, destination)
        classes = work / "classes"
        subprocess.run(["java", "-XX:-UsePerfData", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                        "-Xlint:-options", "-d", str(classes), *map(str, sorted(source_root.rglob("*.java")))], check=True)
        result = subprocess.run(["java", "-XX:-UsePerfData", "-cp", str(classes), PACKAGE.replace("/", ".") + ".NearCoverageProbe"],
                                capture_output=True, text=True)
        if result.returncode:
            raise RuntimeError(result.stdout + result.stderr)
        report = json.loads(result.stdout)
        report["scope"] = "production_near_sampler_atlas_and_reflection_Java17_language_with_stateful_MC_Forge_Mixin_boundary_fixtures"
        report["production_sha256"] = {path.name: hashlib.sha256(path.read_bytes()).hexdigest() for path in sources}
        formatted = json.dumps(report, indent=2)
        if args.report:
            args.report.write_text(formatted + "\n")
        print(formatted)


if __name__ == "__main__":
    main()
