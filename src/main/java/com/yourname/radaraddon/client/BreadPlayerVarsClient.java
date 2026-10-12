package com.yourname.radaraddon.client;

import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables.PlayerVariables;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** Bread 玩家变量同步；由 {@code SafeClientDispatch} 反射调用。 */
public final class BreadPlayerVarsClient {

    private BreadPlayerVarsClient() {}

    public static void apply(PlayerVariables data) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        PlayerVariables variables = player.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null)
                .orElse(new PlayerVariables());
        variables.UCAVtime = data.UCAVtime;
        variables.UCAVlogic = data.UCAVlogic;
        variables.UCAVcoorX = data.UCAVcoorX;
        variables.UCAVcoorY = data.UCAVcoorY;
        variables.UCAVcoorZ = data.UCAVcoorZ;
        variables.laserpointerchange = data.laserpointerchange;
        variables.flash_time = data.flash_time;
        variables.flashed = data.flashed;
        variables.camera_shake = data.camera_shake;
        variables.camera_shake_time = data.camera_shake_time;
        variables.nuke_fog = data.nuke_fog;
        variables.nuke_fog_time = data.nuke_fog_time;
        variables.nuclear_camera_shake = data.nuclear_camera_shake;
    }
}
