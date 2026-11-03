package com.radarprobe;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** /radarprobe status | /radarprobe mark <text>  (op level 2). A mark is a line you can find in the file later. */
public final class ProbeCommands {
	private ProbeCommands() {}

	static void register(CommandDispatcher<CommandSourceStack> d) {
		d.register(Commands.literal("radarprobe").requires(s -> s.hasPermission(2))
				.then(Commands.literal("status").executes(c -> {
					c.getSource().sendSuccess(() -> Component.literal("[radarprobe] tracked=" + ProbeEvents.tracked() + " " + ProbeWriter.status()
							+ " folder=" + ProbeWriter.folder() + " " + ProbeHotfix.status() + " " + ProbeHotfixIr.status()), false);
					return 1;
				}))
				.then(Commands.literal("mark").then(Commands.argument("text", StringArgumentType.greedyString()).executes(c -> {
					String text = StringArgumentType.getString(c, "text");
					var src = c.getSource();
					var pos = src.getPosition();
					ProbeWriter.emit(Json.of("mark").s("text", text).s("by", src.getTextName()).xyz("pos", pos.x, pos.y, pos.z)
							.s("dim", src.getLevel().dimension().location().toString()));
					src.sendSuccess(() -> Component.literal("[radarprobe] mark written"), false);
					return 1;
				}))));
	}
}
