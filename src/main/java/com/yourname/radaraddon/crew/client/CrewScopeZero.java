package com.yourname.radaraddon.crew.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.cannon.CannonScopeBallistics;
import com.yourname.radaraddon.crew.CrewGunRules;
import com.yourname.radaraddon.crew.CrewGunZeroPacket;
import com.yourname.radaraddon.crew.CrewNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import org.lwjgl.glfw.GLFW;

/**
 * CREW-P3S user 11-18 "两种都要" (card 3.4): the client side of the T0 scope's zero range - X + wheel at the crew's sight steps
 * it over {@code CannonScopeBallistics.RANGE_STEPS} (the binding the scope's own controller had: X held, raw key), and the T0
 * scope item's screen sets the preset of the item in hand. Both go as one {@link CrewGunZeroPacket}; the server decides and
 * answers with the optics packet (the HUD's zero line) and an action-bar line. Client only. Top-level.
 */
public final class CrewScopeZero {
    private CrewScopeZero() {}

    /** The last value asked from the crew view and when (client game time): the base of the next notch until the optics show it. */
    private static int pending = -1;
    private static long pendingAt;

    /** X held (the scope's own zero key, raw like CannonScopeClientController's; clear of SCOPE-M1's E / T / LCtrl+T / LCtrl+E). */
    public static boolean xDown(Minecraft mc) {
        return mc.getWindow() != null && InputConstants.isKeyDown(mc.getWindow().getWindow(), GLFW.GLFW_KEY_X);
    }

    /** One notch of X + wheel at the crew's sight: the next / previous zero step from the optics' zero (or the last request). */
    public static void stepGun(int dir, int opticsZero, long now) {
        int base = CrewGunRules.zeroBase(opticsZero, pending, pendingAt, now);
        int next = CannonScopeBallistics.stepRange(base, dir);
        if (next == base) return;                                         // at 0 / 500 already
        pending = next;
        pendingAt = now;
        CrewNetwork.sendToServer(new CrewGunZeroPacket(CrewGunRules.ZT_GUN, InteractionHand.MAIN_HAND, next));
    }

    /** The T0 scope item screen: the zero preset of the item in {@code hand} (the server judges the item in that hand on receipt). */
    public static void sendHand(InteractionHand hand, int rangeZero) {
        CrewNetwork.sendToServer(new CrewGunZeroPacket(CrewGunRules.ZT_HAND, hand, rangeZero));
    }

    /** The sight closed / the client left the world: no request pending. */
    public static void reset() {
        pending = -1;
        pendingAt = 0;
    }
}
