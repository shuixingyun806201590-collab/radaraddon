package com.yourname.radaraddon.worldgen.continent;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static java.lang.Math.*;
import static com.yourname.radaraddon.worldgen.continent.ContinentCountryside.*;

/** Pure Java V3 survey fixture. Outputs actual production writes on an artificial height field, never a save. */
public final class RuralShots {
    private static final int R = 148;
    record Op(int x,int y,int z,Material block) {}
    static int bed(Use use,int x,int z) {
        int tilt = (int) round(1.8 * sin(x*.038) * cos(z*.04) + .86*sin(z*.06));
        return 68 + tilt + (use == Use.SPIRES || use == Use.QUARRY ?
                (int)round(7*sin(x*.057)*sin(z*.043)) : 0);
    }
    static boolean river(int x,int z) {
        return abs(z - 93 - 12*sin(.044*x)) < 11;
    }
    static List<Op> render(Site s, boolean reverse) {
        List<Op> ops = new ArrayList<>();
        for (int a = -9; a <= 9; a++) for (int b = -9; b <= 9; b++) {
            int dx=(reverse?-a:a)*16-8, dz=(reverse?-b:b)*16-8;
            int bx = dx+s.x(), bz = dz+s.z();
            var plan = new ContinentCountryside(s,bx,bz,(x,y,z,id)->{
                int u = x-s.x(), v = z-s.z();
                if (x<bx || z<bz || x>=bx+16 || z>=bz+16 || river(u,v) || y<bed(s.use(),u,v))
                    throw new AssertionError("out of bounds "+u+","+y+","+v);
                if (abs(u)<=R && abs(v)<=R) ops.add(new Op(u,y,v,id));
            });
            for (int i = 0; i < 256; i++) {
                int u = dx+(i&15), v = dz+(i>>4);
                double d = abs(v - 93 - 12*sin(.044*u)) - 11;
                if (d < 2.5) continue;
                plan.bank[i] = d < 11;
                plan.h[i] = bed(s.use(),u,v);
                plan.soil[i] = true;
            }
            plan.decorate();
        }
        ops.sort(Comparator.comparingInt(Op::x).thenComparingInt(Op::z).thenComparingInt(Op::y));
        return ops;
    }
    static void output(Path dir, Site s, List<Op> ops) throws Exception {
        int n = s.use().ordinal();
        try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(
                dir.resolve("0"+n+".bin"))))) {
            out.writeInt(R);out.writeInt(56);out.writeInt(116);
            out.writeInt(Material.values().length+1);out.writeUTF("minecraft:air");
            for(Material m:Material.values()) out.writeUTF(m.id);
            for (int z=-R;z<=R;z++) for(int x=-R;x<=R;x++) {
                boolean wet = river(x,z);
                out.writeShort(wet?61:bed(s.use(),x,z));
                out.writeShort(wet?65:-32768);
            }
            out.writeInt(ops.size());
            for (var op:ops) {
                out.writeShort(op.x);out.writeShort(op.y);out.writeShort(op.z);out.writeInt(op.block.ordinal()+1);
            }
        }
    }
    // One bad survey column must invalidate the whole roof, and even a dry-looking bank
    // must be free of foundations. Exercise both cliffs and an artificial protected column.
    static void exclusions(Site s) {
        if (s.use()==Use.NONE) return;
        int bx=s.x()-8, bz=s.z()-8;
        for(int mode=0;mode<3;mode++) {
            int test=mode;
            var p=new ContinentCountryside(s,bx,bz,(x,y,z,id)->{
                if (test==0 && x==s.x() && z==s.z()) throw new AssertionError("protected column");
                if (id==Material.ROOF || id==Material.LAMP || id==Material.METAL || id==Material.COPPER)
                    throw new AssertionError("partial object "+s.use());
            });
            Arrays.fill(p.h,66);
            Arrays.fill(p.soil,true);
            if (mode==0) p.h[136]=BLOCKED;
            if (mode==1) p.bank[136]=true;
            if (mode==2) p.h[136]=88;
            p.decorate();
        }
    }
    public static void main(String... args) throws Exception {
        var dir = Files.createDirectories(Path.of(args[0]));
        for (Use use:Use.values()) {
            if (use==Use.NONE) continue;
            int cx=center(-123), cz=center(-398);
            Site s; long seed=12344;
            do s=site(++seed,cx,cz,.34,-.21,1800); while(s.use()!=use);
            exclusions(s);
            var ops=render(s,false);
            if (!ops.equals(render(s,true))) throw new AssertionError("order");
            if (use==Use.GRAIN && ops.stream().filter(op->op.block==Material.FURROW).count()<20000)
                throw new AssertionError("parcel coverage");
            if (ops.isEmpty()) throw new AssertionError("empty "+use);
            output(dir,s,ops);
            System.out.println(use+" seed "+seed+" ops "+ops.size()+" top "+ops.stream().mapToInt(Op::y).max().getAsInt());
        }
    }
}
