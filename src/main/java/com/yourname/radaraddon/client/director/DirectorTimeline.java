package com.yourname.radaraddon.client.director;

import com.google.gson.stream.JsonReader;
import com.yourname.radaraddon.client.observer.replay.*;
import java.io.IOException;
import java.util.*;
import static com.yourname.radaraddon.client.director.DirectorJson.check;

/** Immutable after load. Rewinding or skipping cameras never requires mutable ship state. */
final class DirectorTimeline {
    static final int MAX_BODIES=96, MAX_CELLS=16384, MAX_BYTES=4194304, MAX_POSES=196608;
    private final Map<String,Integer> deaths=new HashMap<>();
    private final Set<Long> affected=new HashSet<>(), brokenBases=new HashSet<>();
    final Map<String,DirectorBody> bodies=new LinkedHashMap<>();
    final List<DirectorLife> events=new ArrayList<>();
    private boolean read;
    long skinBytes;

    void add(DirectorLife event) {
        check(events.size()<DirectorLife.LIMIT, "破坏事件过多");
        events.add(event);
    }
    void read(JsonReader r) throws IOException {
        check(!read,"重复 nativeBodies");
        read=true;
        int points=MAX_POSES, cells=MAX_CELLS, bytes=MAX_BYTES;
        r.beginArray();
        while(r.hasNext()) {
            check(bodies.size()<MAX_BODIES,"部件数量");
            var b=DirectorBody.read(r,points,cells,bytes,DirectorSkins.LIMIT-skinBytes);
            skinBytes+=b.skinBytes;
            check(bodies.put(b.id,b)==null,"部件 UUID 重复");
            cells-=b.blocks.size(); points-=b.size(); bytes-=b.spawn.length;
            if (b.assembly()) b.mesh=new ReplayBody(-bodies.size(),b.id,1,1,1,0,
                    new ReplayVec3(-.5,-.5,-.5),b.blocks,true,"",b.ship);
        }
        r.endArray();
    }
    void seal(int duration) {
        events.sort(Comparator.comparingInt(DirectorLife::tick));
        for (var ev:events) {
            check(ev.tick()<duration,"破坏事件越界");
            if (ev.ship()<=0) continue;
            var arriving=bodies.get(ev.entity());
            if(arriving!=null && !arriving.assembly() && !ev.type().equals("NATIVE_FX_CUE"))
                arriving.born=ev.tick();
            switch(ev.type()) {
                case "COOKOFF" -> {
                    deaths.merge("ship_"+ev.ship(),ev.tick(),Math::min);
                    affected.add(ev.ship());
                }
                case "TURRET_EJECT" -> {
                    affected.add(ev.ship());
                    if(ev.detail().startsWith("gun=")) {
                        var gun=bodies.get(ev.detail().substring(4));
                        if(gun!=null && gun.ship==ev.ship())gun.removed=Math.min(gun.removed,ev.tick());
                    }
                }
                case "PART_DETACH", "PART_BREAK" -> {
                    String id=ev.entity();
                    for (String element:ev.detail().split(";")) {
                        if (element.startsWith("source=")) id=element.substring(7);
                        if (element.startsWith("base=")) brokenBases.add(Long.parseLong(element.substring(5)));
                    }
                    var b=bodies.get(id);
                    if (b!=null && b.ship==ev.ship()) {
                        b.removed=Math.min(b.removed,ev.tick());
                        brokenBases.add(b.owner);
                    }
                }
            }
        }
        for(var b:bodies.values()) check(b.last()<duration,"部件轨迹越界");
    }
    boolean retired(String id,double tick) {
        Integer end=deaths.get(id);
        return end!=null && tick>=end;
    }
    boolean affected(long ship){return affected.contains(ship);}
    boolean broken(long owner){return brokenBases.contains(owner);}
    int next(double tick) {
        int a=0,b=events.size();
        while(a<b) {
            int m=(a+b)>>>1;
            if(events.get(m).tick()<=tick)a=m+1;else b=m;
        }
        return a;
    }
}
