package com.yourname.radaraddon.client;

import com.yourname.radaraddon.munition.runtime.net.MunitionEventPacket;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayDeque;

import static com.yourname.radaraddon.client.MissileFxAtlas.*;
import static com.yourname.radaraddon.client.MissileTrailStyle.*;

/** One detached display event, with no particle instances, chunk tickets or gameplay callbacks. */
record MissileBlast(MunitionEventPacket packet, long born, boolean water, boolean dust) {
    private static final int MAX = 24, LIFE = 100;
    private static final ArrayDeque<MissileBlast> ACTIVE = new ArrayDeque<>(MAX);

    static boolean active() { return !ACTIVE.isEmpty(); }
    static void clear() { ACTIVE.clear(); }
    static void tick(long now) {
        while (active() && now - ACTIVE.peekFirst().born >= LIFE) ACTIVE.removeFirst();
    }
    static void add(ClientLevel world, MunitionEventPacket p, BlockPos pos, boolean loaded) {
        if (net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()
                .distanceToSqr(p.x(),p.y(),p.z()) < 256*256)
            com.yourname.radaraddon.weather.client.WonderAtmosphereClient.combat();
        boolean water = loaded && (world.getFluidState(pos).is(FluidTags.WATER)
                || world.getFluidState(pos.below()).is(FluidTags.WATER));
        boolean dust = !loaded || !world.isEmptyBlock(pos) || !world.isEmptyBlock(pos.below());
        if (ACTIVE.size() >= MAX) ACTIVE.removeFirst();
        ACTIVE.addLast(new MissileBlast(p, world.getGameTime(), water, dust));
    }

    // Bread sends another local particle burst to players within 256 blocks.
    // Suppress it only while a matching detached event owns that location.
    static boolean covers(long now, double x, double y, double z) {
        if (!active()) return false;
        for (var b : ACTIVE) {
            if (now < b.born || now - b.born > 4) continue;
            var p = b.packet;
            double dx = x - p.x(), dy = y - p.y(), dz = z - p.z();
            double radius = Math.min(7, Math.max(4, p.radius() * .5));
            if (dx*dx + dy*dy + dz*dz < radius*radius) return true;
        }
        return false;
    }

    static void draw(MissileFxAtlas atlas, Vec3 eye, TrailWindow window, double now, int pressure) {
        for (var b : ACTIVE) {
            var p = b.packet;
            double age = now - b.born;
            if (age < 0 || age >= LIFE) continue;
            double x = p.x() - eye.x, y = p.y() - eye.y, z = p.z() - eye.z;
            double d = Math.sqrt(x*x + y*y + z*z);
            if (d < .5 || !Double.isFinite(d)) continue;
            // The core keeps a small angular footprint at long range; never scale a stack of opaque particles.
            double r = Math.max(d * .006, Math.min(32, 1.65 * Math.sqrt(Math.max(1, p.radius()))));
            if (window.outside(x, y, z, 6*r) != 0) continue;
            int lod = Math.max(pressure, d > 900 ? 2 : d > 280 ? 1 : 0);
            b.paint(atlas, x, y, z, r, age, lod);
        }
    }

    private static ResourceLocation frame(ResourceLocation[] frames, double t) {
        return frames[Math.min(frames.length - 1, (int)(clamp(t) * frames.length))];
    }

