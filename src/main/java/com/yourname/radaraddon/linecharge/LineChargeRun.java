package com.yourname.radaraddon.linecharge;

import java.util.List;

/**
 * Advances one line charge by one server tick. Pure: the level is reached only through LineChargeWorld, all
 * progress lives in LineChargeLine (saved), so a reload resumes at the stored cursor and never repeats a hit.
 */
public final class LineChargeRun {
    private LineChargeRun(){}

    /** @return true when the record can be dropped. */
    public static boolean step(LineChargeLine line,LineChargeWorld world,LineChargeBudget budget,long now){
        if(line.fadeTick>0)return now-line.fadeTick>LineChargeGeometry.FADE_TICKS;   // fading out: nothing more happens, then it is dropped
        switch(line.state){
            case LineChargeLine.DEPLOYING -> deploy(line,world,budget,now);
            case LineChargeLine.READY -> {
                if(now>=line.detonateTick){
                    if(line.end<LineChargeGeometry.CHARGE_START+1){line.state=LineChargeLine.ABORTED;line.doneTick=now;line.dirty=true;}
                    else{line.state=LineChargeLine.DETONATING;line.dirty=true;world.announceBlast(line);}
                }
            }
            case LineChargeLine.DETONATING -> detonate(line,world,budget,now);
            case LineChargeLine.SETTLING -> settle(line,world,budget,now);
            default -> {if(now-line.doneTick>LineChargeGeometry.LINGER_TICKS){line.fadeTick=now;line.dirty=true;}}
        }
        return false;
    }

    static double nextProbe(LineChargeLine line){
        return line.probedTo<LineChargeGeometry.PROBE_START?LineChargeGeometry.PROBE_START:line.probedTo+LineChargeGeometry.PROBE_STEP;
    }

    static void deploy(LineChargeLine line,LineChargeWorld world,LineChargeBudget budget,long now){
        if(!line.probed){
            while(true){
                double a=nextProbe(line);
                if(a>line.range+1e-9){finishProbing(line);break;}
                if(!budget.takeTerrain())break;
                double g=world.ground(line.x(a),line.z(a),line.lastGround,line.launchShip);
                if(Double.isNaN(g)){
                    // Unknown chunk: wait for it, never assume flat ground or force-load the path.
                    if(line.waitSince==0)line.waitSince=Math.max(1,now);
                    if(now-line.waitSince>LineChargeGeometry.UNKNOWN_WAIT_TICKS)cut(line,LineChargeLine.CUT_UNKNOWN);
                    break;
                }
                line.waitSince=0;
                if(LineChargeGeometry.blocked(line.lastGround,g)){cut(line,LineChargeLine.CUT_OBSTACLE);break;}
                line.probe(a,g);
            }
        }
        if(line.probed&&LineChargeGeometry.laid(now-line.fireTick)>=line.end-1e-9){
            line.state=LineChargeLine.READY;line.readyTick=now;
            line.detonateTick=Math.max(line.fireTick+LineChargeGeometry.DETONATE_TICKS,now+(LineChargeGeometry.DETONATE_TICKS-LineChargeGeometry.ARRIVE_TICKS));
            line.dirty=true;
        }
    }
    private static void finishProbing(LineChargeLine line){
        line.flush();
        line.addPoint(line.range,line.lastGround,line.lastGround);
        line.end=line.range;line.probed=true;line.dirty=true;
    }
    /**
     * UR77-3 (user 10-28 "绳索…悬停在空中…当vs实体走开后"): the ship carried the bay away, so the rope's first point (it was the
     * bay's exit, in world coordinates) drops to the ground under it. False (try again later) when that ground is unknown.
     */
    public static boolean detach(LineChargeLine line,double ground){
        if(line.detached)return true;
        if(!Double.isFinite(ground)||line.points==0)return false;
        line.py[0]=ground;line.pg[0]=ground;line.detached=true;line.dirty=true;
        return true;
    }
    /**
     * Its launcher was broken (UR77-2, user 10-26 "发射方块挖掘后这个线还在"): a rope not yet fired off is disarmed, and a laid or
     * spent rope fades out now. A blast already running finishes and then fades after the usual linger.
     */
    public static void orphan(LineChargeLine line,long now){
        if(line.fadeTick>0||line.state==LineChargeLine.DETONATING||line.state==LineChargeLine.SETTLING)return;
        if(line.state<LineChargeLine.DETONATING){line.state=LineChargeLine.ABORTED;line.doneTick=now;}
        line.fadeTick=Math.max(1,now);line.dirty=true;
    }
    /** Stop where the rope was last verified (a wall, or a chunk that never loaded); the charged part still fires. */
    static void cut(LineChargeLine line,int reason){
        line.flush();
        line.cut=reason;line.end=line.probedTo;line.probed=true;line.waitSince=0;line.dirty=true;
    }

