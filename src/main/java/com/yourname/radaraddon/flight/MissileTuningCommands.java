package com.yourname.radaraddon.flight;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MissileTuningCommands {
    private MissileTuningCommands() {}
    @SubscribeEvent public static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("radarmissile").requires(s -> s.hasPermission(2))
                .executes(c -> status(c.getSource(), false))
                .then(Commands.literal("reset").executes(c -> {
                    MissileTuningData.get(c.getSource().getLevel()).set(MissileFlightScale.WORLD_DEFAULT);
                    return status(c.getSource(), true);
                }));
        for (String name : new String[]{"speed", "acceleration"}) {
            root.then(Commands.literal(name).then(Commands.argument("multiplier",
                    DoubleArgumentType.doubleArg(MissileFlightScale.MIN, MissileFlightScale.MAX)).executes(c -> {
                double value = DoubleArgumentType.getDouble(c, "multiplier");
                if (!MissileFlightScale.valid(value)) {
                    c.getSource().sendFailure(Component.literal("倍率须为 0.1–16 的有限数值"));
                    return 0;
                }
                var data = MissileTuningData.get(c.getSource().getLevel());
                var old = data.scale();
                data.set(new MissileFlightScale(name.equals("speed") ? value : old.speed(),
                        name.equals("acceleration") ? value : old.acceleration()));
                return status(c.getSource(), true);
            })));
        }
        event.getDispatcher().register(root);
    }
    private static int status(CommandSourceStack source, boolean changed) {
        var s = MissileTuningData.get(source.getLevel()).scale();
        source.sendSuccess(() -> Component.literal("导弹极速 ×" + s.speed() + "，加速度 ×" + s.acceleration()
                + "（全维度；随世界保存；/radarmissile reset 恢复默认）"), changed);
        return 1;
    }
}
