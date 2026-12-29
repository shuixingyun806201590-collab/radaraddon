package com.yourname.radaraddon.cannon20probe;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.*;
import com.yourname.radaraddon.cannon.client.AircraftCannonRenderer;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;
import static com.yourname.radaraddon.cannon.AircraftCannonRegistry.*;

/**
 * Standalone TK-017 probe. A synchronized physical magazine and real redstone pulses only.
 * Partial-tick samples pass through the live GameRenderer with the same client world,
 * camera, production BER, shader, lighting and input state as the adjacent normal frames.
 * No calls to triggerEvent, no synthetic packets, no clock changes or NBT edits to guns.
 */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT)
public final class CannonBeltProbe {
    private static final boolean ACTIVE=Boolean.getBoolean("cannon20.belt")
            && System.getProperty("tk017.slot")!=null;
    private static final CannonAmmo[] ORDER={CannonAmmo.HEI,CannonAmmo.API,CannonAmmo.APHE,CannonAmmo.APDS,CannonAmmo.VT};
    private static final int MIXED=10;
    private static final List<Step> steps=new ArrayList<>();
    private enum Op { INSTALL, UNLOAD, LOAD, FIRE, HOLD, GRASS_FRONT, GRASS_SIDE, GRASS_FEED }
    private record Step(AircraftCannonProfile gun, Op op, String file, int rounds, int consumed, boolean mixed) {
        boolean action(){return op==Op.FIRE;}
        boolean grass(){return op==Op.GRASS_FRONT||op==Op.GRASS_SIDE||op==Op.GRASS_FEED;}
        boolean sample(){return action() && consumed==gun.volley;}
        CannonAmmo ammo(int i){
            if (mixed) return ORDER[i%ORDER.length];
            return (gun.capacity-i)%2==0?CannonAmmo.HEI:CannonAmmo.API;
        }
        Block block(){
            return switch(gun){
                case SINGLE_20 -> GUN.get();
                case SINGLE_30 -> GUN30.get();
                case SINGLE_40 -> GUN40.get();
                case SINGLE_57 -> GUN57.get();
                case SINGLE_75 -> GUN75.get();
                case ROTARY_20 -> GUN_ROTARY.get();
                case HEAVY -> GUN_HEAVY.get();
                case TWIN -> GUN_TWIN.get();
                case HMG_127 -> AircraftCannonRegistry.HMG_127.get();
                case BELLY_30 -> AircraftCannonRegistry.BELLY_30.get();
            };
        }
        String bank(){return CannonSoundRules.bank(gun);}
    }
    private static void plan(){
        steps.add(new Step(SINGLE_40,Op.INSTALL,"s40-00-default",80,0,false));
        steps.add(new Step(SINGLE_40,Op.UNLOAD,"s40-01-empty",0,0,false));
        steps.add(new Step(SINGLE_40,Op.LOAD,"s40-02-mixed",10,0,true));
        steps.add(new Step(SINGLE_40,Op.FIRE,"s40-04-after-one",9,1,true));
        steps.add(new Step(SINGLE_40,Op.FIRE,"s40-05-left-four",4,6,true));
        steps.add(new Step(SINGLE_40,Op.HOLD,"s40-06-hold-four",4,6,true));
        steps.add(new Step(SINGLE_40,Op.FIRE,"s40-07-left-two",2,8,true));
        steps.add(new Step(SINGLE_40,Op.FIRE,"s40-08-dry",0,10,true));
        steps.add(new Step(SINGLE_40,Op.LOAD,"s40-09-restocked",10,0,true));
        for(var gun: List.of(SINGLE_20,SINGLE_30,ROTARY_20,HEAVY,TWIN,SINGLE_57,SINGLE_75,AircraftCannonProfile.HMG_127)){
            String k=CannonSoundRules.bank(gun);
            steps.add(new Step(gun,Op.INSTALL,k+"-00-before",gun.capacity,0,false));
            steps.add(new Step(gun,Op.FIRE,k+"-02-after",gun.capacity-gun.volley,gun.volley,false));
        }
        var gun=AircraftCannonProfile.HMG_127;
        steps.add(new Step(gun,Op.GRASS_FRONT,"metal-h127-front",gun.capacity-1,1,false));
        steps.add(new Step(gun,Op.GRASS_SIDE,"metal-h127-side",gun.capacity-1,1,false));
        steps.add(new Step(gun,Op.GRASS_FEED,"metal-h127-feed",gun.capacity-1,1,false));
    }