    static void detonate(LineChargeLine line,LineChargeWorld world,LineChargeBudget budget,long now){
        double[] b=line.bounds();
        double lowY=Double.MAX_VALUE,highY=-Double.MAX_VALUE;
        for(int i=0;i<line.points;i++){lowY=Math.min(lowY,Math.min(line.py[i],line.pg[i]));highY=Math.max(highY,line.py[i]);}
        lowY-=LineChargeGeometry.BELOW;highY+=LineChargeGeometry.ABOVE;
        if(!line.shipsDone){
            for(LineChargeTarget ship:world.ships(b[0],lowY,b[1],b[2],highY,b[3])){
                if(ship.id<=0||ship.id==line.launchShip||line.hitShips.contains(ship.id))continue;
                double a=LineChargeGeometry.nearestToBox(line,ship.minX,ship.minY,ship.minZ,ship.maxX,ship.maxY,ship.maxZ);
                if(Double.isNaN(a))continue;
                line.rememberShip(ship.id);
                world.punchShip(line,ship,line.x(a),line.ropeY(a),line.z(a));
            }
            line.shipsDone=true;
        }
        if(!line.ghostsDone){
            for(LineChargeTarget mine:world.ghostMines(b[0],b[1],b[2],b[3]))if(inCorridor(line,mine)>=0)world.clearGhostMine(line,mine);
            line.ghostsDone=true;
        }
        double front=LineChargeGeometry.front(now-line.detonateTick,line.end);
        int total=line.buckets();
        while(line.bucketCursor<total){
            double a0=LineChargeGeometry.CHARGE_START+line.bucketCursor*LineChargeGeometry.BUCKET;
            if(a0>front)break;
            if(!budget.takeBucket())break;
            double a1=Math.min(line.end,a0+LineChargeGeometry.BUCKET),m=LineChargeGeometry.HALF_WIDTH+2;
            double y0=Math.min(line.ropeY(a0),line.ropeY(a1)),y1=Math.max(line.ropeY(a0),line.ropeY(a1));
            for(int i=0;i<line.points;i++)if(line.pa[i]>=a0&&line.pa[i]<=a1){y0=Math.min(y0,Math.min(line.py[i],line.pg[i]));y1=Math.max(y1,line.py[i]);}
            List<LineChargeTarget> found=world.targets(Math.min(line.x(a0),line.x(a1))-m,y0-LineChargeGeometry.BELOW-2,Math.min(line.z(a0),line.z(a1))-m,
                Math.max(line.x(a0),line.x(a1))+m,y1+LineChargeGeometry.ABOVE,Math.max(line.z(a0),line.z(a1))+m);
            for(LineChargeTarget t:found){
                double lat=inCorridor(line,t);
                if(lat<0||t.uuid==null||line.hitEntities.contains(t.uuid))continue;
                line.rememberEntity(t.uuid);
                if(t.kind==LineChargeTarget.NAVAL_MINE)world.clearNavalMine(line,t);
                else world.damage(line,t,LineChargeGeometry.damage(lat));
            }
            line.bucketCursor++;
        }
        if(line.bucketCursor>=total&&front>=line.end-1e-9){line.state=LineChargeLine.SETTLING;line.dirty=true;}
    }

