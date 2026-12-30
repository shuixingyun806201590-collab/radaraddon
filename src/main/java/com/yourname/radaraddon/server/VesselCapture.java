package com.yourname.radaraddon.server;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.network.VesselSnapshot;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import org.valkyrienskies.core.api.ships.LoadedShip;

/** One in-flight read on the server thread. Never retain a chunk between ticks. */
final class VesselCapture {
    final LoadedShip ship;
    final ServerLevel level;
    final int x,y,z,maxX,maxY,maxZ;
    final long[] chunks;
    final List<VesselPart> result=new ArrayList<>();
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    final VesselRecognition equipment=new VesselRecognition();
    private VesselSamples cells=new VesselSamples(equipment);
    private int column, row, index, next, total;
    private List<AbstractContraptionEntity> children;
    private Iterator<Map.Entry<BlockPos,StructureBlockInfo>> blocks;
    private AbstractContraptionEntity part;

    VesselCapture(ServerLevel yard,LoadedShip ship) {
        this.ship=ship;
        level=yard;
        var b=ship.getShipAABB();
        x=b.minX(); y=row=Math.max(b.minY(),yard.getMinBuildHeight()); z=b.minZ();
        maxX=b.maxX(); maxY=Math.min(b.maxY(),yard.getMaxBuildHeight()-1); maxZ=b.maxZ();
        chunks=VsPhysics.activeChunks(ship);
    }

    private boolean owned(AbstractContraptionEntity e) {
        if (!e.isAlive() || e.getContraption()==null) return false;
        var p=e.getAnchorVec();
        return ship.getActiveChunksSet().contains((int)Math.floor(p.x)>>4,(int)Math.floor(p.z)>>4);
    }

    // Negative keeps the previous snapshot: -1 missing input, -2 over budget. 0 yield. 1 complete.
    int advance(long deadline) {
        if (chunks==null || chunks.length==0 || level==null) return -1;
        if (maxX-x>=1024 || maxZ-z>=1024) return -2;
        int budget=16384;
        cells.reads=0;
        while (column<chunks.length) {
            long key=chunks[column];
            int cx=ChunkPos.getX(key),cz=ChunkPos.getZ(key);
            int left=Math.max(0,x-(cx<<4)),right=Math.min(15,maxX-(cx<<4));
            int front=Math.max(0,z-(cz<<4)),back=Math.min(15,maxZ-(cz<<4));
            if(left>right || front>back){
                column++;
                if(System.nanoTime()>=deadline)return 0;
                continue;
            }
            int width=right-left+1,area=width*(back-front+1);
            var chunk=level.getChunkSource().getChunkNow(cx,cz);
            if (chunk==null) return -1;
            while (row<=maxY) {
                var section=chunk.getSection(level.getSectionIndex(row));
                if (section.hasOnlyAir()) { row=(row|15)+1; index=0; continue; }
                while (index<area) {
                    int a=left+index%width, b=front+index/width;
                    index++;
                    int px=(cx<<4)+a, pz=(cz<<4)+b;
                    cells.add(px-x,row-y,pz-z,pos.set(px,row,pz),section.getBlockState(a,row&15,b),chunk,null);
                    if (cells.overflow) return -2;
                    if (--budget<=0 || cells.reads>=96 || (budget%64==0 && System.nanoTime()>=deadline)) return 0;
                }
                row++; index=0;
            }
            column++; row=y;
            if (System.nanoTime()>=deadline) return 0;
        }
        if (children==null) {
            if (cells.positions.isEmpty()) return -1;
            total=cells.positions.size();
            var scale=ship.getTransform().getShipToWorldScaling();
            var frozen=cells.freeze();
            long sig=Objects.hash(x,y,z,maxX,maxY,maxZ,scale.x(),scale.y(),scale.z());
            result.add(new VesselPart(new VesselSnapshot(ship.getId(),0,x,y,z,sig,frozen.revision(),
                    (float)scale.x(),(float)scale.y(),(float)scale.z(),frozen),null));
            var box=new AABB(x,y,z,maxX+1,maxY+1,maxZ+1).inflate(16);
            children=level.getEntitiesOfClass(AbstractContraptionEntity.class,box,this::owned);
            return children.isEmpty()?1:0;
        }
        while (next<Math.min(16,children.size())) {
            if (blocks==null) {
                part=children.get(next);
                if (!owned(part)) { next++; continue; }
                blocks=part.getContraption().getBlocks().entrySet().iterator();
                cells=new VesselSamples(equipment);
            }
            while (blocks.hasNext() && !cells.overflow) {
                var entry=blocks.next();
                var p=entry.getKey();
                var info=entry.getValue();
                cells.add(p.getX()+512,p.getY()+512,p.getZ()+512,p,info.state(),null,info.nbt());
                if (--budget<=0 || cells.reads>=96 || (budget%64==0 && System.nanoTime()>=deadline)) return 0;
            }
            total+=cells.positions.size();
            if (total>131072) return -2;
            if (!cells.overflow && !cells.positions.isEmpty() && owned(part)) {
                var anchor=BlockPos.containing(part.getAnchorVec());
                var frozen=cells.freeze();
                result.add(new VesselPart(new VesselSnapshot(ship.getId(),part.getId(),anchor.getX(),anchor.getY(),
                        anchor.getZ(),part.getUUID().getLeastSignificantBits(),frozen.revision(),1,1,1,frozen),part));
            }
            blocks=null;
            next++;
            if (System.nanoTime()>=deadline) return 0;
        }
        return 1;
    }
}
