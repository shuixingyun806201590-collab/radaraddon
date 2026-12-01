package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** A user-selected set of actual weapons: each keeps its own limits, chamber, cadence and launch validation. */
public final class CrewWeaponGroup implements CrewGunBackend {
    private final List<CrewGunBackend> weapons;
    private final boolean sequential;
    private int next;
    public CrewWeaponGroup(List<CrewGunBackend> weapons) { this(weapons,false); }
    public CrewWeaponGroup(List<CrewGunBackend> weapons,boolean sequential) {
        if(weapons.isEmpty()) throw new IllegalArgumentException("Empty weapon group");
        this.weapons=List.copyOf(weapons);this.sequential=sequential;
    }
    private CrewGunBackend primary() { return weapons.get(0); }
    public CrewGunBackend primaryWeapon() { return primary().primaryWeapon(); }
    public com.yourname.radaraddon.crew.backend.CrewRackTarget optical(ServerLevel l,Object s) { return primary().optical(l,s); }
    public boolean present(ServerLevel l,Object s) { return weapons.stream().anyMatch(w->w.present(l,s)); }
    public boolean directCrewControl() { return true; }
    public boolean automaticFire() { return weapons.stream().allMatch(CrewGunBackend::automaticFire); }
    public boolean automaticFire(ServerLevel l,Object s) { return weapons.stream().allMatch(w->w.automaticFire(l,s)); }
    public boolean simpleAmmo(ServerLevel l,Object s) { return primary().simpleAmmo(l,s); }
    public CrewWeaponTools tools(ServerLevel l,Object s) { return primary().tools(l,s); }
    public void tool(ServerLevel l,Object s,int action) { primary().tool(l,s,action); }
    public CrewWeaponTarget target(ServerLevel l,Object s) { return primary().target(l,s); }
    public void target(ServerLevel l,Object s,Vec3 point) { primary().target(l,s,point); }
    public CrewWeaponProfile profile(ServerLevel l,Object s) { return primary().profile(l,s); }
    public void profile(ServerLevel l,Object s,int choice) { primary().profile(l,s,choice); }
    public int owner(ServerLevel l,Object s) {
        int owner=CrewGunRules.OWNER_FREE;
        for(var w:weapons) if(w.present(l,s)) owner=Math.max(owner,w.owner(l,s));
        return owner;
    }
    public Vec3 sightLocal(ServerLevel l,Object s) { return primary().sightLocal(l,s); }
    public CrewGunOptics optics(ServerLevel l,Object s) { return primary().optics(l,s); }
    public void aim(ServerLevel l,Object s,Vec3 p,long tick) { for(var w:weapons) if(w.present(l,s)) w.aim(l,s,p,tick); }
    public void aim(ServerLevel l,Object s,Vec3 p,double[] vel,long tick) { for(var w:weapons) if(w.present(l,s)) w.aim(l,s,p,vel,tick); }
    public boolean fire(ServerLevel l,Object s,long tick) {
        if(firePending(l,s)) return false;
        boolean fired=false;
        if(sequential) {
            for(int i=0;i<weapons.size();i++) {
                int at=(next+i)%weapons.size();var w=weapons.get(at);
                if(w.present(l,s) && w.readout(l,s).ready()) {
                    if(w.fire(l,s,tick)) { next=(at+1)%weapons.size();return true; }
                    if(w.firePending(l,s)) return false;
                }
            }
            return false;
        }
        for(var w:weapons) if(w.present(l,s) && w.readout(l,s).ready()) fired=w.fire(l,s,tick)||fired;
        return fired;
    }
    public boolean firePending(ServerLevel l,Object s) { return weapons.stream().anyMatch(w->w.firePending(l,s)); }
    public boolean pollFire(ServerLevel l,Object s,long tick) {
        boolean fired=false;
        for(int i=0;i<weapons.size();i++) if(weapons.get(i).pollFire(l,s,tick)) {
            fired=true;
            if(sequential) next=(i+1)%weapons.size();
        }
        return fired;
    }
    public int[] rounds(ServerLevel l,Object s,long tick) { return primary().rounds(l,s,tick); }
    // Ammo HUD/counts refer to the first member. Each other weapon keeps its own selected round and ram lock.
    public void he(ServerLevel l,Object s,boolean he) { primary().he(l,s,he); }
    public boolean supportsAmmoSelection(ServerLevel l,Object s) { return primary().supportsAmmoSelection(l,s); }
    public boolean selectedHe(ServerLevel l,Object s) { return primary().selectedHe(l,s); }
    public boolean ammoLocked(ServerLevel l,Object s) { return primary().ammoLocked(l,s); }
    public CrewGunReadout readout(ServerLevel l,Object s) {
        if(firePending(l,s)) return new CrewGunReadout(false,true,false,CrewGunRules.R_RELOADING);
        boolean ready=weapons.stream().anyMatch(w->w.present(l,s)&&w.readout(l,s).ready());
        var p=primary().readout(l,s);
        return ready?new CrewGunReadout(true,true,p.he(),0,p.shotKnown()):p;
    }
    public double aimErrorDeg(ServerLevel l,Object s) { return primary().aimErrorDeg(l,s); }
    public double maxRange(ServerLevel l,Object s) { return primary().maxRange(l,s); }
    public boolean pitchHeld(ServerLevel l,Object s) { return primary().pitchHeld(l,s); }
    public boolean zero(ServerLevel l,Object s,int range) { return primary().zero(l,s,range); }
    public BlockPos heldMount(ServerLevel l,Object s) { return primary().heldMount(l,s); }
    public boolean ownsMount(ServerLevel l,Object s,BlockPos p) { return weapons.stream().anyMatch(w->w.ownsMount(l,s,p)); }
    public void take(ServerLevel l,Object s,long tick) { for(var w:weapons) if(w.present(l,s)) w.take(l,s,tick); }
    public void release(ServerLevel l,Object s,long tick,boolean stop) { for(var w:weapons) w.release(l,s,tick,stop); }
    public void letGo(ServerLevel l,Object s,long tick) { for(var w:weapons) w.letGo(l,s,tick); }
    public void forget(long id) { for(var w:weapons) w.forget(id); }
    public void clear() { for(var w:weapons) w.clear(); }
}