    /** Horizontal distance from the charged rope (box edge, not centre), or -1 outside the corridor. */
    static double inCorridor(LineChargeLine line,LineChargeTarget t){
        double a=LineChargeGeometry.along(line.ox,line.oz,line.dx,line.dz,t.x,t.z);
        double reach=t.halfWidth;
        if(a<LineChargeGeometry.CHARGE_START-reach||a>line.end+reach)return -1;
        double lat=Math.max(0,LineChargeGeometry.lateral(line.ox,line.oz,line.dx,line.dz,t.x,t.z)-reach);
        if(lat>LineChargeGeometry.HALF_WIDTH)return -1;
        double v=t.y-line.ropeY(Math.max(LineChargeGeometry.CHARGE_START,Math.min(line.end,a)));
        if(v<-LineChargeGeometry.BELOW-1||v>LineChargeGeometry.ABOVE)return -1;
        return lat;
    }

    /** Integer block columns of the charged corridor: {x0,z0,width,depth} of the box the cursor walks. */
    static long[] columnBox(LineChargeLine line){
        double s=LineChargeGeometry.CHARGE_START,e=line.end,w=LineChargeGeometry.HALF_WIDTH;
        double px=-line.dz,pz=line.dx;
        double[] xs={line.x(s)+px*w,line.x(s)-px*w,line.x(e)+px*w,line.x(e)-px*w};
        double[] zs={line.z(s)+pz*w,line.z(s)-pz*w,line.z(e)+pz*w,line.z(e)-pz*w};
        double minX=Double.MAX_VALUE,maxX=-Double.MAX_VALUE,minZ=Double.MAX_VALUE,maxZ=-Double.MAX_VALUE;
        for(int i=0;i<4;i++){minX=Math.min(minX,xs[i]);maxX=Math.max(maxX,xs[i]);minZ=Math.min(minZ,zs[i]);maxZ=Math.max(maxZ,zs[i]);}
        long x0=(long)Math.floor(minX)-1,z0=(long)Math.floor(minZ)-1;
        return new long[]{x0,z0,(long)Math.floor(maxX)+2-x0,(long)Math.floor(maxZ)+2-z0};
    }
    /** Along-track distance of a block column's centre when it lies in the charged corridor, else NaN. */
    static double columnAlong(LineChargeLine line,long x,long z){
        double cx=x+.5,cz=z+.5;
        double a=LineChargeGeometry.along(line.ox,line.oz,line.dx,line.dz,cx,cz);
        if(a<LineChargeGeometry.CHARGE_START||a>line.end)return Double.NaN;
        if(LineChargeGeometry.lateral(line.ox,line.oz,line.dx,line.dz,cx,cz)>LineChargeGeometry.HALF_WIDTH)return Double.NaN;
        return a;
    }

    /** Worst case block reads of one column (surface search 8, obstacles 2, ground layer 2, ships' cells 6); a column starts only when this fits. */
    public static final int COLUMN_COST=18;

    static void settle(LineChargeLine line,LineChargeWorld world,LineChargeBudget budget,long now){
        long[] box=columnBox(line);
        long total=box[2]*box[3];
        while(line.columnCursor<total){
            if(!budget.takeScan())return;
            long x=box[0]+line.columnCursor/box[3],z=box[1]+line.columnCursor%box[3];
            double a=columnAlong(line,x,z);
            if(Double.isNaN(a)){line.columnCursor++;continue;}
            if(budget.blocks()<COLUMN_COST||budget.terrain()<=0)return;
            budget.takeTerrain();
            int used=world.column(line,(int)x,(int)z,line.ropeY(a),line.groundY(a));
            if(used<0){
                if(line.waitSince==0)line.waitSince=Math.max(1,now);
                if(now-line.waitSince<=LineChargeGeometry.UNKNOWN_WAIT_TICKS)return;
                // Never loaded in time: left untouched, no forced load. The wait is not restarted, so the rest of an
                // unloaded stretch is skipped at once instead of waiting again column by column.
                line.skippedColumns++;line.columnCursor++;
                continue;
            }
            budget.spendBlocks(used);
            line.waitSince=0;line.columnCursor++;
        }
        line.state=LineChargeLine.DONE;line.doneTick=now;line.dirty=true;
    }
}
