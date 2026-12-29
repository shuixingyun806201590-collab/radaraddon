package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.display.DesignatorFeedCapture;
import com.yourname.radaraddon.client.display.FcrBarrelFeedCapture;
import com.yourname.radaraddon.client.display.MissileChaseFeedCapture;
import com.yourname.radaraddon.client.display.PeriscopeFeedCapture;
import com.yourname.radaraddon.client.display.RcwsFeedCapture;
import com.yourname.radaraddon.client.display.WingmanEoFeedCapture;
import com.yourname.radaraddon.client.observer.ObserverController;
import com.yourname.radaraddon.client.director.DirectorClient;
import com.yourname.radaraddon.tank.client.TankSeatClient;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Who owns the main camera. One place for the three questions that used to be answered by separate lists (observer
 * start/keep, weapon camera key, VS mounted-camera skip); each keeps its own membership, which differ on purpose:
 * the observer also yields to RTS/tactical/telescope views, the weapon camera does not block on the HUD or sonar.
 */
@OnlyIn(Dist.CLIENT)
public final class CameraOwnership {
    private CameraOwnership() {}

    /** Another camera holds the view, so the observer may not start (and ends if one takes over). */
    public static boolean observerBlocked() {
        return LaserPodClientController.isActive() || observerBlockedExceptPod();
    }

    /** CCIP can steer the airframe while T alone owns the camera. Other camera owners still win. */
    public static boolean observerBlockedExceptPod() {
        if (TankSeatClient.scoped()) return true;
        if (DirectorClient.ownsCamera()) return true;
        return MissileChaseCamController.isActive()
                || PeriscopeClientController.isActive || CarrierTacticalController.active
                || DesignatorRtsHudRenderer.rtsModeActive || RtsHudRenderer.rtsModeActive
                || WingmanTacticalCam.active || CannonScopeClientController.isActive
                || BatteryTelescopeClientController.isActive || ControlCraftCameraCompat.isLinked()
                || NavalLandingPodCabinClient.inside()
                || com.yourname.radaraddon.client.bombsight.NordenSightClient.isActive();
    }

    /** An off-screen sensor feed is rendering this frame; live cameras must not overwrite its pose. */
    public static boolean feedCapturing() {
        return RcwsFeedCapture.isCapturing() || DesignatorFeedCapture.isCapturing() || FcrBarrelFeedCapture.isCapturing()
                || WingmanEoFeedCapture.isCapturing() || PeriscopeFeedCapture.isCapturing() || MissileChaseFeedCapture.isCapturing();
    }

    /** No other camera view is in charge of B (the head-track HUD and sonar are not cameras: flying needs them). */
    public static boolean weaponCamFree(Minecraft mc) {
        if (TankSeatClient.active()) return false;
        if (DirectorClient.ownsCamera()) return false;
        return mc.screen == null
                && !ObserverController.active()
                && !LaserPodClientController.isActive()
                && !DesignatorRtsHudRenderer.rtsModeActive
                && !PeriscopeClientController.isActive
                && !CannonScopeClientController.isActive
                && !CarrierTacticalController.active
                && !com.yourname.radaraddon.client.bombsight.NordenSightClient.isActive();
    }

    /** A detached world camera is live: VS must not pin the camera back to the player's seat. */
    public static boolean detachedWorldCamera() {
        if (TankSeatClient.scoped()) return true;
        if (DirectorClient.ownsCamera()) return true;
        if (com.yourname.radaraddon.testflight.craft.client.CraftClient.ownsView()) return true;
        if (ObserverController.active()) return true;
        if (com.yourname.radaraddon.client.vehcam.VehicleChaseCam.active()) return true;   // CAM-1 ground-vehicle third person
        if (com.yourname.radaraddon.crew.client.CrewGunView.active()) return true;         // CREW-P3 gun sight
        if (com.yourname.radaraddon.crew.client.CrewGunnerCam.active()) return true;       // CREW 11-19 gunner third person
        if (LaserPodClientController.isActive()) return true;
        if (MissileChaseCamController.isActive()) return true;
        if (com.yourname.radaraddon.client.bombsight.NordenSightClient.isActive()) return true;
        if (PeriscopeClientController.isActive && !PeriscopeClientController.isExiting()) return true;
        return feedCapturing();
    }
}
