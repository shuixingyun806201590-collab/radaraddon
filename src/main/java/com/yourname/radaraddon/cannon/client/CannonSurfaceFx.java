package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.cannon.CannonFxPacket;
import com.yourname.radaraddon.cannon.CannonVisuals;
import com.yourname.radaraddon.client.FarEffectView;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.client.WorldRenderState;
import com.yourname.radaraddon.vs2.ShipRayQuery;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** Two-tick highlights on exposed voxel faces. No world light edits or chunk rebuilds. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CannonSurfaceFx {
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldGlow("cannon-reflection",65536);
    private static final ImmediateMeshGuard MASKED = new ImmediateMeshGuard("cannon-reflection-depth",65536);
    private static final Direction[] SIDES = Direction.values();
    private static final Patch[] PATCHES = new Patch[24];
    private static int cursor, budget;
    private static long tick;
    private static ClientLevel world;
    private CannonSurfaceFx() {}

    static void fire(CannonFxPacket packet, Vec3 origin, Vec3 forward, Vec3 right) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(origin) > 80*80) return;
        if (level != world) {
            reset();
            world = level;
        }
        if (tick != level.getGameTime()) {
            tick = level.getGameTime();
            budget = 12;
        }
        if (budget-- <= 0) return;
        CannonVisuals fx = CannonVisuals.of(packet.gun());
        Vec3 center = origin.add(forward.scale(.16*fx.flash()));
        double height = fx.mm() >= 40 ? 8 : 6;
        Vec3 end = origin.add(0,-height-.001,0);
        try (ShipRayQuery ignored = ShipRayQuery.open()) {
            var floor = WorldShipRayClip.clipWorldBlock(level,origin,end);
            var liquid = WorldShipRayClip.clipFluid(level,origin,end);
            boolean wet = liquid != null && (floor == null || liquid.getLocation().y > floor.getLocation().y);
            var ground = wet ? liquid : floor;
            if (ground != null && origin.y-ground.getLocation().y <= height) {
                BlockPos pos = ground.getBlockPos();
                wet &= level.getFluidState(pos).is(FluidTags.WATER);
                splash(level,ground.getLocation(),pos,fx,wet);
            }
        }
        // Query only resident blocks, once per pulse. A ship and the terrain have distinct frames.
        project(level,0,center,fx);
        if (packet.muzzle().onShip()) {
            Object ship = VsPhysics.loadedShipById(level,packet.sourceShip());
            if (ship != null) {
                Vec3 local = VsPhysics.pointToLocal(ship,center,true);
                if (local != null && Double.isFinite(local.lengthSqr())) project(level,packet.sourceShip(),local,fx);
            }
        }
    }

    private static void splash(ClientLevel level, Vec3 at, BlockPos pos, CannonVisuals fx, boolean water) {
        var state = level.getBlockState(pos);
        if (!water && !state.isSolidRender(level,pos)) return;
        var debris = water ? ParticleTypes.SPLASH : new BlockParticleOption(ParticleTypes.BLOCK,state);
        int n = 4 + fx.gunGasCount();
        double phase = level.random.nextDouble()*Math.PI*2;
        double size = .18 + fx.shockRadius()*.47;
        for (int i=0; i<n; ++i) {
            double angle = phase+(i+level.random.nextFloat()*.35)*Math.PI*2/n;
            double radius = size*(.65+.35*level.random.nextDouble());
            double dx = Math.cos(angle)*radius, dz = Math.sin(angle)*radius;
            double lift = (.08+.13*level.random.nextFloat())*fx.impactScale();
            level.addParticle(debris,at.x+dx,at.y+.05,at.z+dz,dx*.33,lift,dz*.33);
            if (water && (i&3)==0)
                level.addParticle(ParticleTypes.FISHING,at.x+dx,at.y+.025,at.z+dz,dx*.16,0,dz*.16);
        }
    }

    private static void project(ClientLevel level, long ship, Vec3 center, CannonVisuals fx) {
        Patch p = PATCHES[cursor];
        if (p == null) PATCHES[cursor] = p = new Patch();
        p.begin(ship,center,fx);
        int r = (int)Math.ceil(p.radius);
        var cell = new BlockPos.MutableBlockPos();
        var next = new BlockPos.MutableBlockPos();
        int x0 = (int)Math.floor(center.x), y0 = (int)Math.floor(center.y), z0 = (int)Math.floor(center.z);
        // Walk from the light outward so a dense scene keeps its brightest samples.
        for (int d=0; d<=r && p.count < p.faces.length; d++) {
            for (int x=-d; x<=d; x++) for (int y=-d; y<=d; y++) for (int z=-d; z<=d; z++) {
                if (Math.max(Math.abs(x),Math.max(Math.abs(y),Math.abs(z))) != d) continue;
                cell.set(x0+x,y0+y,z0+z);
                if (cell.distToCenterSqr(center) > (p.radius+.7)*(p.radius+.7) || !level.hasChunkAt(cell)) continue;
                var state = level.getBlockState(cell);
                if (state.isAir() || !state.isSolidRender(level,cell)) continue;
                for (Direction side : SIDES) {
                    next.setWithOffset(cell,side);
                    if (!level.hasChunkAt(next) || level.getBlockState(next).isSolidRender(level,next)) continue;
                    p.face(cell,side);
                }
            }
        }
        if (p.count > 0) cursor = (cursor+1)%PATCHES.length;
    }

    private static final class Patch {
        final float[] faces = new float[128*16];
        int count;
        long ship, start;
        Vec3 source;
        double radius, gain;
        void begin(long id, Vec3 at, CannonVisuals fx) {
            count = 0;
            source = at;
            start = tick;
            ship = id;
            radius = 1.65 + fx.flash()*1.05;
            gain = Math.min(1,.24+.29*fx.flash());
        }

        void face(BlockPos cell, Direction normal) {
            if (count >= faces.length) return;
            int a = normal.getStepX(), b = normal.getStepY(), c = normal.getStepZ();
            double x = cell.getX()+.5+a*.506-source.x;
            double y = cell.getY()+.5+b*.506-source.y;
            double z = cell.getZ()+.5+c*.506-source.z;
            double incidence = -(x*a+y*b+z*c);
            if (incidence <= .001) return;
            double light = gain*Math.sqrt(incidence / Math.sqrt(x*x+y*y+z*z));
            int before = count;
            double peak = 0;
            for (int corner=0; corner<4; corner++) {
                double u = corner<2 ? -.5 : .5, v = corner==0 || corner==3 ? -.5 : .5;
                double dx = x+(a==0 ? u : 0), dy = y+(b==0 ? (a==0 ? v : u) : 0), dz = z+(c==0 ? v : 0);
                double amount = Math.max(0,1-(dx*dx+dy*dy+dz*dz)/(radius*radius));
                peak = Math.max(peak,amount);
                faces[count++]=(float)dx;
                faces[count++]=(float)dy;
                faces[count++]=(float)dz;
                faces[count++]=(float)(light*amount*amount);
            }
            if (peak == 0) count = before;
        }

        void draw(ClientLevel level, Vec3 eye, Matrix4f matrix, VertexConsumer out, double fade) {
            Object body = ship==0 ? null : VsPhysics.loadedShipById(level,ship);
            if (ship!=0 && body==null) return;
            Vec3 origin = body==null ? source : VsPhysics.pointToWorld(body,source,true);
            if (origin==null || !Double.isFinite(origin.lengthSqr())) return;
            Vec3 base = origin.subtract(eye);
            Vec3 i = null, j = null, k = null;
            if (body!=null) {
                i = VsPhysics.pointToWorld(body,source.add(1,0,0),true).subtract(origin);
                j = VsPhysics.pointToWorld(body,source.add(0,1,0),true).subtract(origin);
                k = VsPhysics.pointToWorld(body,source.add(0,0,1),true).subtract(origin);
            }
            double far = RenderSystem.getShaderFogEnd();
            if (far>0) fade *= Math.min(1,Math.max(0,(far-base.length())/Math.max(.001,far-RenderSystem.getShaderFogStart())));
            for (int s=0; s<count; s+=4) {
                double x=faces[s],y=faces[s+1],z=faces[s+2];
                double dx=body==null ? x : x*i.x+y*j.x+z*k.x;
                double dy=body==null ? y : x*i.y+y*j.y+z*k.y;
                double dz=body==null ? z : x*i.z+y*j.z+z*k.z;
                int alpha = (int)(255*fade*faces[s+3]);
                out.vertex(matrix,(float)(base.x+dx),(float)(base.y+dy),(float)(base.z+dz))
                        .color(255,161+(alpha>>3),77+(alpha>>2),alpha).endVertex();
            }
        }
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent event) {
        if (world==null ||
                world!=Minecraft.getInstance().level || world.getGameTime()-tick>2 ||
                !CannonFxDraw.stage(event)) return;
        boolean masked=FarFxDepth.available(), late=event.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL;
        var mesh=masked ? MASKED : MESH;
        if (!mesh.tryEnter()) return;
        if (late && !FarEffectView.begin(event)) { mesh.exit(); return; }
        try (WorldRenderState ignored = new WorldRenderState(false)) {
            if (masked) FarFxDepth.shader(false,0f);
            else RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA,GlStateManager.DestFactor.ONE);
            var out = mesh.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            for (Patch p : PATCHES) {
                if (p==null || p.count==0) continue;
                double age = world.getGameTime()-p.start+event.getPartialTick();
                if (age>=0 && age<2) p.draw(world,event.getCamera().getPosition(),CannonFxDraw.pose(event),
                        out,Math.min(1,(2-age)*.86));
            }
            mesh.drawIfBuilding();
        } finally {
            mesh.discardQuiet();
            mesh.exit();
            if (late) FarEffectView.end();
        }
    }

    private static void reset() {
        world=null;
        cursor=budget=0;
        tick=Long.MIN_VALUE;
        for (Patch p : PATCHES) if (p!=null) p.count=0;
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload e) { if (e.getLevel()==world) reset(); }
}
