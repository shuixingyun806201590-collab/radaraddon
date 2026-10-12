package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.bread.procedures.Shellrackexplode2Procedure;
import com.yourname.radaraddon.bread.procedures.ShellrackexplodeProcedure;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 弹药库中/小库殉爆外观：直接跑面包药架 Procedure（{@code /particle} + timedLoop），不另写一套。
 */
public final class ShellRackSpectacle {

    public enum Scale {
        TINY,
        MEDIUM
    }

    private ShellRackSpectacle() {}

    public static void play(ServerLevel level, Vec3 center, Scale scale) {
        if (level == null || center == null) return;
        if (scale == Scale.MEDIUM) {
            Shellrackexplode2Procedure.execute(level, center.x, center.y, center.z);
        } else {
            ShellrackexplodeProcedure.execute(level, center.x, center.y, center.z);
        }
        MagazineDiagLog.ok("COOKOFF", "spectacle SHELLRACK " + scale + " @ "
                + String.format("%.1f,%.1f,%.1f", center.x, center.y, center.z));
    }
}
