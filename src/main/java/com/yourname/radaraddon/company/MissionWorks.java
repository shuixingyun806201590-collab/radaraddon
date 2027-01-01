package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.CampaignChunks;
import com.yourname.radaraddon.campaign.DailySites;
import com.yourname.radaraddon.campaign.DailyWorksDesign;
import com.yourname.radaraddon.campaign.DailySpawnBudget;
import com.yourname.radaraddon.campaign.DailyDefense;
import com.yourname.radaraddon.campaign.DailyTrenchSite;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.dhground.DhGroundServer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/** A replacement at a former mission position belongs to its builder. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class MissionWorks {
    private MissionWorks() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel l) || !VS2ReflectionHelper.isLiveMinecraftLevel(l)
                || l != l.getServer().overworld()) return;
        var data = CompanySavedData.get(l);
        if (data.ledgers.isEmpty()) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (var old : multi.getReplacedBlockSnapshots()) replaced(data,old.getPos());
        } else replaced(data,event.getPos());
    }

    static void replaced(CompanySavedData data, BlockPos pos) {
        for (var b:data.ledgers.values()) {
            if (Math.abs(b.x-pos.getX())>DailySites.WORK_RADIUS || Math.abs(b.z-pos.getZ())>DailySites.WORK_RADIUS) continue;
            for (var r:b.records) {
                if (r.mobile()) continue;
                if (r.state==MissionEntityState.PENDING && b.retired<0 && !b.failed) {
                    var reserved=r.memory.getList("reserved",Tag.TAG_LONG);
                    var key=LongTag.valueOf(pos.asLong());
                    if (!reserved.contains(key)) {
                        if (reserved.size()>=1024) b.failed=true;
                        else {
                            reserved.add(key);
                            r.memory.put("reserved",reserved);
                        }
                        data.setDirty();
                    }
                }
                boolean trench=r.role.equals("CAS_TRENCH");
                int rx=trench?MissionTrench.HALF:DailyWorksDesign.radius(r.role);
                int rz=trench?-MissionTrench.FRONT:DailyWorksDesign.radiusZ(r.role);
                if (Math.abs(r.root().getX()-pos.getX())<=rx && Math.abs(r.root().getZ()-pos.getZ())<=rz
                        && MissionWorkJournal.replaced(r.memory,pos.asLong())) data.setDirty();
            }
        }
    }

    static boolean deploy(ServerLevel level, MissionSpawnLedger b, MissionEntityRecord r) {
        if (r.state!=MissionEntityState.PENDING) return true;
        var budget=MissionWorkBudget.at(level.getGameTime());
        if (!budget.available()) return false;
        return DailySpawnBudget.place(level,r.role,()->{
            var site=DailyTrenchSite.at(level);
            CompanySavedData.get(level).setDirty();
            if (!build(site,b,r,budget)) return false;
            if (DailyWorksDesign.battery(r.role)) {
                // Keep the equipment's own multiblock install atomic and separate from earthwork.
                if (budget.writes>0 || !budget.available()) return false;
                budget.writes=MissionWorkBudget.WRITES;
                if (!DailyDefense.install(level,r)) {
                    reject(r);
                    return false;
                }
            }
            r.observe(MissionEntityState.SPAWNED,1);
            r.work=null;
            r.memory.remove("reserved");
            r.memory.remove("sample");
            DhGroundServer.missionPatch(level,r.root().getX(),r.root().getZ());
            return true;
        });
    }

    static boolean build(DailyTrenchSite site, MissionSpawnLedger b, MissionEntityRecord r, MissionWorkBudget budget) {
        if (r.work==null) {
            // An interrupted write (also after loading a save) must drain before trying another site.
            if (r.memory.contains("placed")) {
                if (!rollback(site,r,budget)) return false;
                r.pos=r.targetPos;
                r.memory.remove("placed");
                r.memory.remove("workPalette");
                r.memory.remove(MissionTrench.SEATS);
            }
            int sample=r.memory.getInt("sample");
            while (r.work==null && budget.available()) {
                if (sample>=DailySites.SITE_SAMPLES) { b.failed=true; return false; }
                BlockPos at=DailySites.candidate(b,r,sample);
                if (at!=null) r.work=new MissionWorkPlan(r,at);
                else r.memory.putInt("sample",++sample);
            }
            if (r.work==null) return false;
        }
        int status=r.work.step(site,budget);
        if (status==MissionWorkPlan.BLOCKED) reject(r);
        return status==MissionWorkPlan.DONE;
    }

    private static void reject(MissionEntityRecord r) {
        r.work=null;
        r.memory.putInt("sample",1+r.memory.getInt("sample"));
    }

    static void inspect(ServerLevel level,MissionEntityRecord r) {
        if (r.dead() || r.mobile() || r.state==MissionEntityState.PENDING) return;
        BlockState component = DailyDefense.state(r.role);
        if (component!=null) {
            if (!CampaignChunks.loaded(level,r.root())) { r.observe(MissionEntityState.UNLOADED_ALIVE,0); return; }
            var be = level.getBlockEntity(r.root());
            if (be!=null && be.getBlockState().is(component.getBlock()) && be.getPersistentData().hasUUID("DailyUnit")
                    && r.recordId.equals(be.getPersistentData().getUUID("DailyUnit"))) r.observe(MissionEntityState.SPAWNED,r.health);
            else r.observe(MissionEntityState.DESTROYED,0);
            return;
        }
        if (r.memory.contains("workPalette")) {
            // Trench objectives count its defenders. For buildings use the campaign's
            // core and stratified body samples, never thousands of paving/fill blocks.
            if (r.role.equals("CAS_TRENCH")) return;
            if (!CampaignChunks.loaded(level,r.root())) {
                r.observe(MissionEntityState.UNLOADED_ALIVE,0);
                return;
            }
            boolean destroyed=DailyWorksDesign.destroyed(level,r.role,r.root());
            r.observe(destroyed?MissionEntityState.DESTROYED:MissionEntityState.SPAWNED,1);
            return;
        }
        // Existing missions with the original small sites keep their old objective.
        var log=r.memory.getList("placed", Tag.TAG_COMPOUND);
        int total=0,standing=0;
        for (var entry:log) {
            CompoundTag t=(CompoundTag)entry;
            var pos=BlockPos.of(t.getLong("pos"));
            if (!CampaignChunks.loaded(level,pos)) { r.observe(MissionEntityState.UNLOADED_ALIVE,0); return; }
            if (pos.getY()<r.root().getY()) continue;
            total++;
            if (!t.getBoolean("replaced") && net.minecraft.core.registries.BuiltInRegistries.BLOCK
                    .getKey(level.getBlockState(pos).getBlock()).toString().equals(t.getString("type"))) standing++;
        }
        if (total<1) return;
        float hp=(float)standing/total;
        r.observe(hp<=.70f?MissionEntityState.DESTROYED:MissionEntityState.SPAWNED,hp);
    }

    /** Both initial sentries and later replacements use the installed location, not the requested origin. */
    public static BlockPos trenchSeat(ServerLevel l, UUID mission, int slot, int probe) {
        var ledger=CompanySavedData.get(l).ledgers.get(mission);
        if (ledger==null) return null;
        return trenchSeat(ledger,slot,probe);
    }

    static BlockPos trenchSeat(MissionSpawnLedger ledger, int slot, int probe) {
        int side=(slot+probe)&1;
        for (var r:ledger.records) if (r.role.equals("CAS_TRENCH") && side--==0) {
            long[] seats=r.memory.getLongArray(MissionTrench.SEATS);
            if (seats.length==0) return null;
            return BlockPos.of(seats[Math.floorMod(3*(slot/2)+probe/2,seats.length)]);
        }
        return null;
    }

    static boolean rollback(DailyTrenchSite site,MissionEntityRecord r,MissionWorkBudget budget) {
        r.work=null;
        if (r.undo==null) r.undo=new MissionWorkJournal(r.memory);
        if (!r.undo.rollback(site,budget)) return false;
        r.undo=null;
        return true;
    }

    static boolean remove(ServerLevel l,MissionEntityRecord r) {
        var budget=MissionWorkBudget.at(l.getGameTime());
        if (!budget.available()) return false;
        if (DailyWorksDesign.battery(r.role) && r.state!=MissionEntityState.PENDING
                && !r.memory.getBoolean("disarmed")) {
            if (budget.writes>0) return false;
            for(int dx=-8;dx<=8;dx+=8) for(int dz=-8;dz<=8;dz+=8)
                if (!CampaignChunks.loaded(l,r.root().offset(dx,0,dz))) return false;
            budget.writes=MissionWorkBudget.WRITES;
            DailyDefense.remove(l,r);
            r.memory.putBoolean("disarmed",true);
            CompanySavedData.get(l).setDirty();
            return false;
        }
        CompanySavedData.get(l).setDirty();
        if (!rollback(DailyTrenchSite.at(l),r,budget)) return false;
        DhGroundServer.missionPatch(l,r.root().getX(),r.root().getZ());
        return true;
    }
}