    private static Path home,folder;
    private static ServerPlayer tester;
    private static BlockPos origin;
    private static final List<BlockPos> set=new ArrayList<>(),refs=new ArrayList<>();
    private static int fired,allShots,actualLoaded;
    private static volatile Step powered;
    private static volatile int finishedAt;
    private static volatile String failure;
    private static boolean done,busy;
    private static CompletableFuture<Void> pending;
    private static Step step;
    private static int index,age,stable,saved,animated,passes;
    private static float yaw,pitch;
    private static double fov;
    private static Vec3 eye;
    private static final Set<String> files=new HashSet<>();
    private static final Set<Long> sampleTicks=new HashSet<>();
    private static final Map<String,int[]> stills=new HashMap<>();
    private static float lastQ;
    private static int[] lastSample;
    private static int changedPairs;
    private static void check(boolean ok, String reason){
        if(!ok) throw new IllegalStateException("CBELT "+reason);
    }

    private static void begin(Minecraft mc) throws IOException {
        String id=System.getProperty("tk017.clientId","");
        Path path=Path.of("/tmp/tk017_pool/clients").resolve(id);
        var server=mc.getSingleplayerServer();
        check(id.matches("[a-f0-9]{32}") && path.equals(mc.gameDirectory.toPath().toRealPath())
                && path.resolve("saves/tk017").equals(server.getWorldPath(LevelResource.ROOT).toRealPath()),
                "refusing non-pool world");
        home=path;
        folder=Files.createDirectories(home.resolve("screenshots"));
        mc.options.hideGui=true;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        // Stabilize the camera only, so that inter-frame pixel changes measure the belt.
        mc.options.damageTiltStrength().set(0d);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        plan();
        UUID pilot=mc.player.getUUID();
        pending=CompletableFuture.runAsync(()->stage(server.getPlayerList().getPlayer(pilot)),server);
        System.out.println("CBELT_BEGIN world=tk017 real-redstone=true camera-shake=off client="+id);
    }

    private static void put(ServerLevel level,int x,int y,int z,Block b){
        BlockPos pos=origin.offset(x,y,z);
        check(level.hasChunkAt(pos) && level.isEmptyBlock(pos) && level.setBlock(pos,b.defaultBlockState(),2),
                "fixture position "+pos);
        set.add(pos);
    }

    private static void stage(ServerPlayer p){
        tester=p;
        var level=p.serverLevel();
        check(p.isSpectator()||p.setGameMode(GameType.SPECTATOR),"spectator");
        origin=p.blockPosition().above(24);
        for(int z=-6;z<=9;z++){
            for(int x=-4;x<=5;x++) put(level,x,-3,z,Blocks.SMOOTH_STONE);
            for(int y=-2;y<=4;y++) put(level,-4,y,z,Blocks.GRAY_CONCRETE);
        }
        for(int x=-2;x<=2;x++) for(int y=-2;y<=2;y++) put(level,x,y,-13,Blocks.BEDROCK);
        put(level,0,-2,0,Blocks.POLISHED_DEEPSLATE);
        check(level.isEmptyBlock(origin)&&level.isEmptyBlock(origin.below()),"occupied stand");
    }

    private static AircraftCannonBlockEntity gun(){
        return (AircraftCannonBlockEntity)tester.serverLevel().getBlockEntity(origin);
    }

    private static void interact(ItemStack supply, boolean empty){
        var level=tester.serverLevel();
        tester.setShiftKeyDown(empty);
        tester.setItemInHand(InteractionHand.MAIN_HAND,supply);
        var hit=new BlockHitResult(Vec3.atCenterOf(origin),Direction.EAST,origin,false);
        check(level.getBlockState(origin).use(level,tester,InteractionHand.MAIN_HAND,hit).consumesAction(),"use");
        if(!empty)check(tester.getMainHandItem().isEmpty(),"one-round supply not consumed");
        tester.setShiftKeyDown(false);
    }

