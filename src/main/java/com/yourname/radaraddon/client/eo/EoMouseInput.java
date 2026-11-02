package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.MissileChaseCamController;

/** Input ownership shared by a pod and its missile view. Vanilla has already applied sensitivity. */
public final class EoMouseInput {
    public static final EoInputBuffer BUFFER = new EoInputBuffer();
    private EoMouseInput() {}

    public static boolean capture(double yaw, double pitch) {
        // PL-008 操作台摇杆：右键进入后鼠标推杆、视角不动（右键退出）
        if (com.yourname.radaraddon.client.console.ConsoleStickCapture.captureMouse(yaw * 0.15, pitch * 0.15)) return true;
        if (com.yourname.radaraddon.client.observer.ObserverController.captureMouse(yaw * .15, pitch * .15)) return true;
        // An uncaged rack seeker (cockpit corner tile) owns the mouse until it is released with I.
        if (RackSeekerTile.captureMouse(yaw * 0.15, pitch * 0.15)) return true;
        // NB-1 Norden bombsight: the mouse turns / trims the stabilised line of sight.
        if (com.yourname.radaraddon.client.bombsight.NordenSightClient.captureMouse(yaw * 0.15, pitch * 0.15)) return true;
        if (!LaserPodClientController.isActive() && !MissileChaseCamController.isActive()) return false;
        if (net.minecraft.client.Minecraft.getInstance().screen != null) { BUFFER.clear(); return true; }
        if (!MissileChaseCamController.isActive() || MissileChaseCamController.isMitlSteer()) {
            // Entity.turn normally converts these input units to degrees with the same factor.
            BUFFER.add(yaw * 0.15, pitch * 0.15);
        } else {
            MissileChaseCamController.orbitMouse(yaw * 0.15, pitch * 0.15);   // weapon camera: the mouse looks around, the player keeps its heading
        }
        return true;
    }
}
