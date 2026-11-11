package com.yourname.radaraddon.smoke;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.Pose3d;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** Read-only diagnostics, invoked on the server thread by an operator. */
@Mod(SableSmoke.MOD_ID)
public final class SableSmoke {
    public static final String MOD_ID = "sable_smoke";

    public SableSmoke() {
        NeoForge.EVENT_BUS.addListener(SableSmoke::registerCommands);
    }

    private static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("sable_smoke")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("plot")
                .then(Commands.argument("x", DoubleArgumentType.doubleArg())
                    .then(Commands.argument("y", DoubleArgumentType.doubleArg())
                        .then(Commands.argument("z", DoubleArgumentType.doubleArg())
                            .executes(context -> checkPlot(context.getSource(), new Vec3(
                                DoubleArgumentType.getDouble(context, "x"),
                                DoubleArgumentType.getDouble(context, "y"),
                                DoubleArgumentType.getDouble(context, "z")))))))));
    }

    private static int checkPlot(CommandSourceStack source, Vec3 plot) {
        if (!Double.isFinite(plot.x) || !Double.isFinite(plot.y) || !Double.isFinite(plot.z)) {
            source.sendFailure(Component.literal("FAIL: coordinates must be finite."));
            return 0;
        }
        SubLevelAccess body = SableCompanion.INSTANCE.getContaining(source.getLevel(), plot);
        if (body == null) {
            source.sendSuccess(() -> Component.literal("NOT_RUN: no loaded sublevel at this plot position."), false);
            return 0;
        }
        UUID id = body.getUniqueId();
        // Use one detached pose for both operations. This is not proof of the engine thread contract.
        Pose3d pose = new Pose3d(body.logicalPose());
        Vec3 world = pose.transformPosition(plot);
        Vec3 restored = pose.transformPositionInverse(world);
        double errorSquared = restored.distanceToSqr(plot);
        if (!Double.isFinite(errorSquared) || errorSquared > 1.0e-12 || id == null) {
            source.sendFailure(Component.literal("FAIL: UUID/coordinate read; squared round-trip error=" + errorSquared));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("PASS_READ_ONLY: dimension=" + source.getLevel().dimension().location()
            + "; uuid=" + id + "; squared round-trip error=" + errorSquared
            + ". Lifecycle, native physics and gameplay NOT_RUN."), false);
        return 1;
    }
}
