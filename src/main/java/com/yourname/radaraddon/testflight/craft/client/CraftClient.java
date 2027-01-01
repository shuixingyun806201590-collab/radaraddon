package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.client.eo.CannonSoftTrack;
import com.yourname.radaraddon.testflight.craft.*;
import com.yourname.radaraddon.client.eo.RackSeekerTile;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import net.minecraft.client.Minecraft;
import com.yourname.radaraddon.cannon.seat.SeatCannonClient;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.MissileChaseCamController;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CraftClient {
    static CraftStatePacket state;
    static net.minecraft.nbt.CompoundTag layout=new net.minecraft.nbt.CompoundTag();
    static net.minecraft.world.phys.Vec3 nose(){
        return net.minecraft.world.phys.Vec3.atLowerCornerOf(net.minecraft.core.Direction.from2DDataValue(state.nose()).getNormal());
    }
    static boolean observing(){
        return com.yourname.radaraddon.client.CameraOwnership.observerBlocked()
            || (RackSeekerTile.controlling() && !RackSeekerTile.shortControl() && (!FlightPhotoView.cinematic() || !RackSeekerTile.flightFollowing()))
            || com.yourname.radaraddon.client.observer.ObserverController.active();
    }
    // A seat with no flight lease can still operate a stand-alone weapon.
    public static boolean flightControlActive(){return state!=null && layout.getBoolean("engineOn");}
    public static boolean rotaryView(){return state!=null && layout.getBoolean("rotary");}
    public static boolean coldSeat(){return state!=null && !flightControlActive();}
    private static boolean enginePressed;
    static boolean engineContext(){
        var mc=Minecraft.getInstance();
        return state!=null && mc.screen==null && mc.isWindowActive() && mc.player!=null && mc.player.isAlive()
            && mc.player.getVehicle()!=null && mc.level==level && !mc.isPaused() && mc.getOverlay()==null;
    }
    public static boolean reservesEngineKey(net.minecraft.client.KeyMapping key){
        return engineContext() && key.getKey().equals(CraftKeys.ENGINE.getKey());
    }
    // Only the physical press is an edge. OS key repeat must not restart the ramp.
    @SubscribeEvent public static void engineKey(net.minecraftforge.client.event.InputEvent.Key e){
        if(e.getAction()==org.lwjgl.glfw.GLFW.GLFW_PRESS && engineContext()
                && CraftKeys.ENGINE.matches(e.getKey(),e.getScanCode()))enginePressed=true;
    }
    @SubscribeEvent public static void engineMouse(net.minecraftforge.client.event.InputEvent.MouseButton.Post e){
        if(e.getAction()==org.lwjgl.glfw.GLFW.GLFW_PRESS && engineContext()
                && CraftKeys.ENGINE.matchesMouse(e.getButton()))enginePressed=true;
    }
    private static void swallow(net.minecraft.client.KeyMapping key){
        if(key.getKey().equals(CraftKeys.RUDDER_LEFT.getKey()) || key.getKey().equals(CraftKeys.RUDDER_RIGHT.getKey()))
            while(key.consumeClick()){}
    }
    private static Object level;
    private static double wheel;
    static int ejectTicks;
    static final int EJECT_HOLD=8;
    private static final CraftAim aim=new CraftAim();
    private static final CraftAim sightTarget=new CraftAim();
    private static final CraftAim view=new CraftAim();
    private static final FlightPhotoGimbal gimbal=new FlightPhotoGimbal();
    private static Vec3 photoPosition;
    private static float photoRoll;
    private static boolean detached, directing;
    private static long lastView;
    private static boolean aimReady;
    /** Last main-pass pose; never a nested feed or the aircraft control direction. */
    public static Vec3 photoPosition(){
        return System.nanoTime()-lastView>250_000_000L?null:photoPosition;
    }
    public static float photoYaw(){return (float)view.yaw();}
    public static float photoPitch(){return (float)view.pitch();}
    public static float photoRoll(){return photoRoll;}
    public static boolean photoSlewing(){return directing && gimbal.slewing(System.nanoTime());}
    static Vec3 photoInput(){
        return directing ? Vec3.directionFromRotation((float)gimbal.inputPitch(),(float)gimbal.inputYaw()).normalize() : null;
    }
    static void resetPhoto(){
        if(photoRoll!=0)HudWorldProjector.setViewRoll(0);
        photoPosition=null;photoRoll=0;lastView=0;
        detached=directing=false;
        gimbal.reset(view);
    }
    private static void detach(){
        if(!detached)view.set(aim.yaw(),aim.pitch());
        if(!directing)gimbal.begin(view);
        detached=directing=true;
    }
    private static double updateView(){
        long now=System.nanoTime();
        double dt=lastView==0?0:Math.max(0,Math.min(.2,(now-lastView)*1e-9));
        lastView=now;
        if(FlightPhotoView.selected()){
            detach();
        }else if(detached){
            directing=false;
            double dx=Math.IEEEremainder(aim.yaw()-view.yaw(),360),dy=aim.pitch()-view.pitch();
            double blend=1-Math.exp(-dt*12);
            view.move(dx*blend,dy*blend);
            if(Math.hypot(dx,dy)<.08)detached=false;
        }
        if(!detached)view.set(aim.yaw(),aim.pitch());
        return dt;
    }
    private static void orientPhoto(Vec3 at,Vec3 previousEye,Object ship,double dt){
        if(directing && FlightPhotoView.cinematic()){
            var soft=CannonSoftTrack.follow(at);
            var point=soft!=null ? soft : FlightPhotoView.trackPoint();
            boolean stabilize=point==null && com.yourname.radaraddon.client.eo.FlightPhotoOptics.stabilized()!=null;
            if(stabilize)point=com.yourname.radaraddon.client.eo.FlightPhotoOptics.stabilized();
            Vec3 offset=point==null?null:point.subtract(at);
            boolean follow=offset!=null && Double.isFinite(offset.lengthSqr()) && offset.lengthSqr()>1e-6;
            double yaw=view.yaw(),pitch=view.pitch();
            if(follow){
                double horizontal=Math.hypot(offset.x,offset.z);
                if(horizontal>1e-6)yaw=Math.toDegrees(Math.atan2(-offset.x,offset.z));
                pitch=Math.toDegrees(Math.atan2(-offset.y,horizontal));
                if(!stabilize && FlightPhotoView.sliding() && previousEye!=null)
                    gimbal.compensateSlide(view,soft!=null,point.x-previousEye.x,point.y-previousEye.y,
                            point.z-previousEye.z,yaw,pitch);
            }
            FlightPhotoView.compose(gimbal,follow || RackSeekerTile.followNose());
            if(soft!=null && follow)gimbal.soft(view,dt,yaw,pitch);
            else if(stabilize && follow)gimbal.stabilize(view,yaw,pitch);
            else gimbal.update(view,dt,follow,yaw,pitch);
        }
        double mix=FlightPhotoView.cinematic()?FlightPhotoView.blend():0;
        photoRoll=gimbal.bank(mix>0 && ship!=null?FlightPhotoMount.rightY(ship):0,mix,dt);
    }
    private static boolean cameraBroken;
    private static java.lang.reflect.Method cameraRotation;
    /** Manual seats keep the ordinary camera and mouse except while explicitly using the short-T lens. */
    public static boolean ownsView(){
        return flightControlActive() && !LaserPodClientController.isActive()
                && (pilotInput() || FlightPhotoView.selected() && manualLens());
    }

    public static int turretMode(){
        if(!flightControlActive())return 0;
        var mc=Minecraft.getInstance();
        return level==mc.level && mc.player!=null && mc.player.isAlive()
                && mc.player.getVehicle() instanceof com.yourname.radaraddon.bread.entity.Seat2Entity ? state.mode() : 0;
    }

    private static boolean manualLens(){
        return turretMode()==2 && cameraAvailable()
                && com.yourname.radaraddon.client.eo.FlightPhotoSource.turret(Minecraft.getInstance())!=null;
    }

    public static boolean canPhoto(){
        return flightControlActive() && !LaserPodClientController.isActive() && (pilotInput() || manualLens());
    }

    static void beginManualLens(){
        if(turretMode()!=2)return;
        resetPhoto();
        var camera=Minecraft.getInstance().gameRenderer.getMainCamera();
        view.set(camera.getYRot(),camera.getXRot());
        detached=true;
    }

    private static boolean pilotInput(){
        return flightControlActive() && state.mode()==1 && cameraAvailable();
    }
    private static boolean cameraAvailable(){
        var mc=Minecraft.getInstance();
        return !cameraBroken&&mc.level==level&&mc.player!=null&&mc.player.isAlive()
                && mc.player.getVehicle()!=null
                && !(mc.player.getVehicle() instanceof com.yourname.radaraddon.testflight.craft.EscapeSeat)
            &&!com.yourname.radaraddon.client.CameraOwnership.observerBlockedExceptPod()
            &&!com.yourname.radaraddon.client.CameraOwnership.feedCapturing()
            &&!com.yourname.radaraddon.client.observer.ObserverController.active();
    }
    /** Render the actual nose, including bank and pitch, rather than the commanded aim. */
    public static Vec3 podForward(Object ship) {
        if (ship == null || !pilotInput()) return null;
        return com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(ship, nose(), true);
    }

    private static void initAim(){
        if(aimReady)return;
        var v=com.yourname.radaraddon.client.ControlCraftCameraCompat.lookVec(Minecraft.getInstance()).normalize();
        aim.set(Math.toDegrees(Math.atan2(-v.x,v.z)),Math.toDegrees(Math.asin(-CraftMix.clamp(v.y,-1,1))));aimReady=true;
    }
    /** The same world direction sent to flight control and shown by the central white ring. */
    public static net.minecraft.world.phys.Vec3 aimDirection(){
        if(state==null || state.mode()!=1 || !ownsView())return null;
        initAim();
        return net.minecraft.world.phys.Vec3.directionFromRotation((float)aim.pitch(),(float)aim.yaw());
    }
    /** Called at the existing mouse ownership point, before passenger pitch is clamped/transformed. */
    public static boolean mouse(double yaw,double pitch){
        if(!flightControlActive())return false;
        var mc=Minecraft.getInstance();
        boolean noseControl = com.yourname.radaraddon.client.LaserPodClientController.controlsNose();
        if(!(noseControl ? pilotInput() : ownsView()) || mc.screen!=null || !mc.isWindowActive())return false;
        if(!noseControl && com.yourname.radaraddon.client.HeadTrackRenderer.captureCraftHudMouse(yaw*.15,pitch*.15))return true;
        initAim();double factor=.075*Math.max(1,layout.getInt("sense"));
        if(!noseControl && FlightPhotoView.selected()){
            detach();
            if(!FlightPhotoView.cinematic())view.move(yaw*factor,pitch*factor);
            else if(CannonSoftTrack.isLocked())
                CannonSoftTrack.nudge(yaw*factor,pitch*factor,FlightPhotoView.zoom(),photoRoll);
            else if(gimbal.mouse(yaw*factor,pitch*factor,FlightPhotoView.zoom(),photoRoll,System.nanoTime()))
                FlightPhotoView.breakTrack();
        }else aim.move(yaw*factor,pitch*factor);
        return true;
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void camera(net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles e){
        var mc=Minecraft.getInstance();
        if(!ownsView()||e.getCamera()!=mc.gameRenderer.getMainCamera()
                ||com.yourname.radaraddon.client.ShaderPipelineCompat.shadowPass())return;
        Vec3 previousEye=photoPosition;
        photoPosition=null;
        initAim();double dt=updateView();
        try {
            var ship=com.yourname.radaraddon.vs2.VsPhysics.seatedShip(mc.player);
            net.minecraft.world.phys.Vec3 at;
            if(mc.options.getCameraType().isFirstPerson() || FlightPhotoView.cinematic() && FlightPhotoView.blend()>=1){
                at=mc.player.getEyePosition((float)e.getPartialTick());
                if(com.yourname.radaraddon.vs2.VsPhysics.isShipyardBlock(mc.level,mc.player.blockPosition()))
                    at=com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,at,true);
            }else{
                var bounds=com.yourname.radaraddon.vs2.VsPhysics.localBounds(ship);if(bounds==null)return;
                var pivot=com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,bounds.getCenter(),true);if(pivot==null)return;
                double distance=CraftMix.clamp(Math.max(bounds.getXsize(),bounds.getZsize())*.9,12,64);
                // Keep the returning third-person orbit on the aircraft aim while the lens looks elsewhere.
                CraftAim orbit=FlightPhotoView.cinematic()?aim:view;
                var look=Vec3.directionFromRotation((float)orbit.pitch(),(float)orbit.yaw());
                var up=Vec3.directionFromRotation((float)orbit.pitch()-90,(float)orbit.yaw());
                at=pivot.subtract(look.scale(distance)).add(up.scale(distance*.16)).add(0,6,0);
                // Same loaded client-side ray as the crew orbit camera, excluding our own aircraft.
                var hit=org.valkyrienskies.mod.common.world.RaycastUtilsKt.clipIncludeShips(mc.level,
                    new net.minecraft.world.level.ClipContext(pivot,at,net.minecraft.world.level.ClipContext.Block.VISUAL,
                    net.minecraft.world.level.ClipContext.Fluid.NONE,mc.player),true,com.yourname.radaraddon.vs2.VsPhysics.shipId(ship));
                if(hit!=null&&hit.getType()!=net.minecraft.world.phys.HitResult.Type.MISS){
                    var ray=at.subtract(pivot);double length=ray.length();
                    if(length>1e-5)at=pivot.add(ray.scale(Math.max(0,pivot.distanceTo(hit.getLocation())-.3)/length));
                }
            }
            if(at==null)return;
            at=FlightPhotoView.position(mc,ship,at,(float)view.pitch(),dt);
            // Resolve hull clearance first so the gimbal, HUD and EO all sample the same final eye.
            if(directing && FlightPhotoView.cinematic())
                at=RackSeekerTile.clearCamera(ship,at,Vec3.directionFromRotation(photoPitch(),photoYaw()),dt);
            orientPhoto(at,previousEye,ship,dt);
            com.yourname.radaraddon.client.CameraPositions.set(e.getCamera(),at);
            // Viewport angles alone change the render matrix, not Camera's look/up vectors used by HUDs and weapons.
            if(cameraRotation==null)cameraRotation=net.minecraftforge.fml.util.ObfuscationReflectionHelper.findMethod(
                net.minecraft.client.Camera.class,"m_90572_",float.class,float.class);
            cameraRotation.invoke(e.getCamera(),(float)view.yaw(),(float)view.pitch());
            e.setYaw((float)view.yaw());e.setPitch((float)view.pitch());e.setRoll(photoRoll);
            com.yourname.radaraddon.client.ClientRecoilHandler.applyCannonShake(e);
            HudWorldProjector.setViewRoll(photoRoll);
            photoPosition=at;
        }catch(ReflectiveOperationException|RuntimeException ex){
            cameraBroken=true;
            state=null; // Stop heartbeat: the server safely releases the lease if view ownership fails.
            clearStrain();
            FlightPhotoView.reset();
            RackSeekerTile.stopFlightFollow();
            com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[CraftFly] camera disabled after failure",ex);
        }
    }
    @SubscribeEvent public static void scroll(net.minecraftforge.client.event.InputEvent.MouseScrollingEvent e){
        if(!flightControlActive())return;
        var mc=Minecraft.getInstance();
        if(mc.level!=level || mc.player==null || mc.player.getVehicle()==null || mc.screen!=null || !mc.isWindowActive())return;
        if(com.yourname.radaraddon.client.HeadTrackRenderer.altInteractionWanted()){wheel=0;return;}
        if(FlightPhotoView.scroll(e.getScrollDelta())){wheel=0;e.setCanceled(true);return;}
        if(observing()){wheel=0;return;}
        if(Double.isFinite(e.getScrollDelta()))wheel=CraftMix.clamp(wheel+e.getScrollDelta(),-8,8);
        e.setCanceled(true);
    }
    // Only this packet can supply live readings. The merged layout can still contain old telemetry.
    static net.minecraft.nbt.CompoundTag flightReadings(){
        if(!flightControlActive() || layout.getBoolean("rotary"))return null;
        var info=state.layout();
        return info!=null && info.contains("gLoad") && Float.isFinite(info.getFloat("gLoad")) ? info : null;
    }
    private static int strainSeat=-1, strainTick;
    private static float strainFrom, strainTo;
    private static void clearStrain(){
        strainSeat=-1;
        strainFrom=strainTo=0;
    }
    private static boolean cockpit(Minecraft mc){
        return flightControlActive() && mc.level!=null && mc.level==level && mc.getConnection()!=null
            && mc.player!=null && mc.player.isAlive() && !mc.player.isSpectator() && mc.player.getVehicle()!=null
            && !(mc.player.getVehicle() instanceof EscapeSeat) && mc.getCameraEntity()==mc.player
            && mc.options.getCameraType().isFirstPerson() && !FlightPhotoView.visible() && !observing();
    }
    static float strain(Minecraft mc,float partial){
        if(strainSeat==-1)return 0;
        if(!cockpit(mc) || mc.player.getVehicle().getId()!=strainSeat || mc.player.tickCount-strainTick>20){
            clearStrain();
            return 0;
        }
        float t=Math.min(1,Math.max(0,(mc.player.tickCount-strainTick+partial)/4f));
        return strainFrom+(strainTo-strainFrom)*t;
    }
    private static void sampleStrain(Minecraft mc,boolean changed){
        var info=flightReadings();
        float next=info==null?0:info.getFloat("gStrain");
        if(!Float.isFinite(next) || Math.abs(next)<=.15f || !cockpit(mc)){
            clearStrain();
            return;
        }
        // Blend only consecutive readings from the same cockpit, never across a camera cut.
        strainFrom=changed || next*strainTo<=0 ? 0 : strain(mc,0);
        strainTo=Math.max(-1,Math.min(1,next));
        strainSeat=mc.player.getVehicle().getId();
        strainTick=mc.player.tickCount;
    }
    // Full airframe snapshots and phase-only packets use the same fields on every engine type.
    private static long layoutToken;
    static boolean updateState(CraftStatePacket p){
        boolean full=p.layout()!=null && p.layout().contains("parts");
        if(full)layout=p.layout();
        else{
            if(layoutToken!=p.token())layout=new net.minecraft.nbt.CompoundTag();
            if(p.layout()!=null)layout.merge(p.layout());
        }
        layoutToken=p.token();
        state=p.mode()==1 || p.mode()==2?p:null;
        return full;
    }
    static CraftInputPacket coldInput(boolean pressed){
        return coldSeat() && pressed ? new CraftInputPacket(state.token(),PropellerEngine.TOGGLE,0,state.yaw(),state.pitch()) : null;
    }
    public static void receive(CraftStatePacket p){
        var mc=Minecraft.getInstance();
        if(p.mode()==3){
            boolean pod=com.yourname.radaraddon.client.LaserPodClientController.isActive();
            if(pod)com.yourname.radaraddon.client.LaserPodClientController.exit();
            if(state!=null && state.mode()==1 && mc.player!=null){
                float yaw=(float)(pod?aim.yaw():view.yaw()),pitch=(float)(pod?aim.pitch():view.pitch());
                mc.player.setYRot(yaw);mc.player.yRotO=yaw;
                mc.player.setXRot(pitch);mc.player.xRotO=pitch;
                if(!pod)EscapeSeatRenderer.takeView(mc);
            }
            com.yourname.radaraddon.client.HeadTrackRenderer.deactivate();
            com.yourname.radaraddon.client.HeadTrackRenderer.deactivateFcr();
            if(mc.player!=null)com.yourname.radaraddon.vs2.VsPhysics.clearShipDrag(mc.player);
        }
        boolean changed=state==null || state.token()!=p.token();
        boolean wasFlying=flightControlActive();
        boolean redirect=changed || state.mode()!=p.mode() || state.nose()!=p.nose();
        boolean full=updateState(p);
        boolean powerChange=wasFlying!=flightControlActive();
        if(changed || powerChange){
            enginePressed=false;ejectTicks=0;
            CraftKeys.resetControls();
            SeatCannonClient.cancel();
            if(coldSeat()){
                if(MissileChaseCamController.isActive())MissileChaseCamController.exit();
                if(LaserPodClientController.isActive())LaserPodClientController.exit();
                HeadTrackRenderer.park();
            }
        }
        if(redirect || powerChange){
            RackSeekerTile.stopFlightFollow();
            wheel=0;cameraBroken=false;FlightPhotoView.reset();
            aim.set(p.yaw(),p.pitch());aimReady=true;detached=false;view.set(p.yaw(),p.pitch());
        }
        if(changed)FlightPanel.clearNavigation();
        level=mc.level;
        sampleStrain(mc,redirect || powerChange);
        if(mc.screen instanceof FlightPanel screen){
            if(state==null)screen.onClose();
            else if(full)screen.refresh();
        }
    }
    @SubscribeEvent public static void disconnect(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event){
        layoutToken=0;
        level=null;
        if(state!=null)leaveControls();
    }
    private static void leaveControls(){
        clearStrain();
        state=null;wheel=0;aimReady=false;FlightPhotoView.reset();RackSeekerTile.stopFlightFollow();
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        var mc=Minecraft.getInstance();
        if(state==null)return;
        if(mc.level!=level || mc.player==null || mc.player.getVehicle()==null || mc.getConnection()==null){
            if(mc.level!=level || mc.getConnection()==null)layoutToken=0;
            leaveControls();
            return;
        }
        if(e.phase==TickEvent.Phase.START){
            if(flightControlActive() && mc.screen==null && mc.isWindowActive()){
                swallow(mc.options.keyDrop);swallow(mc.options.keyInventory);
            }
            return;
        }
        boolean pressed=enginePressed && engineContext();
        enginePressed=false;
        while(CraftKeys.ENGINE.consumeClick()){}
        if(CraftKeys.PANEL.consumeClick() && engineContext())mc.setScreen(new FlightPanel());
        if(!flightControlActive()){
            var packet=coldInput(pressed);
            if(packet!=null)CraftNetwork.CHANNEL.sendToServer(packet);
            return;
        }
        if(!canPhoto()){
            FlightPhotoView.reset();
            RackSeekerTile.stopFlightFollow();
        }else if(mc.screen!=null||!mc.isWindowActive())FlightPhotoView.suspendInput();
        initAim();
        while(CraftKeys.EJECT.consumeClick()){}
        if(mc.screen!=null || !mc.isWindowActive() || !CraftKeys.EJECT.isDown()
                || !(mc.player.getVehicle() instanceof com.yourname.radaraddon.bread.entity.Seat2Entity))ejectTicks=0;
        else if(ejectTicks<EJECT_HOLD && ++ejectTicks==EJECT_HOLD)
            CraftNetwork.CHANNEL.sendToServer(new CraftSetting(state.token(),10,0));
        int keys=pressed?PropellerEngine.TOGGLE:0;
        boolean toggle=CraftKeys.MODE.consumeClick(),levelKey=CraftKeys.LEVEL.consumeClick(),throttle=CraftKeys.THROTTLE.consumeClick();
        if(mc.screen==null && mc.isWindowActive() && !com.yourname.radaraddon.client.observer.ObserverController.active()){
            if(CraftKeys.UP.isDown())keys|=1;if(CraftKeys.DOWN.isDown())keys|=2;
            boolean rotary=layout.getBoolean("rotary");
            if((rotary?CraftKeys.PITCH_DOWN:CraftKeys.PITCH_UP).isDown()||CraftKeys.NOSE_UP.isDown())keys|=4;
            if((rotary?CraftKeys.PITCH_UP:CraftKeys.PITCH_DOWN).isDown()||CraftKeys.NOSE_DOWN.isDown())keys|=8;
            if(CraftKeys.LEFT.isDown()||CraftKeys.BANK_LEFT.isDown())keys|=16;
            if(CraftKeys.RIGHT.isDown()||CraftKeys.BANK_RIGHT.isDown())keys|=32;
            if(toggle)keys|=64;if(levelKey)keys|=128;
            if(CraftKeys.RUDDER_LEFT.isDown())keys|=256;
            if(CraftKeys.RUDDER_RIGHT.isDown())keys|=512;
            if(throttle)keys|=1024;
        }
        // Send keys alongside the untouched world-space mouse aim. The server steers the rotorcraft.
        int steps=0;
        if(!observing() && mc.screen==null && mc.isWindowActive()&&!com.yourname.radaraddon.client.HeadTrackRenderer.altInteractionWanted()){steps=(int)wheel;wheel-=steps;}else wheel=0;
        if((keys&128)!=0&&state.mode()==1&&!layout.getBoolean("rotary")){
            var ship=com.yourname.radaraddon.vs2.VsPhysics.seatedShip(mc.player);
            var forward=com.yourname.radaraddon.vs2.VsPhysics.directionToWorld(ship,nose(),true);
            if(forward!=null&&Math.hypot(forward.x,forward.z)>.05)aim.set(Math.toDegrees(Math.atan2(-forward.x,forward.z)),0);
        }
        int hold=RotorLaw.sightKey(layout.getBoolean("rotary"),RackSeekerTile.shortControl());
        if(hold!=0){keys|=hold;steps=0;wheel=0;}
        // Read the same world cursor as the large HUD ring. No queued command survives deselection.
        if(state.mode()==1 && directing && mc.screen==null && mc.isWindowActive() && (keys&128)==0 && RackSeekerTile.followNose()){
            boolean cinematic=FlightPhotoView.cinematic();
            double yaw=cinematic?gimbal.inputYaw():view.yaw();
            double pitch=cinematic?gimbal.inputPitch():view.pitch();
            sightTarget.set(yaw,hold!=0?aim.pitch():pitch);
            aim.follow(sightTarget);
        }
        CraftNetwork.CHANNEL.sendToServer(new CraftInputPacket(state.token(),keys,steps,(float)aim.yaw(),(float)aim.pitch()));
    }
}
