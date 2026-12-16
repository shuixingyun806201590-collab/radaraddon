package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.arena.AiSchematicMesh;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import java.util.*;

/** Client only. Read a preview from tracked chunks, no chunk requests or block entity creation. */
final class CrewModel {
    private final Map<Long,Vector3f> markers=new HashMap<>();
    private final Map<BlockState,Short> palette=new LinkedHashMap<>();
    private final List<BlockPos> points=new ArrayList<>();
    private final List<Short> ids=new ArrayList<>();
    AiSchematicMesh mesh;
    int minX,minY,minZ,maxX,maxY,maxZ;
    private final Object body;
    private final Vec3 center;

    CrewModel(CompoundTag data) {
        var level=Minecraft.getInstance().level;
        body=VsPhysics.loadedShipById(level,data.getLong("ship"));
        var bounds=VsPhysics.localBounds(body);
        center=bounds==null?Vec3.ZERO:bounds.getCenter();
        if (bounds==null || level==null) return;
        int budget=50000;
        for (CompoundTag r : CrewPanel.rows(data)) {
            String kind=r.getString("kind");
            if (!r.contains("part")) continue;
            long id=r.getLong("part");
            Object ship=VsPhysics.loadedShipById(level,id);
            if (ship==null) continue;
            if (!kind.equals("hull")) {
                Vector3f v=project(ship,BlockPos.of(r.getLong("pos")));
                if (v!=null) markers.put(r.getLong("pos"),v);
                continue;
            }
            var box=VsPhysics.localBounds(ship);
            if (box==null) continue;
            int stride=Math.max(1,(int)Math.ceil(Math.cbrt(box.getXsize()*box.getYsize()*box.getZsize()/28000.0)));
            int firstY=Math.max(level.getMinBuildHeight(),(int)Math.floor(box.minY));
            int lastY=Math.min(level.getMaxBuildHeight()-1,(int)Math.floor(box.maxY));
            for (int y=firstY;y<=lastY && budget>0;y+=stride)
                for (int z=(int)Math.floor(box.minZ);z<=box.maxZ && budget>0;z+=stride)
                    for (int x=(int)Math.floor(box.minX);x<=box.maxX && budget>0;x+=stride) {
                        budget--;
                        BlockPos p=new BlockPos(x,y,z);
                        if (!level.hasChunkAt(p)) continue;
                        BlockState s=level.getBlockState(p);
                        if (s.isAir() || VsPhysics.shipId(VsPhysics.shipAt(level,p))!=id) continue;
                        Vector3f v=project(ship,p);
                        if (v==null) continue;
                        BlockPos local=BlockPos.containing(v.x,v.y,v.z);
                        minX=Math.min(minX,local.getX()); maxX=Math.max(maxX,local.getX());
                        minY=Math.min(minY,local.getY()); maxY=Math.max(maxY,local.getY());
                        minZ=Math.min(minZ,local.getZ()); maxZ=Math.max(maxZ,local.getZ());
                        points.add(local);
                        ids.add(palette.computeIfAbsent(s,key->(short)palette.size()));
                    }
        }
        int n=points.size();
        short[] x=new short[n],y=new short[n],z=new short[n],index=new short[n];
        for (int i=0;i<n;i++) {
            var p=points.get(i);
            x[i]=(short)p.getX(); y[i]=(short)p.getY(); z[i]=(short)p.getZ(); index[i]=ids.get(i);
        }
        mesh=new AiSchematicMesh(palette.keySet().toArray(BlockState[]::new),null,x,y,z,index,null,
                maxX-minX+1,maxY-minY+1,maxZ-minZ+1,(minX+maxX+1)*.5f,(minY+maxY+1)*.5f,(minZ+maxZ+1)*.5f);
        points.clear(); ids.clear(); palette.clear();
    }
    private Vector3f project(Object ship, BlockPos p) {
        Vec3 local=Vec3.atCenterOf(p);
        if (ship!=body) {
            Vec3 world=VsPhysics.pointToWorld(ship,local,true);
            if (world==null) return null;
            local=VsPhysics.pointToLocal(body,world,true);
        }
        return local==null?null:local.subtract(Math.floor(center.x),Math.floor(center.y),Math.floor(center.z)).toVector3f();
    }
    Vector3f marker(long pos,int w,int h,float yaw,float pitch,float zoom) {
        Vector3f v=markers.get(pos);
        if (v==null || mesh==null) return null;
        float span=Math.max(mesh.sizeX,Math.max(mesh.sizeY,mesh.sizeZ));
        float scale=Math.min(w,h)/Math.max(8,span*1.15f)*zoom;
        return new Vector3f(v).sub(mesh.cx,mesh.cy,mesh.cz).rotateY((float)Math.toRadians(yaw))
                .rotateX((float)Math.toRadians(pitch)).mul(scale,-scale,scale).add(w*.5f,h*.55f,0);
    }
}
