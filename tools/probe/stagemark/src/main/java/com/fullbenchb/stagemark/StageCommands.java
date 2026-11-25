package com.fullbenchb.stagemark;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public final class StageCommands {
	private StageCommands() {}

	@SubscribeEvent
	public static void register(RegisterClientCommandsEvent e) {
		e.getDispatcher().register(Commands.literal("stagemark")
			.then(Commands.literal("depth").then(Commands.argument("frames", IntegerArgumentType.integer(1, 100)).executes(c -> {
				StageProbe.frames = IntegerArgumentType.getInteger(c, "frames");
				c.getSource().sendSuccess(() -> Component.literal("[stagemark] sampling " + StageProbe.frames + " frames -> " + StageProbe.file()), false);
				return 1;
			})))
			.then(Commands.literal("pt").then(Commands.argument("x", IntegerArgumentType.integer(0)).then(Commands.argument("y", IntegerArgumentType.integer(0)).executes(c -> {
				StageProbe.extraX = IntegerArgumentType.getInteger(c, "x");
				StageProbe.extraY = IntegerArgumentType.getInteger(c, "y");
				c.getSource().sendSuccess(() -> Component.literal("[stagemark] extra point " + StageProbe.extraX + "," + StageProbe.extraY), false);
				return 1;
			}))))
			.then(Commands.literal("markers").then(Commands.argument("on", IntegerArgumentType.integer(0, 1)).executes(c -> {
				StageProbe.markers = IntegerArgumentType.getInteger(c, "on") == 1;
				c.getSource().sendSuccess(() -> Component.literal("[stagemark] markers " + StageProbe.markers), false);
				return 1;
			})))
			.then(Commands.literal("off").executes(c -> {
				StageProbe.frames = 0;
				c.getSource().sendSuccess(() -> Component.literal("[stagemark] off"), false);
				return 1;
			})));
	}
}
