package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

/** Session adapter over real loaded seat BEs. Each replica is rebased to that seat; no global ship-id save table. */
public final class CrewArmamentStore {
    public CrewWeaponConfig config;
    public final CrewWeaponFrame frame;
    private final Map<BlockPos,CrewSeatBlockEntity> synced=new HashMap<>();
    private final Map<BlockPos,CrewWeaponFrame> syncedFrames=new HashMap<>();
    private long syncedAt=Long.MIN_VALUE/2;
    private boolean dirty=true;
    private CrewArmamentStore(CrewWeaponConfig config,CrewWeaponFrame frame) { this.config=config;this.frame=frame; }
    private static List<CrewSeatBlockEntity> seats(ServerLevel level,Object ship) {
        var result=new ArrayList<CrewSeatBlockEntity>();
        if(!VsPhysics.isLiveLevel(level)) return result;
        CrewShipScan.forEach(level,ship,be->{
            if(be instanceof CrewSeatBlockEntity seat && !be.isRemoved() && CrewBoarding.crewSeat(level,be.getBlockPos())) result.add(seat);
        });
        result.sort(Comparator.comparing(CrewSeatBlockEntity::getBlockPos));return result;
    }
    public static CrewWeaponFrame frame(CrewSeatBlockEntity seat) {
        var state=seat.getBlockState();
        return new CrewWeaponFrame(seat.getBlockPos(),state.hasProperty(CrewSeatBlock.FACING)?state.getValue(CrewSeatBlock.FACING):Direction.NORTH);
    }
    public static CrewArmamentStore load(ServerLevel level,Object ship,BlockPos fallback) {
        var seats=seats(level,ship);CrewSeatBlockEntity chosen=null;long newest=-1;
        for(var seat:seats) {
            var tag=seat.armament();
            if(CrewWeaponConfig.readable(tag.getInt("Version")) && tag.getLong("Revision")>newest) {
                newest=tag.getLong("Revision");chosen=seat;
            }
        }
        if(chosen==null && !seats.isEmpty()) chosen=seats.get(0);
        var config=chosen==null?new CrewWeaponConfig():CrewWeaponConfig.read(chosen.armament());config.ensureGroup();
        return new CrewArmamentStore(config,chosen==null?new CrewWeaponFrame(fallback,Direction.NORTH):frame(chosen));
    }
    public CrewWeaponRef ref(CrewWeaponMount mount) { return CrewWeaponRef.of(mount,frame); }
    public void changed() { config.revision++;dirty=true; }
    public void apply(CrewWeaponInventory inventory) {
        boolean missing=config.selected==null;config.apply(inventory,frame);
        if(missing && config.selected!=null) changed();
    }
    public void refresh(ServerLevel level,Object ship,long now) {
        syncedAt=Long.MIN_VALUE/2;sync(level,ship,now);
    }
    public void sync(ServerLevel level,Object ship,long now) {
        if(!dirty && now-syncedAt<20) return;
        var seats=seats(level,ship);var live=new HashSet<BlockPos>();
        // A newer replica may arrive after a chunk was unavailable when this session began.
        for(var seat:seats) {
            var tag=seat.armament();
            if(CrewWeaponConfig.readable(tag.getInt("Version")) && tag.getLong("Revision")>config.revision) {
                config=CrewWeaponConfig.read(tag).rebase(frame(seat),frame);dirty=true;
            }
        }
        for(var seat:seats) {
            live.add(seat.getBlockPos());
            if(seat.armament().getInt("Version")>CrewWeaponConfig.VERSION) continue;
            if(dirty || synced.get(seat.getBlockPos())!=seat || !frame(seat).equals(syncedFrames.get(seat.getBlockPos()))) {
                var seatFrame=frame(seat);CompoundTag tag=config.rebase(frame,seatFrame).save();
                tag.putString("Forward",seatFrame.forward().getName());seat.setArmament(tag);
                synced.put(seat.getBlockPos(),seat);
                syncedFrames.put(seat.getBlockPos(),seatFrame);
            }
        }
        synced.keySet().retainAll(live);syncedFrames.keySet().retainAll(live);dirty=false;syncedAt=now;
    }
}
