package com.yourname.radaraddon.tank;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.cannon.*;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.sfx.hit.HitSfxProbe;
import com.yourname.radaraddon.tank.client.TankVisuals;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import com.yourname.radaraddon.vs2.ShipRayQuery;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** TK-017 only. Two powered guns and one server TankShot strike the same soil on the same tick. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class CannonBlastProbe {
    private static final boolean SKY_ONLY = Boolean.getBoolean("cannon20.clearSky");
    private static final boolean ENABLED = Boolean.getBoolean("cannon20.blast") && System.getProperty("tk017.slot")!=null;
    private static final AircraftCannonProfile[] GUNS = {AircraftCannonProfile.HMG_127, AircraftCannonProfile.SINGLE_30};
    private static final Vec3 DOWN = new Vec3(0,-1,0), UP = DOWN.scale(-1);
    private static final int GAP=11;
    private static final double FOV=46, Z=24, HEIGHT=6, PITCH=6;
    private static Path home;
    private static ServerLevel level;
    private static UUID playerId;
    private static BlockPos origin;
    private static Vec3 eye;
    private static final AutocannonShot[] shells=new AutocannonShot[2];
    private static final CannonHitPacket[] replay=new CannonHitPacket[2];
    private static TankShot heavy;
    private static TankFlight path;
    private static TankEffects contact;
    private static volatile boolean fired, hit;
    private static volatile Throwable failure;
    private static CompletableFuture<Void> pending;
    private static int age, frames, sample, pictures;
    private static boolean done, rewatch;
    private static NativeImage baseline, flash, smoke;
    private static double bestFlash, bestSmoke;
    private static String flashInfo, smokeInfo;

    private static void check(boolean ok,String msg) {
        if(!ok) throw new IllegalStateException("CBLAST "+msg);
    }
    private static BlockPos cell(int i) { return origin.offset((i-1)*GAP,0,0); }
    private static Vec3 surface(int i) { return Vec3.atCenterOf(cell(i)).add(0,.5,0); }
    private static BlockPos gun(int i) { return cell(i).above(i==0?24:22); }

    private static void begin(Minecraft mc) throws Exception {
        var server=mc.getSingleplayerServer();
        String id=System.getProperty("tk017.clientId","");
        Path root=Path.of("/tmp/tk017_pool/clients").resolve(id);
        check(id.matches("[a-f0-9]{32}") && id.equals(System.getenv("TK017_CLIENT_ID"))
                && root.equals(mc.gameDirectory.toPath().toRealPath())
                && root.resolve("saves/tk017").equals(server.getWorldPath(LevelResource.ROOT).toRealPath()),
                "not the private TK-017 range");
        home=root;
        Files.createDirectories(home.resolve("screenshots"));
        mc.options.hideGui=true;
        mc.options.particles().set(net.minecraft.client.ParticleStatus.ALL);
        mc.options.damageTiltStrength().set(0d);
        mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,720);
        mc.resizeDisplay();
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,CannonBlastProbe::camera);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST,CannonBlastProbe::field);
        playerId=mc.player.getUUID();
        pending=CompletableFuture.runAsync(()->stage(server.getPlayerList().getPlayer(playerId)),server);
        System.out.println("CBLAST_BEGIN client="+id+" lanes=12.7-HEI,30-HEI,125-HEFRAG");
    }

    private static void stage(ServerPlayer p) {
        level=p.serverLevel();
        check(p.isSpectator() || p.setGameMode(GameType.SPECTATOR),"spectator");
        origin=p.blockPosition().above(21).north(10);
        check(level.hasChunksAt(origin.offset(-31,-3,-24),origin.offset(31,26,22)),"range not loaded");
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,level.getServer());
        level.setDayTime(5600);
        if(SKY_ONLY) {
            eye=p.getEyePosition();
            return;
        }
        for(int x=-31;x<=31;x++) for(int z=-24;z<=22;z++) {
            int depth=Math.abs(z)<10 && Math.abs(x)<=20 ? 3 : 0;
            for(int y=-depth;y<=0;y++) {
                var pos=origin.offset(x,y,z);
                var b=y==-3?Blocks.STONE:Blocks.DIRT;
                check(level.isEmptyBlock(pos) && level.setBlock(pos,b.defaultBlockState(),2),"occupied "+pos);
            }
        }
        for(int i=0;i<2;i++) {
            var block=(i==0?AircraftCannonRegistry.HMG_127:AircraftCannonRegistry.GUN30).get();
            check(level.isEmptyBlock(gun(i)) && level.setBlock(gun(i),block.defaultBlockState()
                    .setValue(AircraftCannonBlock.FACING,Direction.DOWN),3),"gun placement");
            check(level.getBlockEntity(gun(i)) instanceof AircraftCannonBlockEntity be && be.profile==GUNS[i]
                    && be.nextAmmo()==CannonAmmo.HEI && be.rounds()==GUNS[i].capacity,"fresh HE-I belt");
        }
        eye=surface(1).add(0,HEIGHT,Z);
        p.teleportTo(level,eye.x,eye.y-p.getEyeHeight(),eye.z,180,(float)PITCH);
        System.out.println("CBLAST_CAMERA eye="+eye+" yaw=180 pitch="+PITCH+" FOV="+FOV+" centre="+surface(1));
    }

    private static void power() {
        for(int i=0;i<2;i++) check(level.isEmptyBlock(gun(i).east())
                && level.setBlock(gun(i).east(),Blocks.REDSTONE_BLOCK.defaultBlockState(),3)
                && level.hasNeighborSignal(gun(i)),"power");
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void observe(TickEvent.LevelTickEvent e) {
        if(!ENABLED || SKY_ONLY || sky || level==null || e.level!=level || e.phase!=TickEvent.Phase.END || fired || failure!=null) return;
        try {
            for(var shot:AutocannonBallisticsManager.active(level)) {
                if(shot.tickCount!=0) continue;
                int i=shot.profile()==GUNS[0]?0:1;
                check(shot.profile()==GUNS[i] && shot.ammoType()==CannonAmmo.HEI && shells[i]==null
                        && shot.getDeltaMovement().normalize().dot(DOWN)>.999,"unexpected round");
                shells[i]=shot;
            }
            if(shells[0]==null && shells[1]==null) return;
            check(shells[0]!=null && shells[1]!=null,"asynchronous firing");
            for(int i=0;i<2;i++) level.removeBlock(gun(i).east(),false);
            // The third lane starts at the ballistic layer. No synthetic explosion or altered shell speed.
            Vec3 start=surface(2).add(0,24,0);
            path=new TankFlight(TankAmmoKind.HEFRAG,start,DOWN,0);
            heavy=new TankShot(TankGunSpec.of(125),path,playerId,BlockPos.containing(start),0);
            System.out.println("CBLAST_SHOT tick="+level.getGameTime()+" live=two-powered-guns+TankShot"
                    +" at="+shells[0].position()+","+shells[1].position()+","+start);
            fired=true;
        } catch(Throwable ex) { failure=ex; }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void resolve(TickEvent.LevelTickEvent e) {
        if(!ENABLED || !fired || hit || failure!=null || e.level!=level || e.phase!=TickEvent.Phase.END) return;
        try(var query=ShipRayQuery.open()) {
            boolean alive=heavy.tick(level);
            check(path.age<=3 && alive==(path.age<3),"tank contact age "+path.age);
            for(var s:shells) check(s.tickCount==path.age && s.isRemoved()!=alive,"asynchronous impact");
            if(alive) return;
            for(int i=0;i<2;i++) {
                var s=shells[i];
                var p=s.position();
                check(surface(i).distanceTo(p)<.4 && Math.abs(p.y-surface(i).y)<.005,"miss "+p);
                check(((AircraftCannonBlockEntity)level.getBlockEntity(gun(i))).rounds()==GUNS[i].capacity-1,"extra shot");
                var soil=HitSfxProbe.material(Blocks.DIRT.defaultBlockState());
                boolean opened=level.isEmptyBlock(cell(i));
                Vec3 v=s.getDeltaMovement().normalize();
                replay[i]=new CannonHitPacket(level.dimension().location(),s.getId(),GUNS[i],s.ammoType(),0,
                        ShipAnchorPoint.world(p.x,p.y,p.z),CannonImpact.contact(s.ammoType(),soil,opened,v.dot(UP)),
                        soil,v,UP,CannonImpact.Burst.CONTACT,s.tracer(),opened);
            }
            check(path.position.y<surface(2).y && path.position.y+path.kind.speed()>surface(2).y,"tank path");
            contact=new TankEffects("impact",125,TankAmmoKind.HEFRAG,surface(2),DOWN);
            System.out.println("CBLAST_HIT PASS tick="+level.getGameTime()+" flightTicks="+path.age+
                    " contacts="+shells[0].position()+","+shells[1].position()+","+surface(2));
            hit=true;
        } catch(Throwable ex) { failure=ex; }
    }

    // The observer's mount only compensates screen kick. All pictures are single game frames.
    private static void camera(ViewportEvent.ComputeCameraAngles e) {
        if(done || eye==null) return;
        if(!sky) CameraPositions.setDirector(e.getCamera(),eye);
        e.setYaw(180);
        e.setPitch(sky?skyPitch():(float)PITCH);
        e.setRoll(0);
    }
    private static void field(ViewportEvent.ComputeFov e) {
        if(!done && eye!=null && e.usedConfiguredFov()) e.setFOV(sky?(third?78:60):FOV);
    }
    private static void write(NativeImage image,String name,String source) throws IOException {
        var p=home.resolve("screenshots/blast-"+name+".png");
        check(!Files.exists(p),"duplicate image "+name);
        image.writeToFile(p);
        check(Files.size(p)>1000,"empty image "+name);
        pictures++;
        System.out.println("CBLAST_WRITE "+p.getFileName()+" "+source);
    }
    private static NativeImage render(Minecraft mc,float partial) {
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.clear(16640,Minecraft.ON_OSX);
        net.minecraft.client.renderer.FogRenderer.setupNoFog();
        RenderSystem.enableCull();
        mc.gameRenderer.render(partial,net.minecraft.Util.getNanos(),true);
        return Screenshot.takeScreenshot(mc.getMainRenderTarget());
    }
    private static int changed(NativeImage image,int i,boolean fire) {
        int w=image.getWidth(),h=image.getHeight(),n=0;
        double a=Math.toRadians(PITCH),depth=Z*Math.cos(a)+HEIGHT*Math.sin(a);
        double scale=h/(2*Math.tan(Math.toRadians(FOV*.5))*depth);
        int cx=(int)Math.round(w*.5+(i-1)*GAP*scale);
        int cy=(int)Math.round(h*.5+(HEIGHT*Math.cos(a)-Z*Math.sin(a))*scale);
        int r=(int)Math.ceil((i==0?1.05:i==1?2.2:5)*scale);
        for(int y=Math.max(0,cy-2*r);y<Math.min(h,cy+r/2);y++) for(int x=Math.max(0,cx-r);x<Math.min(w,cx+r);x++) {
            int c=image.getPixelRGBA(x,y),old=baseline.getPixelRGBA(x,y);
            int red=c&255,g=(c>>>8)&255,b=(c>>>16)&255;
            int dr=red-(old&255),dg=g-((old>>>8)&255),db=b-((old>>>16)&255);
            if(fire) {
                if(red>154 && g>66 && dr+dg>48 && (red-b>38 || red>224 && g>196)) n++;
            } else if(y<cy && Math.abs(dr)+Math.abs(dg)+Math.abs(db)>54 && red-b<68) n++;
        }
        return n;
    }

    private static void impactFrame(Minecraft mc,float partial) {
        NativeImage frame=render(mc,partial);
        boolean early=sample<=5;
        int a=changed(frame,0,early),b=changed(frame,1,early),c=changed(frame,2,early);
        String info="source="+(rewatch?"client-event-replay":"live")+" t="+sample+" partial="+partial+" pixels="+a+","+b+","+c;
        System.out.println("CBLAST_SAMPLE "+info);
        // The light round's smoke expires before the large plume reaches its full height.
        if(early && a>=2 && b>8 && c>60 && (double)a*b*c>bestFlash) {
            if(flash!=null) flash.close();
            flash=frame; flashInfo=info; bestFlash=(double)a*b*c;
        } else if(!early && b>12 && c>100 && (double)b*c>bestSmoke) {
            if(smoke!=null) smoke.close();
            smoke=frame; smokeInfo=info; bestSmoke=(double)b*c;
        } else frame.close();
    }

    private static void impacts(Minecraft mc) throws IOException {
        if(!hit) return;
        if(sample<=5) {
            impactFrame(mc,.28f);
            if(sample<=1) impactFrame(mc,.73f);
        } else if(sample==8 || sample==11 || sample==14 || sample==17) impactFrame(mc,.46f);
        if(++sample<19) return;
        if(flash==null || smoke==null) {
            check(!rewatch,"missing simultaneous frame");
            if(sample<130) return;
            // A slow display can miss an impact. Repeat only the three client cues at their verified contacts.
            System.out.println("CBLAST_REPLAY reason=missed-frame source=client-events damage=no");
            if(flash!=null) flash.close();
            if(smoke!=null) smoke.close();
            baseline.close();
            baseline=render(mc,.28f);
            flash=smoke=null;
            bestFlash=bestSmoke=0;
            rewatch=true;
            sample=0;
            for(var p:replay) CannonImpactFx.receive(p);
            TankVisuals.receive(contact);
            impactFrame(mc,.37f);
            return;
        }
        write(flash,"flash",flashInfo);
        write(smoke,"smoke",smokeInfo);
        flash.close(); smoke.close(); baseline.close();
        flash=smoke=baseline=null;
        beginSky(mc,false);
    }

    // A vertical range keeps the complete 209 m flight in the same loaded columns on a small private server.
    private static final int RISE=211;
    private static boolean sky, third;
    private static int savedDistance;
    private static BlockPos battery;
    private static NativeImage trail;
    private static double trailQuality;
    private static String trailInfo;
    private static volatile Series series;
    private static final class Series {
        final java.util.ArrayList<AutocannonShot> flying=new java.util.ArrayList<>();
        final int[] launched=new int[2], arrived=new int[2], tracers=new int[2];
        volatile int age;
        boolean powered;
        volatile boolean complete;
    }
    private static BlockPos post(int lane) { return battery.offset(lane==0?-7:7,0,0); }
    private static float skyPitch() { return third?-54:-67; }
    private static String view() { return third?"3p":"1p"; }

    private static void beginSky(Minecraft mc,boolean rear) {
        sky=true;
        third=rear;
        if(!rear) {
            savedDistance=mc.options.renderDistance().get();
            mc.options.renderDistance().set(16);
            mc.levelRenderer.allChanged();
        }
        frames=sample=0;
        trailQuality=0;
        series=null;
        mc.options.setCameraType(rear?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
        var server=mc.getSingleplayerServer();
        pending=CompletableFuture.runAsync(()->range(server.getPlayerList().getPlayer(playerId)),server);
    }

    private static void range(ServerPlayer player) {
        if(!third && !SKY_ONLY) {
            // Dismantle the already photographed fixture so it cannot cross the new sky view.
            for(int i=0;i<2;i++) level.removeBlock(gun(i),false);
            for(int x=-31;x<=31;x++) for(int z=-24;z<=22;z++) {
                int depth=Math.abs(z)<10 && Math.abs(x)<=20 ? 3 : 0;
                for(int y=-depth;y<=0;y++) {
                    BlockPos pos=origin.offset(x,y,z);
                    if(!level.isEmptyBlock(pos)) level.removeBlock(pos,false);
                }
            }
        }
        if(!third) {
            level.setDayTime(2600);
            battery=new BlockPos(origin.getX(),level.getMaxBuildHeight()-218,origin.getZ()+16);
            for(int i=0;i<2;i++) {
                var p=post(i);
                check(level.hasChunksAt(p.offset(-6,-12,-6),p.offset(6,RISE,6)),"sky columns");
                for(int dy=0;dy<=RISE;dy++) check(level.isEmptyBlock(p.above(dy)),"obstruction "+p.above(dy));
                for(int x=-6;x<=6;x++) for(int z=-6;z<=6;z++) {
                    var target=p.offset(x,RISE,z);
                    check(level.isEmptyBlock(target) && level.setBlock(target,Blocks.BEDROCK.defaultBlockState(),2),"stop");
                }
                var block=(i==0?AircraftCannonRegistry.HMG_127:AircraftCannonRegistry.GUN_HEAVY).get();
                check(level.setBlock(p,block.defaultBlockState().setValue(AircraftCannonBlock.FACING,Direction.UP),3),"up");
                var be=level.getBlockEntity(p);
                var tag=be.saveWithoutMetadata();
                byte[] belt=new byte[((AircraftCannonBlockEntity)be).rounds()];
                java.util.Arrays.fill(belt,CannonAmmo.API.code);
                tag.putByteArray("belt",belt);
                be.load(tag);
                check(((AircraftCannonBlockEntity)be).nextAmmo()==CannonAmmo.API,"gold tracer belt");
                level.sendBlockUpdated(p,level.getBlockState(p),level.getBlockState(p),2);
            }
            player.removeAllEffects();
            check(player.setGameMode(GameType.CREATIVE),"creative flight");
        }
        player.getAbilities().flying=true;
        player.onUpdateAbilities();
        player.setDeltaMovement(Vec3.ZERO);
        Vec3 vantage=Vec3.atCenterOf(battery).add(0,-9,third?18:8);
        player.teleportTo(level,vantage.x,vantage.y-player.getEyeHeight(),vantage.z,180,skyPitch());
        System.out.println("CBLAST_SKY "+view()+" playerEye="+vantage+" pitch="+skyPitch()+" battery="+battery+
                " stopY="+post(0).above(RISE).getY()+" ammo=AP-I");
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void stream(TickEvent.LevelTickEvent e) {
        Series s=series;
        if(!ENABLED || s==null || s.complete || failure!=null || level!=e.level) return;
        try {
            if(e.phase==TickEvent.Phase.START) {
                if(!s.powered) for(int i=0;i<2;i++) {
                    var p=post(i);
                    check(level.isEmptyBlock(p.east()) && level.setBlock(p.east(),Blocks.REDSTONE_BLOCK.defaultBlockState(),3)
                            && level.hasNeighborSignal(p),"sky trigger");
                }
                s.powered=true;
                return;
            }
            if(!s.powered) return;
            for(var shot:AutocannonBallisticsManager.active(level)) {
                if(shot.tickCount!=0) continue;
                int i=shot.profile()==AircraftCannonProfile.HMG_127?0:1;
                check((i==0 || shot.profile()==AircraftCannonProfile.HEAVY) && shot.ammoType()==CannonAmmo.API
                        && shot.getDeltaMovement().normalize().dot(UP)>.99,"sky shot");
                s.flying.add(shot);
                s.launched[i]++;
            }
            for(int k=s.flying.size()-1;k>=0;k--) {
                var shot=s.flying.get(k);
                if(!shot.isRemoved()) continue;
                s.flying.remove(k);
                int i=shot.profile()==AircraftCannonProfile.HMG_127?0:1;
                if(Math.abs(shot.position().y-post(i).above(RISE).getY())<.01) {
                    s.arrived[i]++;
                    if(shot.tracer()) s.tracers[i]++;
                }
            }
            if(s.age==109) for(int i=0;i<2;i++) level.removeBlock(post(i).east(),false);
            if(s.age>110 && s.flying.isEmpty()) {
                for(int i=0;i<2;i++) {
                    System.out.println("CBLAST_RANGE "+view()+" lane="+i+" rounds="+s.launched[i]+" arrivals="+s.arrived[i]
                            +" tracerHits="+s.tracers[i]+" distance="+(RISE-.5-(i==0?12.5:22)/16));
                    check(s.launched[i]>40 && s.arrived[i]>s.launched[i]*.75 && s.tracers[i]>=5,"short flight");
                }
                s.complete=true;
            }
            s.age++;
        } catch(Throwable ex) { failure=ex; }
    }

    private static void skyFrame(Minecraft mc,int t) { skyFrame(mc,t,false); }
    private static void skyFrame(Minecraft mc,int t,boolean rendered) {
        NativeImage image=rendered ? Screenshot.takeScreenshot(mc.getMainRenderTarget()) : render(mc,.47f);
        int w=image.getWidth(),h=image.getHeight(),a=0,b=0;
        for(int y=h/18;y<h*2/3;y++) for(int x=w/8;x<w*7/8;x++) {
            int c=image.getPixelRGBA(x,y),old=baseline.getPixelRGBA(x,y);
            int r=c&255,g=(c>>>8)&255,blue=(c>>>16)&255;
            if(r>146 && g>103 && r-blue> -42 && r-(old&255)>23 && g-((old>>>8)&255)>6) {
                if(x<w/2) a++; else b++;
            }
        }
        String info="source=live view="+mc.options.getCameraType()+" tick="+t+" camera="+
                mc.gameRenderer.getMainCamera().getPosition()+" warmPixels="+a+","+b;
        double score=(1.+a)*(1.+b);
        // Count bright samples across the whole flight, downweight a single saturated cluster.
        {
            int bands=0;
            for(int lane=0;lane<2;lane++) for(int band=0;band<12;band++) {
                int visible=0;
                for(int y=h/12+band*h/18;y<h/12+(band+1)*h/18;y++)
                    for(int x=lane==0?w/6:w/2;x<(lane==0?w/2:5*w/6);x++) {
                        int c=image.getPixelRGBA(x,y),old=baseline.getPixelRGBA(x,y);
                        if ((c&255)>190 && ((c>>8)&255)>140 && (c&255)-(old&255)>36 && ((c>>8)&255)-((old>>8)&255)>14) visible++;
                    }
                if (visible>1) bands++;
            }
            score=1000.*bands+Math.log(1+score);
            info+=" bands="+bands;
        }
        if(score>trailQuality) {
            if(trail!=null) trail.close();
            trail=image;
            trailQuality=score;
            trailInfo=info;
        } else image.close();
        System.out.println("CBLAST_SKY_FRAME "+info);
    }

    private static void skyTick(Minecraft mc) throws IOException {
        var s=series;
        if(s==null) {
            if(++sample<130 || frames<12 || !mc.level.getBlockState(post(0).above(RISE)).is(Blocks.BEDROCK)
                    || !mc.level.getBlockState(post(1).above(RISE)).is(Blocks.BEDROCK)) return;
            System.out.println("CBLAST_SKY_READY "+view()+" effectiveDistance="+mc.options.getEffectiveRenderDistance());
            baseline=render(mc,.47f);
            series=new Series();
            sample=0;
            return;
        }
        int elapsed=s.age;
        if(elapsed>=24 && elapsed<=112 && elapsed>=sample+2) {
            sample=elapsed;
            skyFrame(mc,elapsed);
        }
        if(!s.complete) return;
        check(trail!=null,"missed live series");
        write(trail,"tracer-"+view(),trailInfo);
        trail.close(); baseline.close();
        trail=baseline=null;
        if(!third) beginSky(mc,true);
        else {
            check(pictures==(SKY_ONLY?2:5),"picture count");
            finish(mc,"PASS");
        }
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent e) {
        if(ENABLED && !done && eye!=null && e.phase==TickEvent.Phase.END) {
            frames++;
            var s=series;
            if (s!=null && !s.complete && baseline!=null && s.age>=24 && s.age<=112)
                skyFrame(Minecraft.getInstance(),s.age,true);
        }
    }

    private static void finish(Minecraft mc,String status) throws IOException {
        done=true;
        if(sky) mc.options.renderDistance().set(savedDistance);
        System.out.println("CBLAST_DONE "+status+" pictures="+pictures+" replay="+rewatch);
        Files.move(Files.writeString(home.resolve("cannonblast.tmp"),status),
                home.resolve("cannonblast.done"),StandardCopyOption.ATOMIC_MOVE);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent e) throws Exception {
        if(!ENABLED || done || e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null || mc.getSingleplayerServer()==null
                || mc.getOverlay()!=null || mc.screen!=null || mc.isPaused()) return;
        try {
            check(++age<2400,"timeout sky="+sky+" third="+third+" frames="+frames+" sample="+sample);
            if(home==null) { if(age>=70) begin(mc); return; }
            if(failure!=null) throw new IllegalStateException("server",failure);
            if(pending!=null) {
                if(!pending.isDone()) return;
                pending.join();
                pending=null;
                frames=0;
            }
            if(sky) { skyTick(mc); return; }
            if(SKY_ONLY) { beginSky(mc,false); return; }
            if(baseline==null) {
                if(frames<10 || age<172) return;
                for(int i=0;i<3;i++) if(!mc.level.getBlockState(cell(i)).is(Blocks.DIRT)) return;
                baseline=render(mc,.28f);
                write(baseline,"before","source=live");
                pending=CompletableFuture.runAsync(CannonBlastProbe::power,mc.getSingleplayerServer());
                return;
            }
            impacts(mc);
        } catch(Throwable ex) {
            ex.printStackTrace();
            if(home==null) throw ex;
            finish(mc,"FAIL "+ex+" "+ex.getCause());
        }
    }
}
