package com.yourname.radaraddon.tank.client;

import com.yourname.radaraddon.client.CameraOwnership;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.client.vehcam.VehicleChaseCam;
import com.yourname.radaraddon.tank.TankInputPacket;
import com.yourname.radaraddon.tank.TankNetwork;
import com.yourname.radaraddon.tank.TankSeatEntity;
import com.yourname.radaraddon.tank.TankStatePacket;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;

import static com.yourname.radaraddon.tank.TankInputPacket.*;

/** One local seat session. The server owns the actual bore, the reload clock, and all vehicle movement. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class TankSeatClient {
    private TankSeatClient() {}

    static final TankAim AIM = new TankAim();
    static final TankScopeMotion MOTION = new TankScopeMotion();
    private static final long RMB_SHORT_NS = 180_000_000L;
    private static TankStatePacket state, pending;
    private static ClientLevel level;
    private static CameraType before;
    private static int pendingAge;
    private static long lastFrame;
    private static boolean blocked, cameraFailure;
    private static boolean commanderRoof, cursorUnlocked;
    private static int roofOffset; // 0 = center, -1 = left, 1 = right
    private static int primaryIdx, secondaryIdx,primaryMask=1,secondaryMask=1;
    private static long station,switched;
    private static Vec3 oldOptic,oldPivot;
    private static com.yourname.radaraddon.client.eo.FlightPhotoPick lock;
    private static int lost;
    static Vec3 impact;
    private static Vec3 lastBore=Vec3.ZERO;
    static boolean beyond;
    static Vec3 trackPoint(){return lock==null?null:lock.point();}
    static boolean selected(boolean lower,int index){return ((lower?secondaryMask:primaryMask)&(1<<index))!=0;}
    private static int scrollMask(java.util.List<com.yourname.radaraddon.tank.TankWeaponEntry> list, int mask, int idx) {
        if (!list.get(idx).key().startsWith("g/")) return 1 << idx;
        boolean hasGroup = false;
        for (int i = 0; i < list.size() && i < 16; i++) {
            if ((mask & (1 << i)) != 0 && list.get(i).key().startsWith("g/")) {
                hasGroup = true;
                break;
            }
        }
        return (hasGroup && Integer.bitCount(mask) > 1) ? mask : (1 << idx);
    }
    public static void layout(com.yourname.radaraddon.tank.TankBlueprintPacket p){
        if(state!=null && state.token()==p.token() && station!=p.station()){
            oldOptic=optic();
            oldPivot=chasePivot();
            switched=System.nanoTime();
        }
        station=p.station();
        lock=null;
        impact=null;
        primaryMask=secondaryMask=1;
        primaryIdx=secondaryIdx=0;
        com.yourname.radaraddon.client.screen.TankWeaponBlueprintCache.layout(p.groups());
    }
    public static Vec3 chasePivot(){
        Vec3 at=state.chasePivot();
        double t=(System.nanoTime()-switched)/300000000.0;
        if(oldPivot==null || t>=1){oldPivot=null;return at;}
        return oldPivot.lerp(at,t*t*(3-2*t));
    }
    public static Vec3 optic(){
        Vec3 at=state.optic();
        if(oldOptic==null)return at;
        double t=(System.nanoTime()-switched)/300000000.0;
        if(t>=1){oldOptic=null;return at;}
        return oldOptic.lerp(at,t*t*(3-2*t));
    }
    private static boolean track(Minecraft mc,boolean pressed){
        if(!fullyScoped() || AIM.independent()){lock=null;return pressed;}
        Vec3 eye=mc.gameRenderer.getMainCamera().getPosition();
        com.yourname.radaraddon.client.eo.FlightPhotoRecognition.tick(mc,state.ship(),eye,true);
        if(pressed){
            if(lock!=null){lock=null;announce("PT 解除");return false;}
            lock=com.yourname.radaraddon.client.eo.FlightPhotoRecognition.nearest(eye,Vec3.directionFromRotation(viewPitch(),viewYaw()),AIM.zoom());
            lost=0;
        }
        if(lock==null)return pressed;
        var sample=lock.sample(mc,eye,state.ship());
        if(sample==null){
            if(++lost>=8)lock=null;
            return false;
        }
        lost=0;
        lock=sample;
        Vec3 delta=lock.point().subtract(eye);
        AIM.follow(delta);
        return pressed || mc.player.tickCount%6==0;
    }
    private static void arc(Minecraft mc){
        if(state.primaryWeapons().isEmpty() || !"quad".equals(state.primaryWeapons().get(0).key())){
            impact=null;beyond=false;return;
        }
        if(impact!=null && mc.player.tickCount%4!=0 && lastBore.dot(state.bore())>.99996)return;
        lastBore=state.bore();
        var ship=VsPhysics.clientShip(mc.level,state.ship());
        var v=ship==null?Vec3.ZERO:VsPhysics.pointVelocity(ship,state.muzzle());
        impact=com.yourname.radaraddon.tank.GrenadeArc.impact(mc.level,state.muzzle(),state.bore(),v,state.ship());
        beyond=com.yourname.radaraddon.tank.GrenadeArc.beyond(state.range(),-AIM.pitch());
    }
    private static Method rotate;
    static int messageTime, laseTime, inspectionTime;
    static String message;

    public static boolean active() {
        return state != null && mounted(Minecraft.getInstance(), state);
    }

    private static boolean mounted(Minecraft mc, TankStatePacket p) {
        return mc.level != null && mc.level == level && mc.player != null && mc.player.isAlive()
                && (p.entityId()==-1 || mc.player.getVehicle() instanceof TankSeatEntity seat && seat.getId()==p.entityId());
    }

    public static TankStatePacket state() { return active() ? state : null; }
    public static long shipId() { return state != null ? state.ship() : 0; }
    static boolean secondarySelected() {
        return state != null && com.yourname.radaraddon.tank.TankSelection.anySelected(secondaryMask, state.secondaryWeapons().size());
    }
    public static boolean scoped() { return active() && (AIM.scoped() || scopeBlend() > 0.001); }
    public static double scopeBlend() { return active() ? (AIM.panoramic() ? 1.0 : MOTION.blend(System.nanoTime())) : 0.0; }
    public static boolean fullyScoped() { return active() && scopeBlend() >= 0.999; }
    public static boolean transitioning() { double b = scopeBlend(); return active() && b > 0.001 && b < 0.999; }
    public static boolean commanderRoof() { return active() && !scoped() && commanderRoof; }
    public static int roofOffset() { return roofOffset; }
    public static boolean cursorUnlocked() { return active() && fullyScoped() && cursorUnlocked; }
    public static int primaryIdx() { return primaryIdx; }
    public static int secondaryIdx() { return secondaryIdx; }
    public static int channel() { return AIM.channel(); }
    public static float viewYaw() { return AIM.viewYaw(); }
    public static float viewPitch() { return AIM.viewPitch(); }

    /** Spawn/passenger packets may trail the first snapshot. Never steer the previous mount. */
    public static void receive(TankStatePacket snapshot) {
        Minecraft mc = Minecraft.getInstance();
        if (snapshot.token() == 0) {
            if (pending != null && pending.entityId() == snapshot.entityId()) pending = null;
            if (state != null && state.entityId() == snapshot.entityId()) close(mc);
            return;
        }
        if (mc.level == null || mc.player == null) return;
        if (state != null && (state.token() != snapshot.token() || !active())) close(mc);
        level = mc.level;
        if (!mounted(mc, snapshot)) {
            pending = snapshot;
            pendingAge = 0;
            return;
        }
        pending = null;
        if (state == null) {
            before = mc.options.getCameraType();
            Vec3 bore = snapshot.bore();
            double yaw = bore.horizontalDistanceSqr() > 1e-6 ? Math.toDegrees(Math.atan2(-bore.x, bore.z)) : snapshot.hullYaw();
            AIM.reset(yaw, Math.toDegrees(Math.atan2(-bore.y, bore.horizontalDistance())));
            MOTION.reset();
            if(snapshot.entityId()==-1){
                MOTION.toggleTap(System.nanoTime());
                AIM.setScoped(true);
            }
            commanderRoof = false;
            roofOffset = 0;
            primaryIdx = 0;
            secondaryIdx = 0;
            setCursorUnlocked(mc, false);
            blocked = true;
            lastFrame = 0;
            messageTime = laseTime = 0;
            inspectionTime = 140;
        } else if (state.laseSeq() != snapshot.laseSeq()) {
            laseTime = 0;
        }
        state = snapshot;
        if (!state.hasPanorama() && AIM.panoramic()) AIM.togglePanorama();
        applyPerspective(mc);
    }

    private static void setCursorUnlocked(Minecraft mc, boolean unlock) {
        if (cursorUnlocked == unlock) return;
        cursorUnlocked = unlock;
        if (mc == null || mc.getWindow() == null) return;
        long win = mc.getWindow().getWindow();
        if (win != 0L) {
            GLFW.glfwSetInputMode(win, GLFW.GLFW_CURSOR, unlock ? GLFW.GLFW_CURSOR_NORMAL : GLFW.GLFW_CURSOR_DISABLED);
        }
    }

    private static void close(Minecraft mc) {
        setCursorUnlocked(mc, false);
        if (before != null) mc.options.setCameraType(before);
        state = pending = null;
        oldPivot=oldOptic=impact=null;
        station=0;lock=null;
        com.yourname.radaraddon.client.eo.FlightPhotoRecognition.clear();
        com.yourname.radaraddon.client.screen.TankWeaponBlueprintCache.clear();
        before = null;
        level = null;
        commanderRoof = false;
        roofOffset = 0;
        primaryIdx = secondaryIdx = 0;
        AIM.reset(0, 0);
        MOTION.reset();
        TankKeys.clear();
        TankAudio.reset();
    }

    private static void applyPerspective(Minecraft mc) {
        CameraType wanted = scopeBlend() > 0.45 ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK;
        if (mc.options.getCameraType() != wanted) mc.options.setCameraType(wanted);
    }

    private static void announce(String text) {
        message = text;
        messageTime = 40;
    }

    static void sightEdge(boolean down, long now) {
        MOTION.updateHold(down, now);
    }

    private static int readKeys(Minecraft mc) {
        if (TankKeys.exit()) return EXIT;
        int bits = 0;
        if (TankKeys.FORWARD.down()) bits |= FORWARD;
        if (TankKeys.BACK.down()) bits |= BACK;
        if (TankKeys.LEFT.down()) bits |= LEFT;
        if (TankKeys.RIGHT.down()) bits |= RIGHT;
        if (TankKeys.BRAKE.down()) bits |= BRAKE;
        if (TankKeys.UP.pressed()) bits |= UP;
        if (TankKeys.DOWN.pressed()) bits |= DOWN;
        long nowNs = System.nanoTime();
        MOTION.updateHold(TankKeys.SIGHT.held(), nowNs);
        if (TankKeys.OPTIC.pressed()) MOTION.toggleTap(nowNs);
        if(state.entityId()==-1 && !MOTION.engaged())MOTION.toggleTap(nowNs);
        AIM.setScoped(MOTION.engaged());
        if(TankKeys.NEXT_TURRET.pressed())bits|=NEXT;
        arc(mc);
        if (TankKeys.PANORAMA.pressed()) {
            if (state.hasPanorama()) AIM.togglePanorama();
            else announce("未安装车长周视镜");
        }
        if (TankKeys.CHANNEL.pressed()) AIM.cycleChannel();
        if (TankKeys.ZOOM.pressed()) AIM.cycleZoom();
        if (TankKeys.ROOF_OFFSET.pressed() && !scoped()) {
            roofOffset = (roofOffset == 0) ? -1 : (roofOffset == -1 ? 1 : 0);
            String posName = roofOffset == 0 ? "居中" : (roofOffset < 0 ? "左侧" : "右侧");
            announce("车长视角位置：" + posName);
        }
        boolean wantCursor = fullyScoped() && TankKeys.CURSOR_ALT.held() && mc.screen == null && mc.isWindowActive();
        setCursorUnlocked(mc, wantCursor);

        AIM.freeLook(TankKeys.FREE.held());
        if (AIM.free()) bits |= FREE;
        if (AIM.panoramic()) bits |= CITV;
        else if (AIM.scoped()) bits |= SCOPE;
        if (TankKeys.DESIGNATE.pressed() && AIM.independent()) {
            AIM.designate();
            bits |= SLEW;
            announce("SLEW TO CMDR");
        }
        if (track(mc,TankKeys.LASE.pressed())) {
            bits |= LASE;
            laseTime = 20;
        }
        if (lock!=null) bits |= TRACK;
        if (!cursorUnlocked && TankKeys.FIRE.down()) bits |= FIRE;
        if (secondarySelected()) {
            TankKeys.SECONDARY.clearRelease();
            if (!cursorUnlocked && TankKeys.SECONDARY.down()) bits |= SECONDARY;
        } else {
            TankKeys.SECONDARY.pressed();
            if (TankKeys.SECONDARY.consumeShortRelease(RMB_SHORT_NS) && !scoped()) {
                commanderRoof = !commanderRoof;
                announce(commanderRoof ? "车长顶视视角（按 H 切换中/左/右）" : "第三人称视角");
            }
        }
        if (TankKeys.SMOKE.pressed()) bits |= SMOKE;
        return bits;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        if (pending != null) {
            if (mounted(mc, pending)) receive(pending);
            else if (level != mc.level || ++pendingAge > 40) close(mc);
        }
        if (!active()) {
            if (state != null) close(mc);
            return;
        }
        if (messageTime > 0) --messageTime;
        if (laseTime > 0) --laseTime;
        if (inspectionTime > 0 && (state.caliber() > 0 || !state.primaryWeapons().isEmpty())) --inspectionTime;
        boolean suspend = mc.screen != null || !mc.isWindowActive() || mc.getCameraEntity() != mc.player;
        int bits;
        if (suspend) {
            setCursorUnlocked(mc, false);
            TankKeys.clear();
            AIM.freeLook(false);
            bits = BRAKE;
        } else {
            if (blocked) TankKeys.releaseVanilla(mc);
            bits = readKeys(mc);
        }
        blocked = suspend;
        applyPerspective(mc);
        TankNetwork.sendToServer(new TankInputPacket(state.token(), bits, AIM.yaw(), AIM.pitch(), viewYaw(), viewPitch(),
                primaryIdx, secondaryIdx,primaryMask,secondaryMask,station));
        TankAudio.tick(state, AIM.scoped());
    }

    public static boolean mouse(double yaw, double pitch) {
        if (!active()) return false;
        if (cursorUnlocked) return true;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.getCameraEntity() != mc.player || !mc.isWindowActive()) return false;
        AIM.freeLook(TankKeys.FREE.held());
        if(Math.hypot(yaw,pitch)>30)lock=null;
        AIM.turn(yaw, pitch);
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void button(InputEvent.MouseButton.Pre event) {
        if(cursorUnlocked() && event.getButton()==1){event.setCanceled(true);return;}
        if(cursorUnlocked() && event.getButton()==0){
            event.setCanceled(true);
            if(event.getAction()!=GLFW.GLFW_PRESS)return;
            var mc=Minecraft.getInstance();
            var win=mc.getWindow();
            int w=win.getGuiScaledWidth(),h=win.getGuiScaledHeight();
            int slot=TankHud.hoveredWeaponSlot(mc.mouseHandler.xpos()*w/win.getScreenWidth(),mc.mouseHandler.ypos()*h/win.getScreenHeight(),w,h);
            if(slot==1 && !state.primaryWeapons().isEmpty())primaryMask^=1<<primaryIdx;
            if(slot==2 && !state.secondaryWeapons().isEmpty())secondaryMask^=1<<secondaryIdx;
            return;
        }
        if (TankKeys.onButton(event.getButton(), event.getAction())) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void scroll(InputEvent.MouseScrollingEvent event) {
        if (!scoped() || !TankKeyContext.TANK_SEAT.isActive()) return;
        if (cursorUnlocked && state != null) {
            Minecraft mc = Minecraft.getInstance();
            int guiW = mc.getWindow().getGuiScaledWidth();
            int guiH = mc.getWindow().getGuiScaledHeight();
            double mx = mc.mouseHandler.xpos() * guiW / Math.max(1, mc.getWindow().getScreenWidth());
            double my = mc.mouseHandler.ypos() * guiH / Math.max(1, mc.getWindow().getScreenHeight());
            int slot = TankHud.hoveredWeaponSlot(mx, my, guiW, guiH);
            int dir = event.getScrollDelta() > 0 ? -1 : 1;
            if (slot == 1 && !state.primaryWeapons().isEmpty()) {
                primaryIdx = Math.floorMod(primaryIdx + dir, state.primaryWeapons().size());
                primaryMask = scrollMask(state.primaryWeapons(), primaryMask, primaryIdx);
                announce("主武器切换：" + state.primaryWeapons().get(primaryIdx).label());
            } else if (slot == 2 && !state.secondaryWeapons().isEmpty()) {
                secondaryIdx = Math.floorMod(secondaryIdx + dir, state.secondaryWeapons().size());
                secondaryMask = scrollMask(state.secondaryWeapons(), secondaryMask, secondaryIdx);
                announce("副武器切换：" + state.secondaryWeapons().get(secondaryIdx).label());
            }
            event.setCanceled(true);
            return;
        }
        AIM.wheel((int)Math.signum(event.getScrollDelta()));
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        if (!TankKeyContext.TANK_SEAT.isActive() || !(event.isAttack() || event.isUseItem())) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void movement(MovementInputUpdateEvent event) {
        if (!(event.getEntity().getVehicle() instanceof TankSeatEntity)) return;
        var input = event.getInput();
        input.forwardImpulse = input.leftImpulse = 0;
        input.up = input.down = input.left = input.right = input.jumping = input.shiftKeyDown = false;
    }

    @SubscribeEvent public static void hand(RenderHandEvent event) {
        if (scopeBlend() > 0.35) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void frame(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !active()) return;
        applyPerspective(Minecraft.getInstance());
        long now = System.nanoTime();
        if (lastFrame != 0) AIM.advance((now - lastFrame) * 1e-9);
        lastFrame = now;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void zoom(ViewportEvent.ComputeFov event) {
        double b = scopeBlend();
        if (b <= 0.001 || !event.usedConfiguredFov() || CameraOwnership.feedCapturing()) return;
        double factor = Math.pow(Math.max(1.0, AIM.rawMagnification()), b);
        double fov = Math.toDegrees(2.0 * Math.atan(Math.tan(Math.toRadians(event.getFOV()) * 0.5) / factor));
        event.setFOV(fov);
        HudWorldProjector.noteWorldFov(event.getFOV());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        if (!active() || CameraOwnership.feedCapturing()) return;
        if (Minecraft.getInstance().getCameraEntity() != Minecraft.getInstance().player) return;
        try {
            double blend = scopeBlend();
            if (blend > 0.001) {
                Vec3 opticEye = (AIM.panoramic() ? state.panorama() : optic())
                        .add(renderOffset((float)event.getPartialTick()));
                Vec3 chasePos = VehicleChaseCam.lastPos();
                Vec3 pos = (blend >= 0.999 || chasePos == null) ? opticEye : chasePos.lerp(opticEye, blend);
                CameraPositions.set(event.getCamera(), pos);
                event.setYaw(viewYaw());
                event.setPitch(viewPitch());
                event.setRoll(0);
            } else if (!VehicleChaseCam.active()) return;
            // Keep the camera vectors used by projection and picking aligned with Forge's draw angles.
            if (rotate == null) rotate = ObfuscationReflectionHelper.findMethod(Camera.class, "m_90572_", float.class, float.class);
            rotate.invoke(event.getCamera(), event.getYaw(), event.getPitch());
        } catch (ReflectiveOperationException | RuntimeException ex) {
            if (!cameraFailure) com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[Tank] sight camera unavailable", ex);
            cameraFailure = true;
            if (AIM.scoped()) {
                AIM.reset(AIM.yaw(), AIM.pitch());
                applyPerspective(Minecraft.getInstance());
                announce("瞄具不可用");
            }
        }
    }

    /** Use only the rendered seat translation. Rotating the sight direction here would undo stabilization. */
    public static Vec3 renderOffset(float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (state == null || state.ship() <= 0 || !(mc.player.getVehicle() instanceof TankSeatEntity seat)) return Vec3.ZERO;
        var cell = seat.seatCell();
        if (cell == null) return Vec3.ZERO;
        var ship = VsPhysics.clientShip(mc.level, state.ship());
        if (ship == null) return Vec3.ZERO;
        Vec3 local = TurretFrames.point(mc.level, cell, Vec3.atCenterOf(cell), partial);
        Vec3 point = VsPhysics.pointToWorld(ship, local, true);
        if (point == null || point.distanceToSqr(state.seat()) > 32 * 32) return Vec3.ZERO;
        return point.subtract(state.seat());
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (state != null || pending != null) close(Minecraft.getInstance());
        cameraFailure = false;
    }
}
