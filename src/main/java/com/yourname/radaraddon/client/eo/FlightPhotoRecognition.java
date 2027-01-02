package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.client.worldmap.WorldMapSaClient;
import com.yourname.radaraddon.eo.OpticalTargetRef;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.testflight.craft.client.CraftFlightHud;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The image rack sees local hulls and rendered entities only. A white square is a search cue.
 * FlightPhotoPick rechecks the ray on approach and the existing EO server decides TRACK.
 */
public final class FlightPhotoRecognition {
    private static final int LIMIT = 16, PERIOD = 5, RAYS = 4, CAPACITY = PERIOD * RAYS;
    private static final int SHIPS = 192, ENTITIES = 256;
    private static final FlightPhotoPick[] queue = new FlightPhotoPick[CAPACITY];
    private static final FlightPhotoPick[] visible = new FlightPhotoPick[CAPACITY];
    private static final FlightPhotoPick[] previous = new FlightPhotoPick[CAPACITY];
    private static final double[] scores = new double[CAPACITY];
    private static final RackSeekerProjection pin = new RackSeekerProjection();
    private static final int[] left = new int[LIMIT], right = new int[LIMIT], top = new int[LIMIT], bottom = new int[LIMIT];
    private static int phase, size, cursor;
    private static long carrier;
    private static Object world;

    private FlightPhotoRecognition() {}

    private static boolean tankView;
    public static void clear() {
        FlightPhotoPick.imageHints = null;
        if (world == null) return;
        world = null;
        carrier = 0;
        phase = size = cursor = 0;
        Arrays.fill(visible, null);
        Arrays.fill(previous, null);
        Arrays.fill(queue, null);
    }

    /** FlightPhotoOptics calls once per client tick for a fresh, selected image rack. No scans or rays in draw(). */
    public static void tick(Minecraft mc,long own) {
        tick(mc,own,CraftClient.photoPosition(),false);
    }
    public static void tick(Minecraft mc,long own,Vec3 eye,boolean tank) {
        if (mc == null || mc.player == null || !VsPhysics.isLiveLevel(mc.level) || !tank && (own<=0 || "MEM".equals(FlightPhotoOptics.code()))) {
            clear();
            return;
        }
        if (!OpticalTargetRef.finite(eye)) { clear(); return; }
        if (world != mc.level || carrier != own || tankView != tank) {
            tankView=tank;
            clear();
            world = mc.level;
            carrier = own;
        }
        var ships = VsPhysics.allShips(mc.level);
        AABB frame = FlightPhotoPick.ownBox(mc, own);
        if (phase == 0) scan(mc, eye, ships, frame);

        // Keep the last validated contacts between staggered ray checks. Never re-use a recycled entity id.
        int start = phase * RAYS;
        for (int i = 0; i < size; ++i) {
            previous[i] = visible[i];
            if (i >= start && i < start + RAYS) {
                visible[i] = queue[i].visible(mc, eye, own, frame);
            } else if (visible[i] != null) {
                visible[i] = moved(mc, eye, ships, visible[i], frame);
            }
        }
        FlightPhotoPick.imageHints = visible;
        phase = (phase + 1) % PERIOD;
    }

    private static FlightPhotoPick moved(Minecraft mc, Vec3 eye, List<Object> ships, FlightPhotoPick p, AABB frame) {
        AABB box;
        if (p.shipId() > 0) {
            if (p.shipIndex() < 0 || p.shipIndex() >= ships.size()) return null;
            Object ship = ships.get(p.shipIndex());
            if (VsPhysics.shipId(ship) != p.shipId() || WorldMapSaClient.isFriend(p.shipId())) return null;
            box = VsPhysics.worldBounds(ship);
        } else {
            Entity e = mc.level.getEntity(p.entityNumber());
            if (e == null || !e.isAlive() || !p.entityId().equals(e.getUUID()) || FlightPhotoPick.excluded(mc, e)) return null;
            box = e.getBoundingBox();
        }
        if (box == null || frame != null && frame.intersects(box)) return null;
        Vec3 at = box.getCenter();
        if (!FlightPhotoPick.inRange(eye, at)) return null;
        return new FlightPhotoPick(p.shipId(), p.entityId(), p.entityNumber(), at, null, p.shipIndex());
    }

