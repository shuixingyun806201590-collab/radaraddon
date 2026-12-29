package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.MissileChaseCamController;

/** Input ownership shared by a pod and its missile view. Vanilla has already applied sensitivity. */
public final class EoMouseInput {
    public static final EoInputBuffer BUFFER = new EoInputBuffer();
    private EoMouseInput() {}

    public static boolean capture(double yaw, double pitch) {
        if (com.yourname.radaraddon.tank.client.TankSeatClient.mouse(yaw, pitch)) return true;
        // 对讲机轮盘（11-05 重置）：开着时鼠标只推光标、视角不动
        if (com.yourname.radaraddon.client.RadioWheelOverlay.captureMouse(yaw * 0.15, pitch * 0.15)) return true;
        // CREW-UI1 车组指挥轮盘（对着自己的乘员长按右键）：同上
        if (com.yourname.radaraddon.crew.client.CrewPanel.capture(yaw * 0.15, pitch * 0.15)) return true;
        if (com.yourname.radaraddon.crew.client.CrewWheel.captureMouse(yaw * 0.15, pitch * 0.15)) return true;
        // LIMB-10 触手轮盘（同一套 commo rose）：座椅上长按右键开着时同上
        if (com.yourname.radaraddon.client.LimbTentacleOverlay.captureMouse(yaw * 0.15, pitch * 0.15)) return true;
        // PL-008 操作台摇杆：右键进入后鼠标推杆、视角不动（右键退出）
        if (com.yourname.radaraddon.client.console.ConsoleStickCapture.captureMouse(yaw * 0.15, pitch * 0.15)) return true;
        if (com.yourname.radaraddon.client.observer.ObserverController.captureMouse(yaw * .15, pitch * .15)) return true;
        // An uncaged rack seeker (cockpit corner tile) owns the mouse until it is released with I.
        if (RackSeekerTile.captureMouse(yaw * 0.15, pitch * 0.15)) return true;
        if (!LaserPodClientController.isActive() && !MissileChaseCamController.isActive())
            return com.yourname.radaraddon.testflight.craft.client.CraftClient.mouse(yaw,pitch);
        if (net.minecraft.client.Minecraft.getInstance().screen != null) { BUFFER.clear(); return true; }
        if (LaserPodClientController.controlsNose()) {
            // Unconsumed input goes to LocalPlayer.turn in MixinMouseHandlerEo.
            return com.yourname.radaraddon.testflight.craft.client.CraftClient.mouse(yaw,pitch);
        }
        if (!MissileChaseCamController.isActive() || MissileChaseCamController.isMitlSteer()) {
            // Entity.turn normally converts these input units to degrees with the same factor.
            BUFFER.add(yaw * 0.15, pitch * 0.15);
        } else {
            MissileChaseCamController.orbitMouse(yaw * 0.15, pitch * 0.15);   // weapon camera: the mouse looks around, the player keeps its heading
        }
        return true;
    }
}
