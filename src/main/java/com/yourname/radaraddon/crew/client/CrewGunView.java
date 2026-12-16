package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.backend.TurretEye;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeBallistics;
import com.yourname.radaraddon.client.CameraPositions;
import com.yourname.radaraddon.crew.CrewGunOptics;
import com.yourname.radaraddon.crew.CrewGunOpticsPacket;
import com.yourname.radaraddon.crew.CrewGunPacket;
import com.yourname.radaraddon.crew.CrewGunRules;
import com.yourname.radaraddon.crew.CrewGunStatusPacket;
import com.yourname.radaraddon.crew.CrewLaseResultPacket;
import com.yourname.radaraddon.crew.CrewNetwork;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.crew.CrewSightRules;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.Input;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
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
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * CREW-P3 (card 3.1): the gun sight, client side. In one of our crew seats a tap of the view key ({@link CrewGunKeys#VIEW},
 * released within {@link CrewGunRules#SHIFT_HOLD_TICKS}) opens it when the last status says the vehicle's gun is ours to lay;
 * the camera then sits at the sight (ship-local point from the status, carried by the ship's render transform), looking where
 * the player looks; scroll = 3x / 8x; left click = trigger (vanilla attack cancelled); the ammo key = AP / HE. While open,
 * one {@link CrewGunPacket} per client tick (intent only); closed once with {@code view = false}. Closes by itself when the
 * player leaves the seat or the status turns away from GUN / IDLE (gunner dead, AI, ...).
 * <p>CREW-P3S (card 3.1): with a T0 gun scope on the gun ({@link CrewGunOpticsPacket}) the sight IS that scope - the eye at its
 * eyepiece, composed every frame from this client's own gun entity in shipyard coordinates through the ship's render transform
 * (review M3' / N2, the {@link CannonScopeAttachments#eyeWorldOnPoce} formula), its reticle and mil table
 * ({@link CrewGunHud}), its magnification range on the wheel. The aim-mode key ({@link CrewGunKeys#AIM_MODE}) switches mouse
 * aim / manual traverse (client state only): by hand W / S / A / D move a wanted direction in the mount's own angles
 * ({@link CrewGunRules#steer}, review M2'; started from the barrel), the camera looks along it and the intents carry it with
 * {@code manual} set; the vehicle gets no WASD meanwhile ({@link MovementInputUpdateEvent}); Ctrl + wheel = traverse speed.
 * Not {@code CannonScopeClientController}'s camera entity. Sight state (optics, manual) is dropped when the sight closes, the
 * seat is left, the ship changes or the player logs out. Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class CrewGunView {
    private static boolean attackBlocked;
    private CrewGunView() {}

    private static volatile boolean active;
    @Nullable
    private static volatile CrewGunStatusPacket last;
    private static long lastAt = Long.MIN_VALUE;
    private static net.minecraft.world.level.Level lastWorld;
    private static int held;
    private static int seq;
    private static short fireSeq, ammoSeq;
    private static int zoom;
    private static boolean broken;
    static final double[] ZOOMS = {3.0, 8.0};
    static final long STATUS_FRESH = 20;

    // ---- CREW-P3S
    /** The gun's optics from the server and for which ship (null = none yet / dropped). */
    @Nullable
    private static volatile CrewGunOptics optics;
    private static long opticsShip = Long.MIN_VALUE;
    /** Scope magnification (with a scope), within MAG_MIN..magMax. */
    private static double mag = CrewGunOptics.MAG_MIN;
    private static float[] milTable = new float[0];
    private static float milCharge = Float.NaN, milGravity = Float.NaN, milDrag = Float.NaN;
    private static boolean milQuadratic;
    /** Manual traverse: on, the wanted direction in the mount's own angles (deg; yaw MC convention, pitch up positive). */
    private static volatile boolean manual;
    private static double wantYaw, wantPitch;
    /** Traverse speed (deg / tick): the player's setting, kept across sights (as the scope's own). */
    private static double sens = CrewGunRules.SENS_DEFAULT;
    /** The vertical FOV the sight set this frame (deg; the HUD's mil scale). */
    private static double fovDeg = 70;

    // ---- SCOPE-M1 (card 3.3 - 3.5)
    /** M1 sight magnification: 0 = 3x (wide), 1 = 10x (narrow). */
    private static int m1Zoom;
    private static final ScopeM1Keys M1_KEYS = new ScopeM1Keys();
    /** Presses to send with the next intent (latched server side). */
    private static boolean sendLase, sendDump;
    /** First (false) / last (true) return - the rangefinder's switch, client state sent with every intent. */
    private static boolean lastReturn;
    /** The thermal channel (II type) is wanted / black hot; client only (M1c draws it). */
    private static boolean thermal, blackHot;
    /** Client game time the thermal channel first came on in this sight (card 7 Q7 cooling); MIN = not yet. */
    private static long thermalSince = Long.MIN_VALUE;
    /** The last rangefinder reading (CrewLaseResultPacket) and when it came (client game time). */
    @Nullable
    private static volatile CrewLaseResultPacket lase;
    private static long laseAt = Long.MIN_VALUE;

    // ---- user 11-19: "第三人称也支持开炮"
    /** The seated gunner lays and fires from third person (the sight closed; {@link CrewSightRules#thirdPerson}). */
    private static volatile boolean third;
    /** Third person: the world point under the screen centre (last tick; the line's far end when nothing is hit). */
    @Nullable
    private static volatile Vec3 thirdAim;
    /** The camera type before the sight opened from third person (restored when it closes); null = none to restore. */
    @Nullable
    private static net.minecraft.client.CameraType camBefore;

    /** Third person lays the gun now (the sight closed). */
    public static boolean thirdPerson() {
        return third && !broken;
    }

    /** Third person: the world point under the screen centre the gun lays on; null if none. */
    @Nullable
    public static Vec3 thirdAim() {
        return thirdAim;
    }

    /** This frame the gun sight owns the camera. */
    public static boolean active() {
        return active && !broken;
    }

    @Nullable
    public static boolean statusFresh() {
        Minecraft mc = Minecraft.getInstance();
        return last != null && mc.level != null && mc.level==lastWorld && mc.level.getGameTime() >= lastAt && mc.level.getGameTime() - lastAt <= STATUS_FRESH;
    }

    public static CrewGunStatusPacket status() {
        return last;
    }

    /** The sight's magnification now (the scope's when one hangs on the gun, else P3's 3x / 8x; the M1 sight 3x / 10x). */
    public static double zoom() {
        CrewGunOptics o = scope();
        if (o != null && o.m1()) return m1Zoom == 0 ? CrewGunOptics.M1_WIDE : CrewGunOptics.M1_NARROW;
        return o != null ? mag : ZOOMS[zoom];
    }

    /** SCOPE-M1: an M1 sight is open now (the crew's view through a modern scope). */
    public static boolean m1Open() {
        CrewGunOptics o = scope();
        return active() && o != null && o.m1();
    }

    /** SCOPE-M1: the M1 sight's wide field (3x) now. */
    public static boolean m1Wide() {
        return m1Zoom == 0;
    }

    /** SCOPE-M1 (M1c): the thermal channel shows now (II type, toggled on). */
    public static boolean m1Thermal() {
        CrewGunOptics o = scope();
        return m1Open() && o.thermal() && thermal;
    }

    /** Ticks since the thermal channel first came on in this sight (cooling, card 7 Q7); large when never / long ago. */
    public static long m1ThermalAge() {
        Minecraft mc = Minecraft.getInstance();
        return thermalSince == Long.MIN_VALUE || mc.level == null ? Long.MAX_VALUE / 2 : mc.level.getGameTime() - thermalSince;
    }

    public static boolean m1BlackHot() {
        return blackHot;
    }

    public static boolean m1LastReturn() {
        return lastReturn;
    }

    /** SCOPE-M1: the last rangefinder reading for this ship, null if none. */
    @Nullable
    public static CrewLaseResultPacket m1Lase() {
        CrewLaseResultPacket p = lase;
        CrewGunStatusPacket s = last;
        return p != null && s != null && p.shipId == s.shipId ? p : null;
    }

    /** SCOPE-M1: client game time the last reading came (flash timing). */
    public static long m1LaseAt() {
        return laseAt;
    }

    /** SCOPE-M1: the rangefinder reading (main thread). */
    public static void onLase(CrewLaseResultPacket p) {
        Minecraft mc = Minecraft.getInstance();
        lase = p;
        laseAt = mc.level == null ? 0 : mc.level.getGameTime();
        if (p.fresh) {
            RadarAddonMod.LOGGER.info("[CREW] M1 lase ship {}: {} status {}{}{}", p.shipId, p.range, p.status, p.multi ? " multi" : "",
                    p.leadOn ? " lead" : "");
        }
    }

    /** CREW-P3S: the T0 scope on the gun this sight looks through, null = none (the P3 sight). */
    @Nullable
    public static CrewGunOptics scope() {
        CrewGunOptics o = optics;
        CrewGunStatusPacket s = last;
        return o != null && o.present() && s != null && s.shipId == opticsShip ? o : null;
    }

    /** The gun's optics for the status's ship whether or not a scope hangs on it (the breech round's ballistics, the gun entity); null if none. */
    @Nullable
    static CrewGunOptics opticsAny() {
        CrewGunOptics o = optics;
        CrewGunStatusPacket s = last;
        return o != null && s != null && s.shipId == opticsShip ? o : null;
    }

    /** CREW-P3S: traversing by hand (WASD) now. */
    public static boolean manual() {
        return manual && (active() || thirdPerson());
    }

    public static double sensitivity() {
        return sens;
    }

    public static float[] milTable() {
        return milTable;
    }

    public static double fovDeg() {
        return fovDeg;
    }

    /** From the status packet (main thread). */
    public static void onStatus(CrewGunStatusPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if(mc.level==null || mc.player==null || !(mc.player.getVehicle() instanceof CrewSeatEntity seat) || seat.seatCell()==null)return;
        var ship=VsPhysics.shipAt(mc.level,seat.seatCell());if(ship==null || VsPhysics.shipId(ship)!=p.shipId)return;
        if(last==null || last.weaponEpoch!=p.weaponEpoch) attackBlocked=mc.options.keyAttack.isDown();
        last = p;
        lastWorld=mc.level;
        lastAt = mc.level == null ? 0 : mc.level.getGameTime();
        if (active && p.state != CrewGunRules.GUN && p.state != CrewGunRules.IDLE) close(mc, "crew.radaraddon.gun_state." + p.state);
    }

    /** CREW-P3S: the gun's optics (main thread): a new / changed scope starts at its default magnification. */
    public static void onOptics(CrewGunOpticsPacket p) {
        CrewGunOptics o = p.optics, was = optics;
        boolean sameShip = was != null && opticsShip == p.shipId;
        if (o.present() && (!sameShip || !was.present() || was.magDefault() != o.magDefault() || was.magMax() != o.magMax())) {
            mag = o.magDefault();
        }
        mag = Math.max(CrewGunOptics.MAG_MIN, Math.min(o.magMax(), mag));
        if (o.charge() != milCharge || o.gravity() != milGravity || o.drag() != milDrag || o.quadratic() != milQuadratic || milTable.length == 0) {
            milCharge = o.charge();
            milGravity = o.gravity();
            milDrag = o.drag();
            milQuadratic = o.quadratic();
            milTable = CannonScopeBallistics.buildMilTable(milCharge, milGravity, milDrag, milQuadratic);
        }
        if (!sameShip || was.present() != o.present() || !was.reticle().equals(o.reticle()) || was.rangeZero() != o.rangeZero() || was.magMax() != o.magMax()) {
            RadarAddonMod.LOGGER.info("[CREW] gun sight optics (ship {}): {}", p.shipId, o.present()
                    ? String.format(java.util.Locale.ROOT, "T0 scope reticle %s, x%.1f (x%.1f..x%.1f), zero %d, side %d, gun entity %d",
                    o.reticle(), mag, CrewGunOptics.MAG_MIN, o.magMax(), o.rangeZero(), o.side(), o.poceId())
                    : "no scope (P3 sight)");
        }
        optics = o;
        opticsShip = p.shipId;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            CrewOpticalClient.reset();
            active = false;
            manual = false;
            return;
        }
        boolean seated = mc.player.getVehicle() instanceof CrewSeatEntity;
        if(!mc.options.keyAttack.isDown()) attackBlocked=false;
        boolean radarPress=false;
        while(CrewGunKeys.RADAR.consumeClick()) radarPress=true;
        if(radarPress && seated && mc.screen==null && !com.yourname.radaraddon.client.MissileChaseCamController.isActive()
            && statusFresh() && (last.controls & CrewGunStatusPacket.C_RADAR)!=0) {
            if(net.minecraft.client.gui.screens.Screen.hasControlDown()) mc.setScreen(new CrewRadarScreen(last.shipId));
            else com.yourname.radaraddon.crew.CrewNetwork.sendToServer(new com.yourname.radaraddon.crew.CrewRadarPacket(last.shipId));
        }
        if(CrewOpticalClient.flightTick()) { opticalKeys(mc);return; }
        if(CrewOpticalClient.tick()) { opticalKeys(mc);return; }
        if (!seated) {
            if (active) close(mc, null);
            if (third) setThird(mc, false);
            held = 0;
            optics = null;                                       // CREW-P3S: off the seat - the sight state goes
            manual = false;
            while (CrewGunKeys.AIM_MODE.consumeClick()) {
            }
            return;
        }
        if(mc.screen!=null) {
            // Keep the camera, but relinquish trigger/traverse while an editor or inventory owns input.
            held=0;attackBlocked=true;sendLase=false;sendDump=false;
            while(CrewGunKeys.AMMO.consumeClick()) { }
            while(CrewGunKeys.AIM_MODE.consumeClick()) { }
            m1Keys(mc);
            if(third) setThird(mc,false);
            if(active) send(mc,false);
            return;
        }
        boolean down = mc.options.keyShift.isDown() || CrewGunKeys.VIEW.isDown();
        if (down) {
            held++;
        } else {
            if (CrewGunRules.shift(held, true) == CrewGunRules.SHIFT_TAP) toggle(mc);
            held = 0;
        }
        // user 11-19: third person (the sight closed, a detached camera, the gun ours) lays and fires like the sight
        CrewGunStatusPacket st = last;
        // user 11-24 (bench: a server stall dropped third person for a frame, the view snapped 27 blocks): once on, it holds longer
        boolean fresh = st != null && CrewSightRules.thirdFresh(mc.level.getGameTime() - lastAt, third);
        boolean want = CrewSightRules.thirdPerson(true, active, mc.screen != null, !mc.options.getCameraType().isFirstPerson(),
                fresh ? st.state : -1, fresh && (st.flags & CrewGunStatusPacket.F_SIGHT) != 0)
                && CrewGunnerCam.canOwn(mc)
                && (((CrewSeatEntity) mc.player.getVehicle()).seatRole() == com.yourname.radaraddon.crew.CrewSeatAssign.ROLE_GUNNER
                    || fresh && (st.controls & CrewGunStatusPacket.C_DIRECT)!=0 && ((CrewSeatEntity)mc.player.getVehicle()).seatRole()==com.yourname.radaraddon.crew.CrewSeatAssign.ROLE_COMMANDER);
        if (want != third) setThird(mc, want);
        if (third) thirdAim = aimUnderCentre(mc);
        boolean control = active() || thirdPerson();
        while (CrewGunKeys.AMMO.consumeClick()) if (control && st != null && st.ammoSelection) ammoSeq++;
        m1Keys(mc);
        while (CrewGunKeys.AIM_MODE.consumeClick()) if (control) setManual(mc, !manual);
        if (control && manual) steer(mc);
        // CREW-P3T: an autocannon fires while the button is held - the press repeats every tick (the server renews its trigger)
        if (control && mc.screen == null && !attackBlocked && mc.options.keyAttack.isDown() && autoGun(mc)) fireSeq++;
        if (active || third) send(mc, true);
    }

    /**
     * CREW-P3T (card 1.1: an autocannon "按住连发"): the sight's gun is a CBC autocannon - its entity, by the id the optics carry
     * (no wire change), is a mounted autocannon. A big cannon keeps one shot per click (P3).
     */
    static boolean autoGun(Minecraft mc) {
        CrewGunOptics o = optics;
        CrewGunStatusPacket s = last;
        if(s!=null && statusFresh() && (s.controls & CrewGunStatusPacket.C_FIRE_MODE)!=0) return (s.controls & CrewGunStatusPacket.C_AUTOMATIC)!=0;
        if (o == null || o.poceId() < 0 || s == null || s.shipId != opticsShip || mc.level == null) return false;
        return mc.level.getEntity(o.poceId()) instanceof PitchOrientedContraptionEntity p
                && p.getContraption() instanceof rbasamoyai.createbigcannons.cannon_control.contraption.MountedAutocannonContraption;
    }

    /** Third-person control on / off (off: the server is told once that nobody lays, as when the sight closes). */
    static void setThird(Minecraft mc, boolean on) {
        third = on;
        if (!on) {
            thirdAim = null;
            if (!active) {
                send(mc, false);
                manual = false;
            }
        }
        RadarAddonMod.LOGGER.info("[CREW] third-person gun control {}", on ? "on" : "off");
    }

    /**
     * Third person: what is under the screen centre - the camera's line, {@link CrewSightRules#THIRD_RAY} long, against blocks
     * and other ships (the own vehicle skipped) and entities not riding the own vehicle; the line's far end when nothing is hit.
     */
    @Nullable
    static Vec3 aimUnderCentre(Minecraft mc) {
        CrewGunStatusPacket s = last;
        if (s == null || mc.level == null || mc.player == null) return null;
        // user 11-24: the ray starts at OUR orbit camera only (before its first frame the vanilla camera sits over the head)
        if (!CrewGunnerCam.active()) return null;
        net.minecraft.client.Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 from = cam.getPosition();
        org.joml.Vector3f lv = cam.getLookVector();
        Vec3 look = new Vec3(lv.x(), lv.y(), lv.z());
        // user 11-24: on the turret camera the camera follows the real turret - what is wanted is the mouse's line from the camera
        if (CrewGunnerCam.mode() == CrewSightRules.CAM_TURRET) look = Vec3.directionFromRotation(
                (float) CrewSightRules.gunnerPitch(mc.player.getViewXRot(1f)), mc.player.getViewYRot(1f));
        if (look.lengthSqr() < 1e-8) return null;
        Vec3 to = from.add(look.normalize().scale(CrewSightRules.THIRD_RAY));
        Vec3 hit = to;
        try {
            net.minecraft.world.phys.BlockHitResult b = org.valkyrienskies.mod.common.world.RaycastUtilsKt.clipIncludeShips(mc.level,
                    new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                            net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player), true, s.shipId);
            if (b != null && b.getType() != net.minecraft.world.phys.HitResult.Type.MISS) hit = b.getLocation();
        } catch (RuntimeException | LinkageError ex) {
            // VS's ship-aware clip unavailable: the line's far end (blocks only would hit the own hull)
        }
        net.minecraft.world.phys.EntityHitResult eh = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(mc.player, from, hit,
                new net.minecraft.world.phys.AABB(from, hit).inflate(1), e -> e.isPickable() && !e.isSpectator() && !ownVehicle(mc, e, s.shipId),
                from.distanceToSqr(hit));
        Vec3 at = eh != null ? eh.getLocation() : hit;
        // user 11-19 ("超出俯仰限位"): a point next to the gun or below its depression is not a target - the camera's line far out
        PitchOrientedContraptionEntity poce = gunEntity(mc);
        Vec3 gun = poce == null ? null : gunFrameToWorld(mc, poce.toGlobalVector(new Vec3(0.5, 0.5, 0.5), 1f));
        Object ship = ship(mc);
        double[] b = ship == null ? null : basis(ship);
        if (gun != null && b != null) {
            Vec3 d = at.subtract(gun);
            double[] w = CrewGunRules.worldAngles(new double[]{d.x, d.y, d.z});
            double[] l = w == null ? null : CrewGunRules.worldToLocal(w[0], w[1], b);
            CrewGunOptics o = opticsAny();
            if (CrewSightRules.thirdAimFar(d.length(), l == null ? 0 : l[1], o == null ? Double.NaN : o.pitchMin())) return to;
        }
        return at;
    }

    /**
     * An entity of the own vehicle - riding one of its crew seats (the gunner included), or living on / carried by its ship
     * (the gun, the turret's parts, a contraption on it; user 11-19 "主流坦克游戏的第三人称": the aim ignores the own vehicle): not a target.
     */
    static boolean ownVehicle(Minecraft mc, Entity e, long shipId) {
        if (e == mc.player) return true;
        Object on = VsPhysics.shipAt(mc.level, e.blockPosition());
        if (on == null) on = VsPhysics.entityShip(e);
        if (on != null && VsPhysics.shipId(on) == shipId) return true;
        if (!(e.getVehicle() instanceof CrewSeatEntity se)) return false;
        Object ship = VsPhysics.shipAt(mc.level, se.blockPosition());
        if (ship == null) ship = VsPhysics.entityShip(se);
        return ship != null && VsPhysics.shipId(ship) == shipId;
    }

    static void toggle(Minecraft mc) {
        if (active) {
            close(mc, null);
            return;
        }
        CrewGunStatusPacket s = last;
        boolean fresh = s != null && mc.level != null && mc.level.getGameTime() - lastAt <= STATUS_FRESH;
        if (!fresh) {
            mc.player.displayClientMessage(Component.translatable("crew.radaraddon.gun_state." + CrewGunRules.NO_GUN), true);
            return;
        }
        if ((s.state != CrewGunRules.GUN && s.state != CrewGunRules.IDLE) || (s.flags & CrewGunStatusPacket.F_SIGHT) == 0) {
            mc.player.displayClientMessage(Component.translatable("crew.radaraddon.gun_state." + s.state), true);
            return;
        }
        active = true;
        manual = false;
        third = false;                                           // the sight takes over from third person (user 11-19)
        thirdAim = null;
        if (!mc.options.getCameraType().isFirstPerson()) {       // the sight looks from the eye: first person while it is open
            camBefore = mc.options.getCameraType();
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        }
        CrewGunOptics o = scope();
        if (o != null) mag = o.magDefault();
        RadarAddonMod.LOGGER.info("[CREW] gun sight open (ship {}{})", s.shipId, o == null ? "" : ", T0 scope " + o.reticle());
    }

    static void close(Minecraft mc, @Nullable String key) {
        if (!active) return;
        active = false;
        send(mc, false);
        manual = false;                                          // CREW-P3S: closing the sight ends manual traverse
        thermal = false;                                         // SCOPE-M1: the thermal channel and its presses go with the sight
        thermalSince = Long.MIN_VALUE;
        sendLase = false;
        sendDump = false;
        m1Zoom = 0;
        CrewScopeZero.reset();                                   // user 11-18: no zero request pending
        if (camBefore != null) {                                 // back to the third-person view the sight was opened from
            mc.options.setCameraType(camBefore);
            camBefore = null;
        }
        if (key != null && mc.player != null) mc.player.displayClientMessage(Component.translatable(key), true);
        RadarAddonMod.LOGGER.info("[CREW] gun sight closed{}", key == null ? "" : " (" + key + ")");
    }
    static void beginOptical() {
        var mc=Minecraft.getInstance();close(mc,null);if(third)setThird(mc,false);
        opticalKeys(mc);
    }
    private static void opticalKeys(Minecraft mc) {
        held=0;manual=false;attackBlocked=true;sendLase=false;sendDump=false;
        while(CrewGunKeys.AMMO.consumeClick()) { }
        while(CrewGunKeys.AIM_MODE.consumeClick()) { }
        m1Keys(mc);
    }
    static void opticalInput(boolean view,float yaw,float pitch,long epoch) {
        var mc=Minecraft.getInstance();if(mc.player==null||mc.getConnection()==null)return;
        CrewNetwork.sendToServer(new CrewGunPacket(++seq,view,yaw,pitch,fireSeq,ammoSeq,false,false,false,false,false,epoch));
    }

    private static void send(Minecraft mc, boolean view) {
        if (mc.player == null) return;
        float yaw = mc.player.getViewYRot(1.0F), pitch = mc.player.getViewXRot(1.0F);
        boolean byHand = view && manual;
        if (byHand) {
            double[] w = wantedWorld(mc);
            if (w != null) {
                yaw = (float) w[0];
                pitch = (float) w[1];
            } else {
                byHand = false;                                  // no ship attitude this tick: the plain view (P3)
            }
        }
        boolean thirdNow = view && !active && third;
        if (thirdNow && !byHand) {                               // user 11-19: the line from the sight point to what is under the screen centre
            Vec3 eye = sightWorld(mc), at = thirdAim;
            if (eye == null) {                                   // user 11-24: no sight point - lay from the gun itself, not the player
                PitchOrientedContraptionEntity poce = gunEntity(mc);
                eye = poce == null ? null : gunFrameToWorld(mc, poce.toGlobalVector(new Vec3(0.5, 0.5, 0.5), 1f));
            }
            double[] a = eye == null || at == null ? null : CrewGunRules.worldAngles(new double[]{at.x - eye.x, at.y - eye.y, at.z - eye.z});
            if (a != null) {
                yaw = (float) a[0];
                pitch = (float) a[1];
            }
        }
        boolean m1 = view && m1Open();
        CrewNetwork.sendToServer(new CrewGunPacket(++seq, view, yaw, pitch, fireSeq, ammoSeq, byHand, m1 && sendLase, m1 && sendDump,
                m1 && lastReturn, thirdNow,last==null?0:last.weaponEpoch));
        sendLase = false;
        sendDump = false;
    }

    /**
     * SCOPE-M1 (card 3.5): the M1 sight's keys by their held edge (review M4) - E lase / LCtrl+E lead dump (sent with the next
     * intent), T thermal / LCtrl+T polarity (client only, II type), the last-return switch. Outside an open M1 sight the edges
     * are only tracked (a key held while opening does not press).
     */
    private static void m1Keys(Minecraft mc) {
        boolean l = CrewGunKeys.LASE.isDown(), t = CrewGunKeys.THERMAL.isDown(), r = CrewGunKeys.LAST_RETURN.isDown();
        if (!m1Open() || mc.screen != null) {
            M1_KEYS.reset(l, t, r);
            return;
        }
        int a = M1_KEYS.step(l, t, r, Screen.hasControlDown());
        CrewGunOptics o = scope();
        if (ScopeM1Keys.has(a, ScopeM1Keys.LASE)) sendLase = true;
        if (ScopeM1Keys.has(a, ScopeM1Keys.DUMP)) sendDump = true;
        if (ScopeM1Keys.has(a, ScopeM1Keys.LAST_RETURN)) {
            lastReturn = !lastReturn;
            mc.player.displayClientMessage(Component.translatable(lastReturn ? "crew.radaraddon.m1_last_return" : "crew.radaraddon.m1_first_return"), true);
        }
        if (o != null && o.thermal()) {
            if (ScopeM1Keys.has(a, ScopeM1Keys.THERMAL)) {
                thermal = !thermal;
                if (thermal && thermalSince == Long.MIN_VALUE && mc.level != null) thermalSince = mc.level.getGameTime();
                RadarAddonMod.LOGGER.info("[CREW] M1 thermal {}", thermal ? "on" : "off");
            }
            if (ScopeM1Keys.has(a, ScopeM1Keys.POLARITY)) blackHot = !blackHot;
        } else if (ScopeM1Keys.has(a, ScopeM1Keys.THERMAL) || ScopeM1Keys.has(a, ScopeM1Keys.POLARITY)) {
            mc.player.displayClientMessage(Component.translatable("crew.radaraddon.m1_no_thermal"), true);
        }
    }

    /** CREW-P3S: mouse aim ⇄ manual traverse; manual starts from the barrel's direction, mouse resumes where the sight was. */
    static void setManual(Minecraft mc, boolean on) {
        if (on == manual || mc.player == null) return;
        if (on) {
            double[] start = barrelLocal(mc, 1f);
            if (start == null) {
                Object ship = ship(mc);
                double[] b = ship == null ? null : basis(ship);
                start = b == null ? null : CrewGunRules.worldToLocal(mc.player.getViewYRot(1f), mc.player.getViewXRot(1f), b);
            }
            if (start == null) {
                mc.player.displayClientMessage(Component.translatable("crew.radaraddon.scope_mode_unavailable"), true);
                return;
            }
            CrewGunOptics o = optics;
            double[] s = CrewGunRules.steer(start[0], start[1], 0, sens, o == null ? Double.NaN : o.pitchMin(), o == null ? Double.NaN : o.pitchMax());
            wantYaw = s[0];
            wantPitch = s[1];
            manual = true;
        } else {
            double[] w = wantedWorld(mc);
            manual = false;
            if (w != null) {                                     // the mouse picks up where the sight looked (review 4.2 S2)
                mc.player.setYRot((float) w[0]);
                mc.player.setXRot((float) w[1]);
                mc.player.yRotO = mc.player.getYRot();
                mc.player.xRotO = mc.player.getXRot();
            }
        }
        mc.player.displayClientMessage(Component.translatable(manual ? "crew.radaraddon.scope_mode_manual" : "crew.radaraddon.scope_mode_mouse"), true);
        RadarAddonMod.LOGGER.info("[CREW] gun sight: {} (local yaw {} pitch {}, {} deg/tick)", manual ? "manual traverse" : "mouse aim",
                String.format(java.util.Locale.ROOT, "%.1f", wantYaw), String.format(java.util.Locale.ROOT, "%.1f", wantPitch), sens);
    }

    /** One tick of manual traverse from the movement keys (review M2': mount-local angles, pitch within the mount's range). */
    private static void steer(Minecraft mc) {
        if (mc.screen != null) return;
        int keys = (mc.options.keyUp.isDown() ? CrewGunRules.K_UP : 0) | (mc.options.keyDown.isDown() ? CrewGunRules.K_DOWN : 0)
                | (mc.options.keyLeft.isDown() ? CrewGunRules.K_LEFT : 0) | (mc.options.keyRight.isDown() ? CrewGunRules.K_RIGHT : 0);
        CrewGunOptics o = optics;
        double[] s = CrewGunRules.steer(wantYaw, wantPitch, keys, sens, o == null ? Double.NaN : o.pitchMin(), o == null ? Double.NaN : o.pitchMax());
        if (s == null) return;
        wantYaw = s[0];
        wantPitch = s[1];
    }

    /** The wanted direction as world MC angles {yaw, pitch down} through the ship's render attitude now; null if unknown. */
    @Nullable
    static double[] wantedWorld(Minecraft mc) {
        Object ship = ship(mc);
        double[] b = ship == null ? null : basis(ship);
        return b == null ? null : CrewGunRules.localToWorld(wantYaw, wantPitch, b);
    }

    /** The client ship of the player's seat, when it is the status's ship. */
    @Nullable
    static Object ship(Minecraft mc) {
        CrewGunStatusPacket s = last;
        if (s == null || mc.player == null || mc.level == null || !(mc.player.getVehicle() instanceof CrewSeatEntity se)) return null;
        Object ship = VsPhysics.shipAt(mc.level, se.blockPosition());
        if (ship == null) ship = VsPhysics.entityShip(se);
        return ship == null || VsPhysics.shipId(ship) != s.shipId ? null : ship;
    }

    /** The ship's local x, y, z axes in the world through its render transform (CrewGunRules.localToWorld's basis); null if unknown. */
    @Nullable
    static double[] basis(Object ship) {
        double[] b = new double[9];
        Vec3[] axes = {new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1)};
        for (int a = 0; a < 3; a++) {
            Vec3 w = VsPhysics.directionToWorld(ship, axes[a], true);
            if (w == null) return null;
            b[a * 3] = w.x;
            b[a * 3 + 1] = w.y;
            b[a * 3 + 2] = w.z;
        }
        return b;
    }

    /** CREW-P3S: this client's copy of the gun entity (optics' poceId), alive; null if unknown. */
    @Nullable
    static PitchOrientedContraptionEntity gunEntity(Minecraft mc) {
        CrewGunOptics o = optics;
        if (o == null || o.poceId() < 0 || mc.level == null) return null;
        Entity e = mc.level.getEntity(o.poceId());
        return e instanceof PitchOrientedContraptionEntity poce && poce.isAlive() ? poce : null;
    }

    /** The bore direction of the client gun entity in its own frame (shipyard = the ship's frame when it lives there). */
    @Nullable
    static Vec3 bore(PitchOrientedContraptionEntity poce, float pt) {
        Direction fire = poce.getInitialOrientation();
        if (fire == null) return null;
        Vec3 fwd = new Vec3(fire.getStepX(), fire.getStepY(), fire.getStepZ());
        Vec3 look = poce.applyRotation(fwd, pt);
        return look == null || look.lengthSqr() < 1e-8 ? fwd : look.normalize();
    }

    static boolean inShipyard(PitchOrientedContraptionEntity poce) {
        return CannonScopeAttachments.looksShipyard(poce.getX(), poce.getZ());
    }

    /** The barrel's direction now in the mount's own angles {yaw, pitch up}; null without the gun entity / ship. */
    @Nullable
    static double[] barrelLocal(Minecraft mc, float pt) {
        PitchOrientedContraptionEntity poce = gunEntity(mc);
        Vec3 d = poce == null ? null : bore(poce, pt);
        if (d == null) return null;
        if (inShipyard(poce)) return CrewGunRules.localAngles(new double[]{d.x, d.y, d.z});
        Object ship = ship(mc);
        double[] b = ship == null ? null : basis(ship);
        double[] w = CrewGunRules.worldAngles(new double[]{d.x, d.y, d.z});
        return b == null || w == null ? null : CrewGunRules.worldToLocal(w[0], w[1], b);
    }

    /** The barrel's direction now in the world (unit; the HUD's marker in manual traverse); null if unknown. */
    @Nullable
    public static Vec3 barrelWorld(Minecraft mc, float pt) {
        PitchOrientedContraptionEntity poce = gunEntity(mc);
        Vec3 d = poce == null ? null : bore(poce, pt);
        if (d == null) return null;
        if (!inShipyard(poce)) return d;
        Object ship = ship(mc);
        Vec3 w = ship == null ? null : VsPhysics.directionToWorld(ship, d, true);
        return w == null || w.lengthSqr() < 1e-8 ? null : w.normalize();
    }

    /**
     * CREW-P3S (review M3' / N2): the scope's eyepiece this frame - {@link CannonScopeAttachments#eyeWorldOnPoce}'s formula
     * (mount point on the gun + bore × EYE_FORWARD) on this client's gun entity, in shipyard coordinates, then through the ship's
     * render transform (as the P3 sight point). Null without a scope / the gun entity.
     */
    @Nullable
    static Vec3 eyepiece(Minecraft mc, float pt) {
        CrewGunOptics o = scope();
        PitchOrientedContraptionEntity poce = o == null ? null : gunEntity(mc);
        Vec3 look = poce == null ? null : bore(poce, pt);
        if (look == null) return null;
        Vec3 eye;
        if (o.m1()) {                                            // SCOPE-M1 (3.7 #9c): the modern scope's offsets on the gun
            eye = com.yourname.radaraddon.cannon.ModernScopeEye.inGunFrame(poce, o.camSide(), o.camFwd(), pt);
        } else {
            Vec3 attach = poce.toGlobalVector(CannonScopeAttachments.localAttachOnPoce(poce.getInitialOrientation(), o.side()), pt);
            eye = attach.add(look.scale(CannonScopeAttachments.EYE_FORWARD));
        }
        // user 11-19 ("炮镜的实际位置然后再伸长"): on a turret the view starts at the scope itself - a modern scope block at its
        // own cell, a T0 scope at its eyepiece - pushed forward along the bore only past the turret's cells, the scope's offset
        // from the bore kept (TurretGunBackend.sightLocal: the same walk); the barrel exit only when that cannot be read
        com.yourname.radaraddon.turret.TurretRingBlockEntity ring = TurretEye.ringOf(poce);
        if (ring != null) {
            com.yourname.radaraddon.turret.TurretTrunnionBlockEntity tr = TurretEye.trunnionOf(poce);
            net.minecraft.core.BlockPos cell = o.m1() && tr != null ? TurretEye.modernScopeCell(ring, tr.getBlockPos()) : null;
            Vec3 base = cell != null ? TurretEye.scopeCellEye(ring, cell, pt) : eye;
            Vec3 own = TurretEye.scopeEye(ring, poce, base, pt);
            eye = own != null ? own : TurretEye.eye(ring, poce, pt);
        }
        return gunFrameToWorld(mc, eye);
    }

    /** A point in the gun entity's frame (shipyard when it lives on a ship) through the client ship's render transform. */
    @Nullable
    static Vec3 gunFrameToWorld(Minecraft mc, @Nullable Vec3 p) {
        if (p == null) return null;
        if (!CannonScopeAttachments.looksShipyard(p)) return p;
        Object ship = ship(mc);
        return ship == null ? null : VsPhysics.pointToWorld(ship, p, true);
    }

    /** User 11-18: no scope on a turret gun - the eye where the barrel leaves the turret, this frame; null off a turret. */
    @Nullable
    static Vec3 turretEye(Minecraft mc, float pt) {
        PitchOrientedContraptionEntity poce = gunEntity(mc);
        com.yourname.radaraddon.turret.TurretRingBlockEntity ring = TurretEye.ringOf(poce);
        return ring == null ? null : gunFrameToWorld(mc, TurretEye.eye(ring, poce, pt));
    }

    /** The sight's world point this frame: the scope's eyepiece, else the status's ship-local point through the client ship's render transform. */
    @Nullable
    public static Vec3 sightWorld(Minecraft mc) {
        return sightWorld(mc, 1f);
    }

    @Nullable
    public static Vec3 sightWorld(Minecraft mc, float pt) {
        Vec3 eye = eyepiece(mc, pt);
        if (eye != null) return eye;
        eye = turretEye(mc, pt);
        if (eye != null) return eye;
        CrewGunStatusPacket s = last;
        if (s == null || mc.player == null || mc.level == null || !(mc.player.getVehicle() instanceof CrewSeatEntity se)) return null;
        Object ship = VsPhysics.shipAt(mc.level, se.blockPosition());
        if (ship == null) ship = VsPhysics.entityShip(se);
        if (ship == null || VsPhysics.shipId(ship) != s.shipId) return null;
        // the status carries the sight as an offset from this seat's block (card review 8.2 H4)
        return VsPhysics.pointToWorld(ship, Vec3.atLowerCornerOf(se.blockPosition()).add(s.sx, s.sy, s.sz), true);
    }

    /** The sight's line of view this frame (unit, world): the wanted direction by hand, else where the player looks. */
    @Nullable
    public static Vec3 lookWorld(Minecraft mc, float pt) {
        if (mc.player == null) return null;
        if (manual()) {
            double[] w = wantedWorld(mc);
            double[] d = w == null ? null : CrewGunRules.dir(w[0], w[1]);
            if (d != null) return new Vec3(d[0], d[1], d[2]);
        }
        return mc.player.getViewVector(pt);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        if (!active()) return;
        Minecraft mc = Minecraft.getInstance();
        float pt = (float) e.getPartialTick();
        Vec3 at = sightWorld(mc, pt);
        if (at == null || mc.player == null) return;
        try {
            CameraPositions.set(e.getCamera(), at);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            broken = true;
            active = false;
            RadarAddonMod.LOGGER.warn("[CREW] gun sight camera disabled", ex);
            return;
        }
        double[] w = manual ? wantedWorld(mc) : null;            // review M2': the camera = the wanted direction by hand
        if (w != null) {
            e.setYaw((float) w[0]);
            e.setPitch((float) w[1]);
        } else {
            e.setYaw(mc.player.getViewYRot(pt));
            e.setPitch(mc.player.getViewXRot(pt));
        }
        e.setRoll(0);
    }

    @SubscribeEvent
    public static void fov(ViewportEvent.ComputeFov e) {
        if (!active()) return;
        double f = e.getFOV() / zoom();
        fovDeg = f;
        e.setFOV(f);
    }

    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent e) {
        if (!active()) return;
        int dir = e.getScrollDelta() > 0 ? 1 : e.getScrollDelta() < 0 ? -1 : 0;
        CrewGunOptics o = scope();
        Minecraft mcw = Minecraft.getInstance();
        int what = CrewGunRules.wheel(Screen.hasControlDown(), CrewScopeZero.xDown(mcw), manual, o != null);
        if (what == CrewGunRules.W_SENS) {                       // Ctrl + wheel: traverse speed (by hand)
            if (dir != 0) {
                sens = CrewGunRules.sens(sens, dir);
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) mc.player.displayClientMessage(Component.translatable("crew.radaraddon.scope_sens",
                        String.format(java.util.Locale.ROOT, "%.2f", sens)), true);
            }
        } else if (what == CrewGunRules.W_ZERO) {               // X + wheel: the T0 scope's zero range (user 11-18, card 3.4)
            // SCOPE-M1 (3.7.1 #10): in the M1 sight the same keys set the stored range by hand - stepped from the shown range
            CrewLaseResultPacket lr = o.m1() ? m1Lase() : null;
            int base = o.m1() ? com.yourname.radaraddon.crew.CrewLaser.wheelBase(lr == null ? com.yourname.radaraddon.crew.CrewLaser.BATTLESIGHT : lr.stored)
                    : o.rangeZero();                                 // CREW review M1: from the stored range, never a failed reading
            if (dir != 0 && mcw.level != null) CrewScopeZero.stepGun(dir, base, mcw.level.getGameTime());
        } else if (o != null && o.m1()) {                        // SCOPE-M1: two fields of view, 3x / 10x (card 1.4)
            m1Zoom = dir > 0 ? 1 : dir < 0 ? 0 : m1Zoom;
        } else if (o != null) {                                  // the scope's own magnification range
            mag = CrewGunRules.mag(mag, dir, CrewGunOptics.MAG_MIN, o.magMax());
        } else {
            zoom = dir > 0 ? 1 : dir < 0 ? 0 : zoom;
        }
        e.setCanceled(true);
    }

    /** CREW-P3S (card 3.0 S2): by hand WASD traverse the gun, they do not drive (P2 reads no keys: the vehicle coasts). */
    @SubscribeEvent
    public static void movement(MovementInputUpdateEvent e) {
        if (!manual() || CrewPanel.driving()) return;
        Input in = e.getInput();
        in.forwardImpulse = 0;
        in.leftImpulse = 0;
        in.up = false;
        in.down = false;
        in.left = false;
        in.right = false;
    }

    @SubscribeEvent
    public static void interact(InputEvent.InteractionKeyMappingTriggered e) {
        if(Minecraft.getInstance().screen!=null) return;
        if (!active() && !thirdPerson()) return;                 // user 11-19: third person fires too
        if (e.isAttack() && !attackBlocked) fireSeq++;
        e.setSwingHand(false);
        e.setCanceled(true);
    }

    @SubscribeEvent
    public static void hand(RenderHandEvent e) {
        if (active()) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        attackBlocked=false;
        active = false;
        third = false;
        thirdAim = null;
        camBefore = null;
        last = null;
        lastWorld=null;
        held = 0;
        seq = 0;                                                // the server forgets the old sequence too (8.3 M3)
        optics = null;                                          // CREW-P3S
        manual = false;
        CrewScopeZero.reset();
    }
}
