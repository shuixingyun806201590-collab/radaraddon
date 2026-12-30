package com.yourname.radaraddon.client.thermal;

import java.util.*;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Bounded, incremental real baked surfaces. No ship boxes, forced chunks or per-frame volume scans.
 * Each finished section lives in its own static GPU buffer; a frame costs one draw per visible section.
 */
public final class ThermalSurfaceCache {
    private final LinkedHashMap<ThermalSectionKey,ThermalSectionMesh> meshes=new LinkedHashMap<>();
    private final ArrayDeque<ThermalSectionKey> queue=new ArrayDeque<>();
    private final Map<Long,Object> ships=new HashMap<>();
    private final RandomSource random=RandomSource.create(0);
    private Object world;
    private long prepared=Long.MIN_VALUE;
    private ThermalSectionMesh building;
    private int cell,quadCount;
    public long builtSections,missingSections;
    private static final int MAX_SECTIONS=192,MAX_QUADS=100_000,CELL_BUDGET=512;
    /** Rebuild age. Shot-off blocks vanish at once anyway: the post pass rejects heat whose depth disagrees. */
    private static final int REFRESH_TICKS=100;
    private final BufferBuilder builder=new BufferBuilder(262144);
    public void reset(){meshes.values().forEach(ThermalSectionMesh::close);meshes.clear();queue.clear();ships.clear();building=null;cell=quadCount=0;world=null;prepared=Long.MIN_VALUE;}
    public void prepare(Minecraft mc,Vec3 camera) {
        if(world!=mc.level){reset();world=mc.level;}
        long tick=mc.level.getGameTime();
        if(prepared!=Long.MIN_VALUE&&tick-prepared<10)return;
        prepared=tick;ships.clear();queue.clear();
        List<ThermalSectionKey> wanted=new ArrayList<>();
        // Sections around the actual viewed surface, plus the camera's surroundings for fires.
        addWorld(wanted,camera,1);
        var state=com.yourname.radaraddon.client.eo.EoClientSession.state();
        Vec3 focus=state!=null&&state.aim!=null?state.aim:camera.add(Vec3.directionFromRotation(
                mc.gameRenderer.getMainCamera().getXRot(),mc.gameRenderer.getMainCamera().getYRot()).scale(128));
        addWorld(wanted,focus,1);
        for(Object ship:VsPhysics.allShips(mc.level)){
            AABB box=VsPhysics.worldBounds(ship),local=VsPhysics.localBounds(ship);
            if(box==null||local==null||box.distanceToSqr(camera)>5000.0*5000.0)continue;
            if(!mc.levelRenderer.getFrustum().isVisible(box))continue;
            long id=VsPhysics.shipId(ship);ships.put(id,ship);
            Vec3 p=VsPhysics.pointToLocal(ship,focus,true);if(p==null)continue;
            int x=Mth.floor(Mth.clamp(p.x,local.minX,local.maxX))>>4;
            int y=Mth.floor(Mth.clamp(p.y,local.minY,local.maxY))>>4;
            int z=Mth.floor(Mth.clamp(p.z,local.minZ,local.maxZ))>>4;
            // Prioritize the viewed part of any-size vessel; this is a display cache, not a ship-size limit.
            for(int r=0;r<=4;r++)for(int dx=-r;dx<=r;dx++)for(int dy=-r;dy<=r;dy++)for(int dz=-r;dz<=r;dz++){
                if(Math.max(Math.abs(dx),Math.max(Math.abs(dy),Math.abs(dz)))!=r)continue;
                int sx=x+dx,sy=y+dy,sz=z+dz;
                if((sx+1)*16<local.minX||sx*16>local.maxX||(sy+1)*16<local.minY||sy*16>local.maxY||(sz+1)*16<local.minZ||sz*16>local.maxZ)continue;
                if(wanted.size()<1024)wanted.add(new ThermalSectionKey(id,sx,sy,sz));
            }
        }
        wanted=new ArrayList<>(new LinkedHashSet<>(wanted));
        if(wanted.size()>MAX_SECTIONS)wanted=new ArrayList<>(wanted.subList(0,MAX_SECTIONS));
        for(var key:wanted){var mesh=meshes.get(key);if(mesh!=null)mesh.lastWantedTick=tick;}
        meshes.entrySet().removeIf(e->{boolean drop=e.getKey().ship()!=0&&!ships.containsKey(e.getKey().ship())||tick-e.getValue().lastWantedTick>80;
            if(drop){quadCount-=e.getValue().quadTotal;e.getValue().close();}return drop;});
        // Missing sections first; refresh existing meshes gradually instead of expiring the entire scene together.
        for(var key:wanted)if(!meshes.containsKey(key))queue.add(key);
        for(var key:wanted){var old=meshes.get(key);if(old!=null&&tick-old.builtTick>=REFRESH_TICKS)queue.add(key);}
    }
    private static void addWorld(List<ThermalSectionKey> list,Vec3 p,int r){
        int x=Mth.floor(p.x)>>4,y=Mth.floor(p.y)>>4,z=Mth.floor(p.z)>>4;
        for(int dx=-r;dx<=r;dx++)for(int dy=-r;dy<=r;dy++)for(int dz=-r;dz<=r;dz++)list.add(new ThermalSectionKey(0,x+dx,y+dy,z+dz));
    }
    public void advance(Minecraft mc){
        long deadline=System.nanoTime()+1_200_000L;
        int remaining=CELL_BUDGET,skips=0;
        while(remaining>0&&skips<16&&System.nanoTime()<deadline){
            if(building==null){var key=queue.poll();if(key==null)return;building=new ThermalSectionMesh(key,mc.level.getGameTime());cell=0;}
            else if(cell>=4096){finish();continue;} // Last cell consumed the previous frame's budget.
            var key=building.key;
            var chunk=mc.level.getChunkSource().getChunk(key.x(),key.z(),false);
            int si=mc.level.getSectionIndexFromSectionY(key.y());
            var section=chunk==null||si<0||si>=chunk.getSectionsCount()?null:chunk.getSection(si);
            if(section==null||section.hasOnlyAir()||key.ship()==0&&!section.maybeHas(s->ThermalMaterials.block(s,false)>0)){
                if(chunk==null)missingSections++;
                // A section can disappear or become empty between frames. Never upload its partial mesh.
                building.quads.clear();cell=4096;skips++;
            }
            BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
            while(cell<4096&&remaining-->0){
                // Yield only between complete cells so an expensive model never loses or repeats its quads.
                if(System.nanoTime()>=deadline)return;
                int n=cell++,x=n&15,y=(n>>8)&15,z=(n>>4)&15;
                var s=section.getBlockState(x,y,z);int heat=ThermalMaterials.block(s,key.ship()!=0);
                if(heat==0||s.getRenderShape()!=RenderShape.MODEL)continue;
                pos.set((key.x()<<4)+x,(key.y()<<4)+y,(key.z()<<4)+z);
                var model=mc.getBlockRenderer().getBlockModel(s);
                var data=mc.level.getModelDataManager().getAt(pos);
                data=model.getModelData(mc.level,pos,s,data==null?net.minecraftforge.client.model.data.ModelData.EMPTY:data);
                random.setSeed(s.getSeed(pos));
                for(var layer:model.getRenderTypes(s,random,data)){
                    for(int side=-1;side<6;side++){
                        Direction face=side<0?null:Direction.values()[side];
                        if(face!=null&&!Block.shouldRenderFace(s,mc.level,pos,face,pos.relative(face)))continue;
                        random.setSeed(s.getSeed(pos));
                        for(var q:model.getQuads(s,face,random,data,layer)){
                            if(building.quads.size()>=8192)break;
                            building.quads.add(new ThermalSurfaceQuad(x,y,z,q,heat));
                        }
                    }
                }
            }
            if(System.nanoTime()>=deadline)break;
            if(cell>=4096)finish();
        }
    }
    private void finish(){
        var old=meshes.remove(building.key);if(old!=null){quadCount-=old.quadTotal;old.close();}
        while(!meshes.isEmpty()&&(meshes.size()>=MAX_SECTIONS||quadCount+building.quads.size()>MAX_QUADS)){
            var key=meshes.keySet().iterator().next();var evicted=meshes.remove(key);quadCount-=evicted.quadTotal;evicted.close();
        }
        building.upload(builder);
        quadCount+=building.quadTotal;meshes.put(building.key,building);building=null;builtSections++;
    }
    /** Water surface just under the sea-level block top (62.89 at sea level 63). */
    static final double WATER_BELOW=0.2;
    /**
     * Only for a hull that straddles sea level: where Distant Horizons drew the sea, vanilla has no water depth and
     * the submerged hull would otherwise show (and glow) through it. Plane is camera-relative y = sea, moved to view
     * space with the inverse transpose of {@code view}. {@code null} turns it off.
     */
    static Vector4f seaPlane(Minecraft mc,Matrix4f view,Vec3 camera,AABB shipBox){
        double sea=mc.level.getSeaLevel()-WATER_BELOW;
        if(shipBox==null||shipBox.minY>=sea||shipBox.maxY<=sea)return null;
        return new Matrix4f(view).invert().transpose().transform(new Vector4f(0,1,0,(float)(camera.y-sea)));
    }
    public static void waterPlane(ShaderInstance shader,Vector4f plane){
        if(shader==null)return;
        var u=shader.safeGetUniform("WaterPlane");
        if(plane==null)u.set(0f,0f,0f,1f);else u.set(plane.x,plane.y,plane.z,plane.w);
    }
    public void draw(Minecraft mc,Matrix4f view,Matrix4f projection,Vec3 camera,RenderType type,ShaderInstance shader){
        type.setupRenderState();
        Map<Long,Vector4f> planes=new HashMap<>();
        try{
            for(var mesh:meshes.values()){
                if(mesh.gpu==null)continue;
                var k=mesh.key;Vec3 anchor=new Vec3(k.x()*16.0,k.y()*16.0,k.z()*16.0);
                Object ship=k.ship()==0?null:ships.get(k.ship());if(k.ship()!=0&&ship==null)continue;
                Vec3 origin=ship==null?anchor:VsPhysics.pointToWorld(ship,anchor,true);if(origin==null)continue;
                Vec3 bx=ship==null?new Vec3(1,0,0):VsPhysics.directionToWorld(ship,new Vec3(1,0,0),true);
                Vec3 by=ship==null?new Vec3(0,1,0):VsPhysics.directionToWorld(ship,new Vec3(0,1,0),true);
                Vec3 bz=ship==null?new Vec3(0,0,1):VsPhysics.directionToWorld(ship,new Vec3(0,0,1),true);
                if(bx==null||by==null||bz==null)continue;
                if(!mc.levelRenderer.getFrustum().isVisible(new AABB(origin,origin.add(bx.add(by).add(bz).scale(16))).inflate(28)))continue;
                Matrix4f modelView=new Matrix4f(view).translate((float)(origin.x-camera.x),(float)(origin.y-camera.y),(float)(origin.z-camera.z))
                        .mul(new Matrix4f().m00((float)bx.x).m01((float)bx.y).m02((float)bx.z)
                        .m10((float)by.x).m11((float)by.y).m12((float)by.z).m20((float)bz.x).m21((float)bz.y).m22((float)bz.z));
                waterPlane(shader,ship==null?null:planes.computeIfAbsent(k.ship(),id->seaPlane(mc,view,camera,VsPhysics.worldBounds(ship))));
                mesh.gpu.bind();
                mesh.gpu.drawWithShader(modelView,projection,shader);
            }
        }finally{waterPlane(shader,null);VertexBuffer.unbind();type.clearRenderState();}
    }
}
