package com.yourname.radaraddon.campaign;

import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.data.schematic.AISchematic;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;
import net.minecraft.server.level.ServerLevel;
import java.util.ArrayList;

/** One bounded server-thread lane per campaign. All retained work is disposable:
 * no tickets, hulls, drop suppression, live devices, world references or save data. */
final class AircraftStaging {
    private static final int MAX_JOBS=6, MAX_LAYOUTS=6;
    private final ArrayList<Job> jobs = new ArrayList<>();
    private final ArrayList<Plan> plans = new ArrayList<>();
    private int cursor;

    private static final class Plan {
        final AISchematic source;
        AircraftLayout.Compiler compiler;
        AircraftLayout layout;
        boolean failed;
        long used;
        Plan(AISchematic source) { this.source=source; }
        void fail() { failed=true; compiler=null; layout=null; }
    }

    static final class Job implements AssemblySlices.Work {
        final CampaignUnit unit;
        final String name;
        final SchematicKey key;
        final Plan plan;
        final AssemblySlices slices = new AssemblySlices(System::nanoTime);
        final long created;
        long requested;
        boolean urgent, done;
        AircraftLayout.Batch batch;
        Job(CampaignUnit u,SchematicKey key,Plan plan,long now) {
            unit=u; name=u.blueprint; this.key=key; this.plan=plan; created=requested=now;
        }
        AircraftLayout layout() { return plan.layout; }
        public boolean step() throws ReflectiveOperationException {
            if (plan.layout==null) {
                if (plan.compiler==null) plan.compiler=new AircraftLayout.Compiler(plan.source);
                else if (plan.compiler.step()) {
                    plan.layout=plan.compiler.result;
                    plan.compiler=null;
                }
                return false;
            }
            if (batch==null) batch=new AircraftLayout.Batch(plan.layout);
            return batch.step();
        }
    }

    void forecast(CampaignUnit u,long now) {
        if (jobs.size()>=MAX_JOBS || DhGroundMemoryGuard.emergency() || !CampaignFlightRuntime.fixed(u)
                || AIServer.SCHEMATICS_MANAGER==null || u.blueprint==null) return;
        int sep=u.blueprint.indexOf(':');
        if (sep<1) return;
        var key=new SchematicKey(u.blueprint.substring(0,sep),u.blueprint.substring(sep+1));
        AISchematic source=AIServer.SCHEMATICS_MANAGER.getLoaded(key);
        if (source!=null) request(u,key,source,now,false);
    }

    Job request(CampaignUnit u,SchematicKey key,AISchematic source,long now,boolean urgent) {
        Job victim=null;
        for (Job job:jobs) {
            if (job.unit==u) {
                if (job.plan.source==source && job.name.equals(u.blueprint)) {
                    job.requested=now;
                    job.urgent|=urgent;
                    return job;
                }
                victim=job;
                break;
            }
            if (!job.urgent) victim=job;
        }
        if (jobs.size()>=MAX_JOBS && (victim==null || !urgent)) return null;
        if (jobs.size()>=MAX_JOBS || (victim!=null && victim.unit==u)) jobs.remove(victim);
        Plan plan=null, oldest=null;
        for (Plan entry:plans) {
            if (entry.source==source) { plan=entry; break; }
            if (!busy(entry) && (oldest==null || entry.used<oldest.used)) oldest=entry;
        }
        if (plan==null) {
            if (plans.size()>=MAX_LAYOUTS && !plans.remove(oldest)) return null;
            plans.add(plan=new Plan(source));
        }
        plan.used=now;
        Job job=new Job(u,key,plan,now);
        job.urgent=urgent;
        job.done=plan.failed;
        jobs.add(job);
        return job;
    }

    private boolean busy(Plan p) {
        for (Job job:jobs) if (job.plan==p) return true;
        return false;
    }

    // Avoid re-running lease, clearance and hull selection on every unfinished slice.
    // Do not keep a remote/abandoned request alive just because it was polled.
    boolean preparing(CampaignUnit u) {
        for (Job j:jobs) if (j.unit==u && j.urgent && !j.done && j.name.equals(u.blueprint)) return true;
        return false;
    }

    void consume(Job job,long now) {
        jobs.remove(job);
        job.plan.used=now;
    }

    void invalidate(AISchematic source) {
        for (Plan plan:plans) if (plan.source==source) plan.fail();
        jobs.removeIf(job->job.plan.source==source);
    }

    void tick(ServerLevel level,CampaignSavedData data) {
        long now=data.clock;
        if (jobs.isEmpty() && plans.isEmpty()) return;
        boolean emergency=DhGroundMemoryGuard.emergency();
        boolean urgent=false;
        for (int i=jobs.size()-1;i>=0;i--) {
            Job j=jobs.get(i);
            CampaignUnit u=j.unit;
            if (data.units.get(u.id)!=u || !u.alive() || u.shipId!=0 || !"VIRTUAL".equals(u.representation)
                    || !j.name.equals(u.blueprint) || now-j.requested>120 || (emergency && !j.urgent)
                    || AIServer.SCHEMATICS_MANAGER==null || AIServer.SCHEMATICS_MANAGER.getLoaded(j.key)!=j.plan.source) {
                jobs.remove(i);
                continue;
            }
            if (j.plan.failed) { j.done=true; j.batch=null; }
            urgent|=j.urgent && !j.done;
        }
        if (emergency || now%100==0) plans.removeIf(p->!busy(p) && (emergency || p.compiler!=null || now-p.used>1200));
        if (jobs.isEmpty()) return;
        boolean hot=emergency || level.getServer().getAverageTickTime()>42f
                || com.yourname.radaraddon.world.FlightWorkPressure.level()>0;
        long budget=Math.min(CampaignBudget.remaining()/2,hot ? 350_000L : 1_500_000L);
        if (!urgent && (hot || budget<100_000L)) return;
        if (budget<100_000L) {
            if (now%4!=0) return;
            budget=100_000L;
        }
        for (int i=0;i<jobs.size();i++) {
            if (cursor>=jobs.size()) cursor=0;
            Job j=jobs.get(cursor++);
            if (j.done || (urgent && !j.urgent)) continue;
            try {
                j.done=j.slices.run(j,budget,hot?128:512);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                j.plan.fail();
                j.done=true;
                j.batch=null;
                RadarAddonMod.LOGGER.warn("[Assembly89] {} staging rejected before claim, compatibility repair",j.name,e);
            }
            return;
        }
    }
}
