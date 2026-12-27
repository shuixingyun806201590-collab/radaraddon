package com.yourname.radaraddon.client.director;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.debris.DebrisSkins;
import com.yourname.radaraddon.client.observer.replay.ReplayBlock;
import com.yourname.radaraddon.client.observer.replay.ReplayBody;
import com.yourname.radaraddon.observer.ReplayMaterialCapture;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtUtils;
import java.util.*;
import java.util.regex.Pattern;

/** Only visual block states, never a complete BE. One bounded budget per take, not per mount. */
final class DirectorSkins {
    static final long LIMIT=4L*1024*1024;
    static final Pattern KEY=Pattern.compile("[a-zA-Z0-9_.:/-]{1,64}");
    private DirectorSkins() {}

    static Map<String,String> capture(Contraption model,BlockPos at) {
        var info=model.getBlocks().get(at);
        if(info==null || !ReplayMaterialCapture.isCopycat(info.state()))return Map.of();
        if(info.nbt()!=null) {
            Map<String,String> out=new LinkedHashMap<>();
            for(var entry:DebrisSkins.read(info.nbt()).entrySet()) {
                if(out.size()>=ReplayMaterialCapture.MAX_PARTS)break;
                if(!KEY.matcher(entry.getKey()).matches())continue;
                String value=NbtUtils.writeBlockState(entry.getValue()).toString();
                if(value.length()<=ReplayMaterialCapture.MAX_STATE_BYTES)out.put(entry.getKey(),value);
            }
            if(!out.isEmpty())return out;
        }
        // Called only on first assembly, never for sampling successive poses.
        if(model.presentBlockEntities==null)return Map.of();
        return ReplayMaterialCapture.capture(info.state(),model.presentBlockEntities.get(at));
    }

    // Old takes omitted Copycat materials. Require a matching hull, exact local footprint and
    // block state at every cell. Never infer paint from a neighbouring block or the tank name.
    static long bind(ClientLevel level,DirectorBody b,long room) {
        boolean incomplete=false;
        for(var cell:b.blocks) {
            if(cell.materials().isEmpty() && cell.state().contains("copycat")) {incomplete=true;break;}
        }
        if(!incomplete)return 0;
        int scanned=0;
        outer:for(var e:level.entitiesForRendering()) {
            if(++scanned>4096)break;
            if(!(e instanceof AbstractContraptionEntity part) || !part.isAlive())continue;
            var model=part.getContraption();
            if(model==null || model.getBlocks().size()!=b.blocks.size())continue;
            var ship=VsPhysics.clientShipAt(level,part.blockPosition());
            if(ship==null || ship.getId()!=b.ship)continue;
            var states=new IdentityHashMap<net.minecraft.world.level.block.state.BlockState,String>();
            for(var cell:b.blocks) {
                var info=model.getBlocks().get(new BlockPos(cell.x(),cell.y(),cell.z()));
                if(info==null || !states.computeIfAbsent(info.state(),s->NbtUtils.writeBlockState(s).toString()).equals(cell.state()))
                    continue outer;
            }
            var cells=new ArrayList<ReplayBlock>(b.blocks.size());
            long used=0;
            int painted=0,needed=0;
            for(var cell:b.blocks) {
                if(cell.materials().isEmpty() && cell.state().contains("copycat")) {
                    needed++;
                    var skin=capture(model,new BlockPos(cell.x(),cell.y(),cell.z()));
                    used+=ReplayMaterialCapture.retainedBytes(skin);
                    DirectorJson.check(used<=room,"炮塔伪装预算");
                    if(!skin.isEmpty()) {
                        painted++;
                        cell=new ReplayBlock(cell.x(),cell.y(),cell.z(),cell.state(),skin);
                    }
                }
                cells.add(cell);
            }
            var mesh=b.mesh;
            b.mesh=new ReplayBody(mesh.id(),mesh.name(),mesh.sizeX(),mesh.sizeY(),mesh.sizeZ(),mesh.facing(),
                    mesh.originOffset(),cells,mesh.appearanceComplete(),mesh.appearanceNote(),mesh.airframeId());
            RadarAddonMod.LOGGER.info("[DirectorLife] mount donor ship={} cells={} skins={}/{}",b.ship,cells.size(),painted,needed);
            return used;
        }
        RadarAddonMod.LOGGER.warn("[DirectorLife] no matching assembly for archived mount ship={} uuid={}",b.ship,b.id);
        return 0;
    }
}
