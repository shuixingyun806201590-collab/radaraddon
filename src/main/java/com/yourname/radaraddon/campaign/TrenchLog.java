package com.yourname.radaraddon.campaign;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.state.BlockState;

/** Ordered inverse writes for the operator field only. One entry per successful
 * change, including vegetation cleared before a second write at the same cell. */
final class TrenchLog {
    final List<CampaignVillageWrite> writes=new ArrayList<>();

    void save(CompoundTag tag){
        var palette=new LinkedHashMap<BlockState,Integer>();
        long[] positions=new long[writes.size()];
        int[] ids=new int[writes.size()];
        for(int i=0;i<writes.size();i++){
            var w=writes.get(i);
            positions[i]=w.pos().asLong();
            int a=palette.computeIfAbsent(w.expected(),s->palette.size());
            int b=palette.computeIfAbsent(w.placed(),s->palette.size());
            if(b>65535||a>65535)throw new IllegalStateException("Trench palette overflow");
            ids[i]=(a<<16)|b;
        }
        ListTag states=new ListTag();
        for(var state:palette.keySet())states.add(NbtUtils.writeBlockState(state));
        tag.put("palette",states);
        tag.putLongArray("positions",positions);
        tag.putIntArray("changes",ids);
    }
    void load(CompoundTag tag){
        var palette=new ArrayList<BlockState>();
        for(var raw:tag.getList("palette",Tag.TAG_COMPOUND)){
            var state=NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),(CompoundTag)raw);
            palette.add(!state.hasBlockEntity() && state.getFluidState().isEmpty()
                    && NbtUtils.writeBlockState(state).equals(raw)?state:null);
        }
        long[] pos=tag.getLongArray("positions");
        int[] ids=tag.getIntArray("changes");
        for(int i=0;i<Math.min(ids.length,pos.length);i++){
            int a=ids[i]>>>16,b=ids[i]&65535;
            if(a>=palette.size()||b>=palette.size()||palette.get(a)==null||palette.get(b)==null)continue;
            writes.add(new CampaignVillageWrite(BlockPos.of(pos[i]),palette.get(a),palette.get(b),false));
        }
    }
}