    private static void scan(Minecraft mc, Vec3 eye, List<Object> ships, AABB frame) {
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        Arrays.fill(queue, null);
        size = 0;
        int n = Math.min(ships.size(), SHIPS);
        // Rotate the bounded window in busy worlds and preserve validated contacts while they stay on screen.
        if (n < ships.size()) {
            for (FlightPhotoPick old : visible) {
                if (old == null || old.shipId() <= 0) continue;
                FlightPhotoPick p = moved(mc, eye, ships, old, frame);
                if (p != null) offer(p, score(eye, p.point(), w, h));
            }
        }
        for (int i = 0; i < n; i++) {
            int index = (cursor + i) % ships.size();
            Object ship = ships.get(index);
            long id = VsPhysics.shipId(ship);
            if (id <= 0 || id == carrier) continue;
            AABB box = VsPhysics.worldBounds(ship);
            if (box == null || frame != null && frame.intersects(box)) continue;
            Vec3 at = box.getCenter();
            double rank = score(eye, at, w, h);
            if (fits(rank) && VsPhysics.isShipInDimension(mc.level, ship) && !WorldMapSaClient.isFriend(id))
                offer(new FlightPhotoPick(id, null, -1, at, null, index), rank);
        }
        cursor = n < ships.size() ? (cursor + n) % ships.size() : 0;
        int left = ENTITIES;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (--left < 0) break;
            if (!e.isAlive() || !e.isPickable()) continue;
            AABB box = e.getBoundingBox();
            if (box.contains(eye) || frame != null && frame.intersects(box)) continue;
            Vec3 at = box.getCenter();
            double rank = score(eye, at, w, h);
            if (fits(rank) && FlightPhotoPick.body(mc, e) && !FlightPhotoPick.excluded(mc, e))
                offer(new FlightPhotoPick(0, e.getUUID(), e.getId(), at), rank);
        }

