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
			.then(Commands.literal("veil").then(Commands.argument("tag", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(c -> {
				VeilDump.tag = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "tag");
				VeilDump.pending = 1;
				c.getSource().sendSuccess(() -> Component.literal("[stagemark] veil dump armed: " + VeilDump.tag), false);
				return 1;
			})))
			.then(Commands.literal("glstate").then(Commands.argument("tag", com.mojang.brigadier.arguments.StringArgumentType.word()).then(Commands.argument("frames", IntegerArgumentType.integer(1, 20)).executes(c -> {
				GlStateDump.tag = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "tag");
				GlStateDump.frames = IntegerArgumentType.getInteger(c, "frames");
				c.getSource().sendSuccess(() -> Component.literal("[stagemark] glstate armed: " + GlStateDump.tag), false);
				return 1;
			}))))
			.then(Commands.literal("apfield").then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word()).then(Commands.argument("v", IntegerArgumentType.integer(0, 1)).executes(c -> {
				String n = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "name");
				int v = IntegerArgumentType.getInteger(c, "v");
				String r;
				try {
					var f = Class.forName("com.yourname.radaraddon.dhground.client.DhGroundMeshAfterPack").getDeclaredField(n);
					f.setAccessible(true);
					f.setBoolean(null, v == 1);
					r = n + " = " + f.getBoolean(null);
				} catch (Throwable t) { r = "failed " + t; }
				String rr = r;
				c.getSource().sendSuccess(() -> Component.literal("[stagemark] apfield " + rr), false);
				return 1;
			}))))
			.then(Commands.literal("off").executes(c -> {
				StageProbe.frames = 0;
				c.getSource().sendSuccess(() -> Component.literal("[stagemark] off"), false);
				return 1;
			})));
	}
}
