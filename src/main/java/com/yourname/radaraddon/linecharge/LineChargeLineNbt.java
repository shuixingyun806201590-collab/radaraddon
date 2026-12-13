package com.yourname.radaraddon.linecharge;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** Save format of one line charge (new keys, own SavedData; nothing existing changes). */
public final class LineChargeLineNbt {
    public static final int VERSION=2;
    private LineChargeLineNbt(){}

    public static CompoundTag save(LineChargeLine l){
        CompoundTag n=new CompoundTag();
        n.putInt("v",VERSION);
        n.putUUID("id",l.id);n.putString("dim",l.dimension);n.putLong("fire",l.fireTick);
        n.putDouble("ox",l.ox);n.putDouble("oy",l.oy);n.putDouble("oz",l.oz);n.putDouble("dx",l.dx);n.putDouble("dz",l.dz);
        n.putLong("ship",l.launchShip);if(l.owner!=null)n.putUUID("owner",l.owner);
        n.putInt("state",l.state);n.putInt("cut",l.cut);n.putBoolean("probed",l.probed);
        n.putDouble("probedTo",l.probedTo);n.putDouble("end",l.end);n.putDouble("lastGround",l.lastGround);
        n.putInt("wn",l.windowCount);n.putDouble("wa",l.windowA);n.putDouble("wt",l.windowTop);n.putDouble("wl",l.windowLow);
        long[] pts=new long[l.points*3];
        for(int i=0;i<l.points;i++){pts[i*3]=Double.doubleToLongBits(l.pa[i]);pts[i*3+1]=Double.doubleToLongBits(l.py[i]);pts[i*3+2]=Double.doubleToLongBits(l.pg[i]);}
        n.putLongArray("pts",pts);
        n.putLong("wait",l.waitSince);n.putLong("ready",l.readyTick);n.putLong("blast",l.detonateTick);n.putLong("done",l.doneTick);
        n.putLong("seed",l.seed);n.putUUID("event",l.eventId);
        n.putBoolean("ships",l.shipsDone);n.putBoolean("ghosts",l.ghostsDone);
        n.putInt("bucket",l.bucketCursor);n.putLong("column",l.columnCursor);n.putInt("skipped",l.skippedColumns);
        long[] hit=new long[l.hitEntities.size()*2];int i=0;
        for(UUID u:l.hitEntities){hit[i++]=u.getMostSignificantBits();hit[i++]=u.getLeastSignificantBits();}
        n.putLongArray("hit",hit);
        long[] ships=new long[l.hitShips.size()];i=0;for(long s:l.hitShips)ships[i++]=s;
        n.putLongArray("hitShips",ships);
        n.putLong("launcher",l.launcher);n.putLong("fade",l.fadeTick);   // UR77-2, optional
        if(l.launcherEntity!=null){n.putUUID("launcherEntity",l.launcherEntity);n.putLong("launcherLocal",l.launcherLocal);}
        n.putDouble("climb",l.climb);n.putDouble("range",l.range);n.putBoolean("detached",l.detached);   // UR77-3, optional
        return n;
    }

    /** Null for a record this version cannot read (dropped, never guessed). */
    public static LineChargeLine load(CompoundTag n){
        if(n==null||(n.getInt("v")!=1&&n.getInt("v")!=VERSION)||!n.hasUUID("id")||!n.hasUUID("event"))return null;
        LineChargeLine l=new LineChargeLine();
        l.id=n.getUUID("id");l.dimension=n.getString("dim");l.fireTick=n.getLong("fire");
        l.ox=n.getDouble("ox");l.oy=n.getDouble("oy");l.oz=n.getDouble("oz");l.dx=n.getDouble("dx");l.dz=n.getDouble("dz");
        if(!Double.isFinite(l.ox)||!Double.isFinite(l.oz)||!(Math.abs(Math.hypot(l.dx,l.dz)-1)<1e-3))return null;
        l.launchShip=n.getLong("ship");l.owner=n.hasUUID("owner")?n.getUUID("owner"):null;
        l.state=n.getInt("state");l.cut=n.getInt("cut");l.probed=n.getBoolean("probed");
        if(l.state<LineChargeLine.DEPLOYING||l.state>LineChargeLine.ABORTED)return null;
        l.probedTo=n.getDouble("probedTo");l.end=n.getDouble("end");l.lastGround=n.getDouble("lastGround");
        l.windowCount=n.getInt("wn");l.windowA=n.getDouble("wa");l.windowTop=n.getDouble("wt");l.windowLow=n.getDouble("wl");
        long[] pts=n.getLongArray("pts");
        for(int i=0;i+2<pts.length&&l.points<LineChargeGeometry.MAX_POINTS;i+=3){
            l.pa[l.points]=Double.longBitsToDouble(pts[i]);l.py[l.points]=Double.longBitsToDouble(pts[i+1]);l.pg[l.points]=Double.longBitsToDouble(pts[i+2]);l.points++;
        }
        l.waitSince=n.getLong("wait");l.readyTick=n.getLong("ready");l.detonateTick=n.getLong("blast");l.doneTick=n.getLong("done");
        l.seed=n.getLong("seed");l.eventId=n.getUUID("event");
        l.shipsDone=n.getBoolean("ships");l.ghostsDone=n.getBoolean("ghosts");
        l.bucketCursor=n.getInt("bucket");l.columnCursor=n.getLong("column");l.skippedColumns=n.getInt("skipped");
        long[] hit=n.getLongArray("hit");
        for(int i=0;i+1<hit.length;i+=2)l.hitEntities.add(new UUID(hit[i],hit[i+1]));
        for(long s:n.getLongArray("hitShips"))l.hitShips.add(s);
        l.launcher=n.contains("launcher")?n.getLong("launcher"):Long.MIN_VALUE;l.fadeTick=n.getLong("fade");
        if(n.hasUUID("launcherEntity")&&n.contains("launcherLocal")){l.launcherEntity=n.getUUID("launcherEntity");l.launcherLocal=n.getLong("launcherLocal");}
        if(n.contains("climb")&&Double.isFinite(n.getDouble("climb")))l.climb=n.getDouble("climb");
        if(n.contains("range")){double r=n.getDouble("range");if(r>0&&r<=LineChargeGeometry.RANGE)l.range=r;}
        l.detached=n.getBoolean("detached");
        l.dirty=true;
        return l;
    }
}