        System.arraycopy(visible, 0, previous, 0, CAPACITY);
        Arrays.fill(visible, null);
        for (int i = 0; i < size; ++i) for (FlightPhotoPick old : previous) {
            if (queue[i].same(old)) { visible[i] = old; break; }
        }
    }

    private static double score(Vec3 eye, Vec3 at, int w, int h) {
        if (!FlightPhotoPick.inRange(eye, at)) return Double.POSITIVE_INFINITY;
        if (tankView) {
            int[] xy=com.yourname.radaraddon.client.hmd.HudWorldProjector.project(Minecraft.getInstance(),at,w/2,h/2,w,h);
            if(xy[2]==0)return Double.POSITIVE_INFINITY;
            double x=xy[0]-w*.5,y=xy[1]-h*.5;
            return x*x+y*y+eye.distanceToSqr(at)*1e-7;
        }
        if(!CraftFlightHud.projectPoint(at,pin))return Double.POSITIVE_INFINITY;
        double dx = pin.normalizedX() * w, dy = pin.normalizedY() * h;
        return dx * dx + dy * dy + eye.distanceToSqr(at) * 1e-7;
    }

    private static boolean fits(double rank) {
        return Double.isFinite(rank) && (size < CAPACITY || rank < scores[size - 1]);
    }

    private static void offer(FlightPhotoPick p, double rank) {
        if (!fits(rank)) return;
        for (int i = 0; i < size; ++i) if (queue[i].same(p)) return;
        if (size < CAPACITY) ++size;
        int i = size - 1;
        while (i > 0 && rank < scores[i - 1]) {
            scores[i] = scores[i - 1];
            queue[i] = queue[i - 1];
            --i;
        }
        queue[i] = p;
        scores[i] = rank;
    }

    private static boolean overlaps(int count, int l, int t, int r, int b) {
        for (int i = 0; i < count; ++i)
            if (left[i] <= r && right[i] >= l && top[i] <= b && bottom[i] >= t) return true;
        return false;
    }

    /** In the main TV managed GUI pass. Use its exact roll, zoom, safe zones and pixel primitives. */
    public static FlightPhotoPick nearest(Vec3 eye,Vec3 look,double zoom){
        FlightPhotoPick best=null;
        double min=Math.cos(Math.toRadians(5/Math.max(1,zoom)));
        for(int i=0;i<size;i++){
            var p=visible[i];
            if(p==null)continue;
            double score=p.point().subtract(eye).normalize().dot(look);
            if(score>min){min=score;best=p;}
        }
        return best;
    }
    public static void draw(GuiGraphics g,Minecraft mc,int w,int h,double blend){
        draw(g,mc,w,h,blend,CraftClient.photoPosition());
    }
    public static void draw(GuiGraphics g,Minecraft mc,int w,int h,double blend,Vec3 eye){
        if (world == null || world != mc.level || blend < .35 || size == 0) return;
        if (eye == null) return;
        int ink = EoTgpHud.SYM & 0xffffff | (int)Math.round(255 * blend) << 24;
        int half = Math.max(4, Math.min(7, h / 68)), pad = half + 2;
        int cx = w / 2, cy = h / 2, pane = FlightPhotoTvLayout.half(w, h);
        String mode = FlightPhotoOptics.code();
        boolean gate = "PT".equals(mode) || "ACQ".equals(mode);
        float partial = mc.getFrameTime();
        int count = 0;
        for (int i = 0; i < size && count < LIMIT; ++i) {
            FlightPhotoPick p = visible[i];
            if (p == null) continue;
            Vec3 at = previous[i] == null ? p.point() : previous[i].point().lerp(p.point(), partial);
            if(tankView){
                int[] xy=com.yourname.radaraddon.client.hmd.HudWorldProjector.project(mc,at,cx,cy,w,h);
                if(xy[2]!=0 && xy[0]<w-108 && xy[1]>26 && xy[1]<h-36){
                    g.renderOutline(xy[0]-9,xy[1]-9,18,18,0x904dff7a);
                    count++;
                }
                continue;
            }
            if (!FlightPhotoPick.inRange(eye, at) || !CraftFlightHud.projectPoint(at, pin)) continue;
            int x = (int)Math.round(pin.screenX(w)), y = (int)Math.round(pin.screenY(h));
            if (gate && Math.abs(x - cx) <= 17 && Math.abs(y - cy) <= 17) continue;
            int l = x - pad, r = x + pad, t = y - pad, b = y + pad;
            if (!FlightPhotoTvLayout.clear(w, h, l, t, r, b) || overlaps(count, l, t, r, b)) continue;
            EoTgpHud.box(g, x - half, y - half, x + half, y + half, ink);
            int metres = (int)Math.round(eye.distanceTo(at));
            int tenths = (metres + 50) / 100;
            String label = metres < 1000 ? Integer.toString(metres) : tenths / 10 + "." + tenths % 10 + "k";
            int width = mc.font.width(label);
            for (int side = 0; side < 2; ++side) {
                int tx = side == 0 ? r + 2 : l - width - 2, ty = y - mc.font.lineHeight / 2;
                if (tx < cx + pane && tx + width > cx - pane && Math.abs(y - cy) <= mc.font.lineHeight)
                    ty = y < cy ? cy - mc.font.lineHeight - 5 : cy + 5;
                int x0 = tx - 1, y0 = ty - 1, x1 = tx + width + 1, y1 = ty + mc.font.lineHeight;
                if (x0 <= cx + 2 && x1 >= cx - 2 && y0 <= cy + pane && y1 >= cy - pane) continue;
                if (gate && x0 <= cx + 24 && x1 >= cx - 24 && y0 <= cy + 24 && y1 >= cy - 24) continue;
                if (!FlightPhotoTvLayout.clearText(w, h, x0, y0, x1, y1) || overlaps(count, x0, y0, x1, y1)) continue;
                EoTgpHud.text(g, mc.font, label, tx, ty, ink);
                l = Math.min(l, x0); r = Math.max(r, x1);
                t = Math.min(t, y0); b = Math.max(b, y1);
                break;
            }
            left[count] = l; right[count] = r; top[count] = t; bottom[count] = b;
            ++count;
        }
    }
}