    void paint(MissileFxAtlas a, double x, double y, double z, double r, double age, int lod) {
        double phase = (packet.id().getLeastSignificantBits() & 255) * .02454 + packet.tick() % 37;
        // Dust skirt, staggered warm column, then a pale rising cap. Fade each layer independently.
        if (age > 16) {
            double t = (age - 16) / 84;
            double density = smooth(t * 6) * smooth((1 - t) * 1.9);
            if (dust || water) {
                int n = lod == 0 ? 5 : lod == 1 ? 3 : 2;
                for (int i = 0; i < n; i++) {
                    double v = phase + i * 2.4;
                    double spread = r * (.85 + t * 2.15);
                    double px = x + Math.cos(v) * spread, pz = z + Math.sin(v) * spread;
                    a.sprite(frame(water ? VAPOR : CROWN, t), px, y + r*.14, pz, r*(1.3+t), r*(.48+t*.27),
                            .14*Math.sin(v+t), water ? .77 : 1, water ? .9 : .87, water ? 1 : .65, .43*density);
                    if (!water && lod == 0) a.sprite(frame(DUST, t), px, y+r*.13, pz, r, r*.47, 0, 1,.94,.8,.38*density);
                }
            }
            int n = lod == 0 ? 5 : lod == 1 ? 3 : 2;
            for (int i = 0; i < n; i++) {
                double v = phase + i*2.4, u = i/(double)(n-1);
                double h = r * (.38 + t*.78 + u*(.65 + t*2.2));
                double w = r * (.82 + .62*t + u*.24);
                a.sprite(frame(water ? VAPOR : COLUMN, t), x + r*(Math.cos(v)*.47 + t*.67), y+h,
                        z + r*Math.sin(v)*.47, w, w*1.17, v+t, water ? .81 : 1, .94, water ? 1 : .84, .61*density);
            }
            a.sprite(frame(CROWN, t), x+r*t*.8, y+r*(1.2+3*t), z, r*(1.5+t), r*(1+t*.35), .3*t,
                    .93,.94,1,.52*density);
        }
        if (age < 24) {
            double t = age/24, fade = smooth((1-t)*1.6);
            double wave = r*(1+3.2*Math.sqrt(t));
            a.sprite(frame(water ? WATER : VAPOR, t), x, y+r*.17, z, wave, wave*(water ? .54 : .19),
                    0, .93,.96,1,.43*fade);
            int n = lod == 0 ? 9 : lod == 1 ? 5 : 3;
            for (int i = 0; i < n; i++) {
                double v = phase + i*2.4;
                double reach = r*(.4 + Math.sqrt(t)*(2.3+.8*Math.sin(v*3)));
                a.streak(lod < 2 ? frame(FRAG,t) : null, x, y+r*(1.25*t-t*t), z, v, r, reach, fade);
            }
        }
        // The hot half of the original animation only. Its late black frames are
        // replaced by the translucent layers above. Draw embers over the smoke.
        if (age > 3 && age < 30) {
            double t = (age-3)/27, fade = smooth(t*8)*smooth((1-t)*2.1);
            int n = lod == 0 ? 5 : lod == 1 ? 3 : 2;
            for (int i = 0; i < n; i++) {
                double v = phase + i*2.4, w = r*(.85+.3*Math.sin(v)+.44*t);
                double px=x+Math.cos(v)*r*.68, py=y+r*(.38+.86*t+.46*Math.sin(v)), pz=z+Math.sin(v)*r*.6;
                a.sprite(frame(COLUMN, t*.63), px,py,pz, w,w,v+t, 1,.82,.68,.56*fade);
                a.sprite(frame((i&1)==0 ? ORANGE : RED, t), px,py-w*.25,pz, w,w,v-t, 1,1,1,.92*fade);
            }
            a.sprite(frame(SMALL, .52+.48*t), x,y+r*.32,z, r*1.28,r*.91,phase+t, 1,.89,.7,.9*fade);
        }
        if (age < 6) {
            double t=age/6, w=r*(.85+Math.sqrt(t)*.81), fade=smooth((1-t)*2.8);
            a.sprite(frame(RING,t), x,y,z, w*1.48,w*1.3,phase, 1,.91,.78,.68*fade);
            a.sprite(frame(YELLOW,t), x,y,z, w*1.35,w*1.35,phase+t, 1,1,1,fade);
            a.sprite(frame(LARGE,t), x,y+r*t*.4,z, w,w,phase*.5, 1,1,1,fade);
        }
    }
}