    private static void service(boolean unload){
        check(tester.setGameMode(GameType.SURVIVAL),"survival interaction");
        if(unload) {
            interact(ItemStack.EMPTY,true);
            check(gun().rounds()==0,"failed to unload");
        } else {
            check(gun().rounds()==0,"reload not from empty");
            for(int i=0;i<MIXED;i++){
                var box=switch(ORDER[i%5]){
                    case HEI -> HEI.get();
                    case API -> API.get();
                    case APDS -> APDS.get();
                    case APHE -> APHE.get();
                    case VT -> VT.get();
                };
                ItemStack stack=new ItemStack(box);
                stack.getOrCreateTag().putInt("ammo",1);
                interact(stack,false);
                check(gun().rounds()==i+1,"reload count "+i);
                actualLoaded++;
            }
            fired=0;
        }
        check(tester.setGameMode(GameType.SPECTATOR),"restore spectator");
        tester.setDeltaMovement(Vec3.ZERO);
    }

    private static void staticRefs(ServerLevel level, Op op){
        if(op==Op.GRASS_FRONT){
            for(var p:set) level.removeBlock(p,false);
            set.clear();
            for(int x=-10;x<=10;x++) for(int z=-11;z<=12;z++) put(level,x,-1,z,Blocks.GRASS_BLOCK);
        }
        for(var p:refs)level.removeBlock(p,false);
        refs.clear();
        if(op==Op.GRASS_FRONT) refs.addAll(List.of(origin.west().north(),origin.west(2).north(),origin.east(2).north()));
        else refs.addAll(List.of(origin.offset(-1,0,1),origin.offset(-2,0,0),origin.offset(-1,0,2)));
        check(level.setBlock(refs.get(0),RadarAddonMod.HEAVY_RCWS_BARREL.get().defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH),3),"old barrel");
        check(level.setBlock(refs.get(1),Blocks.DEEPSLATE.defaultBlockState(),3),"deepslate");
        check(level.setBlock(refs.get(2),Blocks.IRON_BLOCK.defaultBlockState(),3),"iron");
    }
    private static void prepare(Step s){
        var level=tester.serverLevel();
        check(powered==null && !level.hasNeighborSignal(origin),"stand still firing");
        switch(s.op){
            case INSTALL -> {
                if(!level.isEmptyBlock(origin))level.removeBlock(origin,false);
                check(level.setBlock(origin,s.block().defaultBlockState()
                        .setValue(BlockStateProperties.FACING,Direction.NORTH),3),"install");
                fired=0;
            }
            case LOAD,UNLOAD -> service(s.op==Op.UNLOAD);
            case FIRE -> {
                check(gun().profile==s.gun && fired<s.consumed,"wrong weapon");
                powered=s;
                check(level.setBlock(origin.below(),Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState()
                        .setValue(BlockStateProperties.ATTACH_FACE,AttachFace.FLOOR)
                        .setValue(BlockStateProperties.POWERED,true),3)
                        && level.hasNeighborSignal(origin),"redstone on");
                return;
            }
            case GRASS_FEED,GRASS_FRONT,GRASS_SIDE -> staticRefs(level,s.op);
            case HOLD -> { check(fired==s.consumed && level.getGameTime()-finishedAt>=2,"hold interval"); return; }
        }
        check(gun()!=null && gun().profile==s.gun && gun().rounds()==s.rounds,"prepare "+s.file);
        tester.setDeltaMovement(Vec3.ZERO);
        tester.teleportTo(level,eye.x,eye.y-tester.getEyeHeight(),eye.z,yaw,pitch);
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void launch(TickEvent.LevelTickEvent e){
        if(!ACTIVE || tester==null || e.phase!=TickEvent.Phase.END || e.level!=tester.serverLevel())return;
        for(var shell:AutocannonBallisticsManager.active(tester.serverLevel()))
            if(shell.tickCount==0) recordRound(shell);
    }

    private static void recordRound(AutocannonShot shell){
        Step s=powered;
        if(s==null || fired>=s.consumed || shell.profile()!=s.gun || shell.ammoType()!=s.ammo(fired)) {
            failure="order, overfire or unexpected shot #"+fired+" actual="+shell.ammoType();
            return;
        }
        ++fired;
        ++allShots;
        System.out.println("CBELT_SHOT "+s.bank()+" shot="+fired+" type="+shell.ammoType()
                +" serverTick="+tester.serverLevel().getGameTime());
    }

    @SubscribeEvent public static void server(TickEvent.ServerTickEvent e){
        Step s=powered;
        if(!ACTIVE || s==null || e.phase!=TickEvent.Phase.END || fired<s.consumed)return;
        var level=tester.serverLevel();
        check(gun().rounds()==s.rounds,"server count "+s.file);
        check(level.removeBlock(origin.below(),false) && !level.hasNeighborSignal(origin),"redstone off");
        finishedAt=(int)level.getGameTime();
        powered=null;
    }

    private static void camera(double x,double y,double z,double dx,double dy,double dz,double degrees){
        eye=Vec3.atCenterOf(origin).add(x+dx,y+dy,z+dz);
        yaw=(float)Math.toDegrees(Math.atan2(dx,-dz));
        pitch=(float)Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz)));
        fov=degrees;
    }

    private static void compose(Step s){
        if(s.op==Op.GRASS_FRONT){camera(0,.03,-1,0,1.15,-6.65,31);return;}
        if(s.op==Op.GRASS_SIDE){camera(-.34,.15,.55,5.1,2.8,-.58,34);return;}
        if(s.op==Op.GRASS_FEED){camera(.16,.15,1.22,2.5,1,-.42,29);return;}
        switch(s.gun){
            case HMG_127 -> camera(.16,.21,1.26,1.04,.38,-.18,32);
            case SINGLE_20 -> camera(.25,.035,1.50,1.14,.24,-.08,26);
            case SINGLE_30 -> camera(.41,.08,1.75,1.50,.35,-.10,28);
            case ROTARY_20 -> camera(.20,.21,1.77,1.62,.75,-.11,30);
            case TWIN -> camera(.32,.03,1.85,1.26,.34,-.09,28);
            case HEAVY -> camera(.35,.51,2.99,2.10,1.10,-.14,31);
            case SINGLE_40 -> camera(.36,.44,2.33,1.68,.63,-.10,30);
            case SINGLE_57 -> camera(.38,.42,3.08,1.65,.55,-.11,30);
            case SINGLE_75 -> camera(.35,-.46,3.32,1.65,-.56,-.11,30);
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov e){
        if(ACTIVE && !done && step!=null && e.usedConfiguredFov())e.setFOV(fov);
    }

    private static boolean ready(Minecraft mc){
        var cam=mc.gameRenderer.getMainCamera();
        return cam.getPosition().distanceTo(eye)<.07 && Math.abs(Mth.wrapDegrees(cam.getYRot()-yaw))<.24
                && Math.abs(cam.getXRot()-pitch)<.24 && mc.level.getBlockState(origin).is(step.block())
                && (!step.grass() || (mc.level.getBlockState(origin.below()).is(Blocks.GRASS_BLOCK)
                && mc.level.getBlockState(refs.get(0)).is(RadarAddonMod.HEAVY_RCWS_BARREL.get())
                && mc.level.getBlockState(refs.get(1)).is(Blocks.DEEPSLATE)
                && mc.level.getBlockState(refs.get(2)).is(Blocks.IRON_BLOCK)));
    }

    private static void verify(AircraftCannonBlockEntity be,int offset,int left){
        check(be.profile==step.gun && be.beltRound(-1)==null,"profile or negative offset");
        for(int i=0;i<left;i++)
            check(be.beltRound(i)==step.ammo(offset+i),step.file+" wrong slot "+i+" type="+be.beltRound(i));
        check(be.beltRound(left)==null,"missing empty slot "+left);
    }

    private static int[] capture(Minecraft mc,String name,String info) throws IOException{
        Path file=folder.resolve(name+".png");
        check(files.add(name)&&!Files.exists(file),"duplicate "+name);
        try(NativeImage image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            image.writeToFile(file);
            check(Files.size(file)>1024,"empty frame");
            int w=image.getWidth(),h=image.getHeight();
            int[] pixels=new int[(w/3)*(h/3)];
            int j=0,light=0,dark=0;
            for(int y=0;y<h/3;y++)for(int x=0;x<w/3;x++){
                int rgb=image.getPixelRGBA(w/6+2*x,h/6+2*y);
                pixels[j++]=rgb;
                int value=(rgb&255)+(rgb>>8&255)+(rgb>>16&255);
                if(value<260)dark++;
                if(value>125)light++;
            }
            check(dark>50&&light>50,"blank or missing model "+name);
            saved++;
            System.out.println("CBELT_WRITE "+name+" "+info);
            return pixels;
        }
    }
    private static int changed(int[] a,int[] b){
        check(a.length==b.length,"window resized");
        int count=0;
        for(int i=0;i<a.length;i++){
            int u=a[i],v=b[i];
            if(Math.abs((u&255)-(v&255))+Math.abs((u>>8&255)-(v>>8&255))+Math.abs((u>>16&255)-(v>>16&255))>28)count++;
        }
        return count;
    }

    private static String prefix(AircraftCannonBlockEntity be){
        StringBuilder result=new StringBuilder();
        for(int i=0;i<10;i++){
            CannonAmmo a=be.beltRound(i);
            result.append(a==null?"-":Integer.toString(a.code));
        }
        return result.toString();
    }

    // Runs synchronously on the client thread as soon as an actual firing event arrives.
    // Neither logical side is rewound. Rendering extra partials never consumes a round.
    private static void sample(Minecraft mc,AircraftCannonBlockEntity be) throws IOException{
        if(!step.sample() || busy || be.profile!=step.gun || be.rounds()!=step.rounds)return;
        long now=mc.level.getGameTime();
        float middle=be.beltAdvance(.5f);
        if(middle<=0 || sampleTicks.contains(now))return;
        check(mc.getBlockEntityRenderDispatcher().getRenderer(be) instanceof AircraftCannonRenderer,"production BER");
        check(Math.abs(middle/step.gun.volley-.125f)<.003f || Math.abs(middle/step.gun.volley-.875f)<.003f,
                "unexpected advance "+middle);
        sampleTicks.add(now);
        if(step.gun!=SINGLE_40 && step.gun!=AircraftCannonProfile.HMG_127 && passes>0)return;
        busy=true;
        try {
            float[] times=step.gun==SINGLE_40 || step.gun==AircraftCannonProfile.HMG_127
                    ? new float[]{.12f,.38f,.62f,.88f} : new float[]{.61f};
            for(float part:times){
                float q=be.beltAdvance(part);
                check(Float.isFinite(q) && q>lastQ && q<step.gun.volley,"non-monotone advance "+q);
                lastQ=q;
                verify(be,0,step.rounds+step.gun.volley);
                String slots=prefix(be);
                mc.getMainRenderTarget().bindWrite(true);
                RenderSystem.clear(16640,Minecraft.ON_OSX);
                FogRenderer.setupNoFog();
                RenderSystem.enableCull();
                mc.gameRenderer.render(part,Util.getNanos(),true);
                check(mc.level.getGameTime()==now && be.rounds()==step.rounds && be.beltRound(0)==step.ammo(0),
                        "state changed by render");
                String name=step.bank()+(step.gun==SINGLE_40?"-03-motion-":"-01-motion-")+String.format(Locale.ROOT,"%02d",++passes);
                int[] pixels=capture(mc,name,"source=partial-resample t="+now+" fraction="+part+" advance="+q
                        +" count="+be.rounds()+" slots="+slots);
                if(lastSample!=null && changed(lastSample,pixels)>40)changedPairs++;
                lastSample=pixels;
            }
        } finally { busy=false; }
    }
    private static void takeStill(Minecraft mc,AircraftCannonBlockEntity be)throws IOException{
        check(mc.getBlockEntityRenderDispatcher().getRenderer(be) instanceof AircraftCannonRenderer,"lost production BER");
        check(be.beltAdvance(.5f)==0 && be.rounds()==step.rounds,"resting count");
        verify(be,step.consumed,step.rounds);
        if(step.sample()){
            boolean many=step.gun==SINGLE_40||step.gun==AircraftCannonProfile.HMG_127;
            check(passes>0 && (!many || passes>=4 && changedPairs>=2),"no visible steps "+step.file);
            ++animated;
            System.out.println("CBELT_MOTION PASS "+step.bank()+" samples="+passes+" changed_pairs="+changedPairs
                    +" client_ticks="+sampleTicks.size());
        }
        int[] pixels=capture(mc,step.file,"source=live count="+be.rounds()+" slots="+prefix(be)
                +" settled="+stable+" clientTick="+mc.level.getGameTime());
        if(step.gun!=SINGLE_40)return;
        String compare=switch(step.op){
            case HOLD -> "s40-05-left-four";
            case LOAD -> step.file.equals("s40-09-restocked")?"s40-02-mixed":"s40-01-empty";
            case FIRE -> step.rounds==0?"s40-01-empty":step.rounds==9?"s40-02-mixed":null;
            default -> null;
        };
        if(compare!=null){
            int delta=changed(stills.get(compare),pixels);
            boolean same=step.op==Op.HOLD || step.rounds==0 || step.file.equals("s40-09-restocked");
            System.out.println("CBELT_COMPARE "+compare+" vs "+step.file+" changed="+delta+"/"+pixels.length+" expectSame="+same);
            check(same?delta<pixels.length/15:delta>100,"unexpected resting image "+step.file);
        }
        stills.put(step.file,pixels);
    }

    private static void finish()throws IOException{
        check(animated==9 && allShots==22 && actualLoaded==20 && saved==files.size(),"incomplete run");
        System.out.println("CBELT_DONE PASS guns="+animated+" shots="+allShots+" reload="+actualLoaded+" pictures="+saved);
        Files.move(Files.writeString(home.resolve("cannonbelt.tmp"),"PASS"),home.resolve("cannonbelt.done"),
                StandardCopyOption.ATOMIC_MOVE);
        done=true;
    }

    private static boolean usable(Minecraft mc){
        return mc.level!=null && mc.player!=null && mc.getSingleplayerServer()!=null && !mc.isPaused()
                && mc.screen==null && mc.getOverlay()==null;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent e)throws IOException{
        if(!ACTIVE||done||busy)return;
        Minecraft mc=Minecraft.getInstance();
        if(!usable(mc))return;
        check(failure==null,failure);
        // Sample before and after each logical client tick. The animation lasts two ticks
        // and the software renderer can otherwise miss both between ordinary video frames.
        if(step!=null && step.sample() && mc.level.getBlockEntity(origin) instanceof AircraftCannonBlockEntity be)
            sample(mc,be);
        if(e.phase!=TickEvent.Phase.END)return;
        if(pending!=null){
            if(!pending.isDone())return;
            pending.join();
            pending=null;
        }
        if(home==null){
            if(++age>=65)begin(mc);
            return;
        }
        if(step==null){
            if(index==steps.size()){finish();return;}
            step=steps.get(index);
            compose(step);
            age=stable=passes=changedPairs=0;
            lastQ=0;
            lastSample=null;
            sampleTicks.clear();
            Step scene=step;
            System.out.println("CBELT_SCENE "+scene.file+" expected="+scene.rounds);
            pending=CompletableFuture.runAsync(()->prepare(scene),mc.getSingleplayerServer());
            return;
        }
        check(++age<340,"timeout "+step.file+" age="+age+" serverShots="+fired+" client="+mc.level.getBlockEntity(origin));
        if(powered!=null || !ready(mc) || !(mc.level.getBlockEntity(origin) instanceof AircraftCannonBlockEntity be)
                || be.profile!=step.gun || be.rounds()!=step.rounds || be.beltAdvance(.5f)!=0)stable=0;
        else stable++;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void render(TickEvent.RenderTickEvent e)throws IOException{
        if(!ACTIVE||done||busy||step==null)return;
        Minecraft mc=Minecraft.getInstance();
        if(!usable(mc)||!(mc.level.getBlockEntity(origin) instanceof AircraftCannonBlockEntity be))return;
        if(e.phase==TickEvent.Phase.START){
            if(step.sample())sample(mc,be);
            return;
        }
        int wait=index==0?36:step.action()?29:step.op==Op.HOLD?14:12;
        // Allow queued world-time corrections to settle after inventory operations and between stills.
        if (step.op==Op.LOAD || step.op==Op.INSTALL) wait+=18;
        if(pending!=null || powered!=null || stable<wait || !ready(mc))return;
        takeStill(mc,be);
        step=null;
        index++;
    }
}
