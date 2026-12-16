package com.yourname.radaraddon.campaign;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Actual RoadsidePlan columns on an accepted flat RoadsideSurvey site facing +Z.
 * A synthetic straight road and open grass landscape are context only. */
public final class LaneShots {
    static final int Y = 68, R = 152;
    record Op(int x, int y, int z, int id) {}
    final Map<String,Integer> palette = new LinkedHashMap<>();
    final List<Op> ops = new ArrayList<>();

    void set(int x, int y, int z, String block) {
        if (block == null) return;
        int n=palette.computeIfAbsent("minecraft:"+block,k->palette.size());
        ops.add(new Op(x,y,z,n));
    }

    static RoadsidePlan choose(int type) {
        for(long seed=2048; seed<200000; seed++) {
            RoadsidePlan p=new RoadsidePlan(seed);
            if (!p.fair || p.type!=type || p.plots.get(0).side()!=1) continue;
            if (type==RoadsidePlan.INN && p.plots.get(0).shade()!=1) continue;
            if (type==RoadsidePlan.TOWN && p.plots.stream().filter(a->a.floors()==2).count()<5) continue;
            return p;
        }
        throw new AssertionError("selected layout missing");
    }

    static int ground(int x,int z) {
        double d=Math.max(0,Math.min(Math.abs(z+29)-24,Math.max(Math.abs(x)-29,Math.abs(z)-60)));
        return Y+(int)Math.round(Math.min(1,d/54) * (5+5*Math.sin(x*.12)*Math.sin(z*.081)+2*Math.cos(x*.09+z*.062)));
    }

    void shoot(int type, Path file) throws Exception {
        palette.put("minecraft:air",0);
        RoadsidePlan plan=choose(type);
        int start=type==RoadsidePlan.TOWN?-42:-14;
        var rng = new Random(910);
        for(int x=-R;x<=R;x++) for(int z=-R;z<=R;z++) {
            int d=Math.abs(z-start), y=ground(x,z);
            if (d<=5) {
                set(x,y,z,d==5?"gravel":d==4?"smooth_stone":d==0&&Math.floorMod(x,8)<4?
                        "white_terracotta":"gray_concrete");
            } else if ((Math.abs(x)>15 || z<start || z>start+plan.length) && rng.nextInt(18)==0) {
                set(x,y+1,z,rng.nextInt(14)==0?"dandelion":"grass");
            }
        }
        int context=ops.size();
        // Same axis, shoulder, lamps, two-column walks and facade orientation as RoadsideSurvey.step().
        for(int v=6;v<=plan.length;v++) for(int u=-1;u<=1;u++) {
            set(-u,Y,start+v,u==1&&v%14==8?"stone_bricks":u==0?"andesite":"cobblestone");
            if (u==1&&v%14==8) {
                set(-u,Y+1,start+v,"dark_oak_fence");
                set(-u,Y+2,start+v,"dark_oak_fence");
                set(-u,Y+3,start+v,"ochre_froglight");
                set(-u,Y+4,start+v,"deepslate_tile_slab");
            }
        }
        for(RoadsidePlot p:plan.plots) {
            for(int u=2;u<=3;u++) set(-p.side()*u,Y,start+p.along(),"andesite");
            for(int v=-p.width();v<=p.width();v++) for(int u=0;u<p.depth();u++) {
                int x=-p.side()*(u+4), z=start+p.along()+v;
                if (ground(x,z)!=Y) throw new AssertionError("terrain");
                String[] ids=RoadsidePlan.column(p,v,u);
                for(int i=0;i<ids.length;i++) {
                    String id=ids[i];
                    if ("ladder".equals(id)) id=p.side()>0?"ladder[facing=east]":"ladder[facing=west]";
                    set(x,Y+i,z,id);
                }
            }
        }
        System.out.printf("%s seed %d fair %s plots %d settlement writes %d%n",
                file,plan.seed,plan.fair,plan.plots.size(),ops.size()-context);
        try (var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file)))) {
            out.writeInt(R);out.writeInt(60);out.writeInt(92);out.writeInt(palette.size());
            for(String id:palette.keySet()) out.writeUTF(id);
            for(int z=-R;z<=R;z++)for(int x=-R;x<=R;x++) {
                out.writeShort(ground(x,z));out.writeShort(-32768);
            }
            out.writeInt(ops.size());
            for(Op op:ops) {
                out.writeShort(op.x);out.writeShort(op.y);out.writeShort(op.z);out.writeInt(op.id);
            }
        }
    }
    public static void main(String... args)throws Exception {
        Path dir=Files.createDirectories(Path.of(args[0]));
        new LaneShots().shoot(RoadsidePlan.TOWN,dir.resolve("07.bin"));
        new LaneShots().shoot(RoadsidePlan.INN,dir.resolve("08.bin"));
    }
}
