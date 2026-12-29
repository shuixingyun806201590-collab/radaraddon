package nodepreview;

import com.yourname.radaraddon.campaign.NodeDesign;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipFile;

import static java.lang.Math.*;

/** Geometry checks with the compiled production NodeDesign. First argument, if supplied, is the vanilla 1.20.1 client jar. */
public final class NodePreviewChecks {
    // SHA-256 of the actual pre-migration (x,y,z,state) streams from the approved shots.
    private static final String[] REVIEWED = {
        "d0c5053ef1ca9da46f7518ec55e1ef232da1b94bd59ad39c9a4de86946cd074a",
        "90468cb91adee00b70417936c638d9c4653422abdcf91d9a240a1337d048be20",
        "62ecf223820be368d508e525230ca426858e67645adb51558a7591857afbeac3",
        "bcfad62bad98ba6647262a3663bb30a28e307c4d8132cd7b639167e71c70b4e4",
        "b00af2eb35bd158c294718a43f2361e41c965fd29278d462d340b04151ce31f8"
    };
    private record P(int x, int y, int z) {
        int dist2() { return x*x + z*z; }
    }

    private static void check(boolean ok, Object explanation) {
        if (!ok) throw new AssertionError(explanation);
    }

    private static Map<P,String> snapshot(int site) {
        Map<P,String> blocks = new LinkedHashMap<>();
        int[] prior = {-1};
        NodeDesign.visitNames(site, (x, y, z, state) -> {
            P p = new P(NodePreview.x(site)+x, y, NodePreview.z(site)+z);
            check(y >= prior[0] && y >= -1 && y <= NodeDesign.height(site), p);
            check(abs(x) <= NodeDesign.radius(site) && abs(z) <= NodeDesign.radius(site),p);
            // The approved berm extends by one grass voxel past each rear clipped corner.
            check(NodeDesign.onPad(x,z) || (site==2 && abs(x)==25 && z==-20 && y==1 &&
                    state.equals("minecraft:grass_block")), p);
            prior[0] = y;
            check(p.dist2() <= 250*250, p);
            check(state.startsWith("minecraft:") && !state.equals("minecraft:air"), state);
            check(blocks.put(p, state) == null, p);
        });
        int[] c = NodePreview.core(site);
        check("minecraft:lodestone".equals(blocks.get(new P(c[0], c[1], c[2]))), "missing core");
        check(Collections.frequency(blocks.values(), "minecraft:lodestone") == 1, "duplicate core");
        return blocks;
    }

    private static String fingerprint(Map<P,String> blocks) throws Exception {
        var hash = java.security.MessageDigest.getInstance("SHA-256");
        for (var e : blocks.entrySet()) {
            var p = e.getKey();
            if (p.y < 0) continue; // The original TK-017 scene added its plinth separately.
            hash.update((p.x+","+p.y+","+p.z+"="+e.getValue()+"\n").getBytes(StandardCharsets.UTF_8));
        }
        return HexFormat.of().formatHex(hash.digest());
    }

    private static void integrity(int site, Map<P,String> blocks) {
        int radius=NodeDesign.radius(site), height=NodeDesign.height(site);
        int cores=0, pad=0;
        check(radius==27 && height==blocks.keySet().stream().mapToInt(P::y).max().orElseThrow(),site);
        for(int x=-radius-1; x<=radius+1; ++x) for(int z=-radius-1; z<=radius+1; ++z) {
            int wx=x+NodePreview.x(site), wz=z+NodePreview.z(site);
            boolean surface=blocks.containsKey(new P(wx,0,wz));
            boolean plinth="minecraft:polished_deepslate".equals(blocks.get(new P(wx,-1,wz)));
            check(surface==NodeDesign.onPad(x,z) && plinth==surface, "footprint mismatch");
            if(surface) ++pad;
            for(int y=-1; y<=height+1; ++y) if(NodeDesign.core(site,x,y,z)) {
                ++cores;
                String state=blocks.get(new P(wx,y,wz));
                check(surface && y>0 && state!=null && !state.contains("[") &&
                        !state.contains("glass") && !state.contains("slab"), "invalid core "+x+","+y+","+z);
            }
        }
        check(pad==55*43-40,pad);
        check(cores>=10 && cores<=80 && cores==new int[]{54,72,68,60,54}[site],cores);
        System.out.printf("pad %d cores %d ",pad,cores);
    }

    private static void camera(Map<P,String> blocks, int[] c) {
        double dx = c[3]-c[0], dy = c[4]-c[1], dz = c[5]-c[2];
        double h = hypot(dx,dz), l = hypot(dy,h);
        double mx = 0, my = 0, lx = 0, ly = 0;
        for (P p : blocks.keySet()) {
            double px = p.x-c[0], py = p.y-c[1], pz = p.z-c[2];
            double f = (px*dx+py*dy+pz*dz)/l;
            check(f > 2, p);
            double u = (pz*dx-px*dz)/h;
            double v = (py*h-(px*dx+pz*dz)*dy/h)/l;
            double g = f*tan(toRadians(35));
            mx = max(mx, u/g*9/16); lx = min(lx, u/g*9/16);
            my = max(my, v/g); ly = min(ly, v/g);
        }
        check(max(max(mx,-lx),max(my,-ly)) < .93, "voxel center exceeds safe frame");
        check(mx-lx > .85 && my-ly > 1.35, "small subject");
        System.out.printf(Locale.ROOT, " x%.2f..%.2f y%.2f..%.2f", lx,mx,ly,my);
    }

    private static void connected(Map<P,String> blocks) {
        // Steel members can share an edge or corner. No isolated pieces in midair.
        var left = new HashSet<>(blocks.keySet());
        var q = new ArrayDeque<P>();
        for (P p : blocks.keySet()) if (p.y == 0) { q.add(p); left.remove(p); }
        while (!q.isEmpty()) {
            P p = q.remove();
            for (int x = p.x-1; x <= p.x+1; ++x)
                for (int y = p.y-1; y <= p.y+1; ++y)
                    for (int z = p.z-1; z <= p.z+1; ++z) {
                        P n = new P(x,y,z);
                        if (left.remove(n)) q.add(n);
                    }
        }
        check(left.isEmpty(), "floating parts: " + left.stream().limit(5).toList());
    }

    private static void vanilla(Set<String> states, String jar) throws Exception {
        try (ZipFile zip = new ZipFile(jar)) {
            for (String state : states) {
                String[] part = state.substring(10).split("\\[");
                var entry = zip.getEntry("assets/minecraft/blockstates/" + part[0] + ".json");
                check(entry != null, state);
                if (part.length > 1) {
                    String json;
                    try (var stream = zip.getInputStream(entry)) {
                        json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                    }
                    for (String v : part[1].replace("]", "").split(","))
                        check(json.contains(v) || json.contains("\""+v.split("=")[0]+"\""), v);
                }
            }
        }
    }

    public static void main(String[] args) throws Exception {
        var reserved = new HashSet<P>();
        var states = new TreeSet<String>();
        for (int i = 0; i < NodePreview.COUNT; ++i) {
            double r = hypot(NodePreview.x(i), NodePreview.z(i));
            check(i == 0 ? r <= 60 : r >= 80 && r <= 230, r);
            for (int j = 0; j < i; ++j) {
                check(hypot(NodePreview.x(i)-NodePreview.x(j),NodePreview.z(i)-NodePreview.z(j)) >= 80,
                        "site overlap");
            }
            var sites = snapshot(i);
            check(REVIEWED[i].equals(fingerprint(sites)), "geometry changed at "+i);
            integrity(i,sites);
            connected(sites);
            check(sites.equals(snapshot(i)), "non-repeatable site");
            for (P p : sites.keySet()) check(reserved.add(p), p);
            states.addAll(sites.values());
            var types = new HashSet<>(sites.values());
            String signature = switch (i) {
                case 0 -> "light_blue_stained_glass";
                case 1 -> "ladder[facing=east]";
                case 2 -> "grass_block";
                case 3 -> "waxed_weathered_cut_copper";
                case 4 -> "black_wool";
                default -> throw new AssertionError(i);
            };
            check(types.contains("minecraft:" + signature), signature);
            int top = sites.keySet().stream().mapToInt(P::y).max().orElseThrow();
            check(types.size() >= 20 && top >= 14 && sites.size() > 3000, "insufficient detail");
            System.out.printf("site %d blocks %d palette %d height %d", i, sites.size(), types.size(), top);
            camera(sites, NodePreview.camera(i));
            camera(sites, NodePreview.cameraHigh(i));
            System.out.println();
        }
        if (args.length > 0) vanilla(states,args[0]);
        System.out.printf("total %d blocks, %d states%n",reserved.size(),states.size());
    }
}
