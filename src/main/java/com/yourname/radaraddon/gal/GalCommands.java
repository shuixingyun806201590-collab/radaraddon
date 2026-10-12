package com.yourname.radaraddon.gal;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.company.tech.TechCatalog;
import com.yourname.radaraddon.company.tech.TechEditOps;
import com.yourname.radaraddon.newspaper.NewsPaperOps;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GalCommands {

    private GalCommands() {}

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("gal")
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "§a/gal editor  §7对话（节点可填 MC 指令）\n§a/gal play <id>\n§a/gal list\n"
                                            + "§a/gal tech  §7打开科技树编辑器（OP）\n"
                                            + "§a/gal tech factory [id]  §7工厂配方：材料与制造时间\n"
                                            + "§a/gal tech export [名]  §7写出 radaraddon/tech/*.json（科技+工厂，像蓝图）\n"
                                            + "§a/gal tech import <名>  §7从该文件覆盖本世界科技/配方\n"
                                            + "§a/gal tech packs  §7列出已导出的科技包\n"
                                            + "§a/gal tech recipe new [id] [科技]  §7给该科技加一条工厂配方\n"
                                            + "§a/gal tech recipe del <id>  §7只删配方，不删科技\n"
                                            + "§a/gal tech recipe <id> time <秒|如 72000>\n"
                                            + "§a/gal tech recipe <id> mat  §7主手当工厂材料\n"
                                            + "§a/gal tech new <id>  §7新建科技\n"
                                            + "§a/gal tech time/cheque/rp/name/blurb/media/prereq <id> <值>\n"
                                            + "§a/gal news  §7报纸编辑器（OP）\n"
                                            + "§a/gal news read [id]  §7读报\n"
                                            + "§a/gal news export|import|packs|give|publish|taov"), false);
                            return 1;
                        })
                        .then(Commands.literal("editor")
                                .requires(s -> s.hasPermission(2))
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    String msg = GalOps.openEditor(p, "welcome");
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                }))
                        .then(Commands.literal("play")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(ctx -> {
                                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                                            String id = StringArgumentType.getString(ctx, "id");
                                            String msg = GalOps.play(p, id);
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                            return 1;
                                        })))
                        .then(Commands.literal("list")
                                .requires(s -> s.hasPermission(2))
                                .executes(ctx -> {
                                    String msg = GalOps.listText(ctx.getSource().getServer());
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                }))
                        .then(Commands.literal("tech")
                                .requires(s -> s.hasPermission(2))
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    String msg = TechEditOps.openEditor(p, "");
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                })
                                .then(Commands.literal("factory")
                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                TechEditOps.openFactoryEditor(ctx.getSource().getPlayerOrException(), "")))
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                        TechEditOps.openFactoryEditor(ctx.getSource().getPlayerOrException(),
                                                                StringArgumentType.getString(ctx, "id"))))))
                                .then(Commands.literal("export")
                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                TechEditOps.exportPack(ctx.getSource().getPlayerOrException(), "")))
                                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                                .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                        TechEditOps.exportPack(ctx.getSource().getPlayerOrException(),
                                                                StringArgumentType.getString(ctx, "name"))))))
                                .then(Commands.literal("import")
                                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                                .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                        TechEditOps.importPack(ctx.getSource().getPlayerOrException(),
                                                                StringArgumentType.getString(ctx, "name"))))))
                                .then(Commands.literal("packs").executes(ctx -> {
                                    String msg = TechEditOps.listPacks();
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                }))
                                .then(Commands.literal("recipe")
                                        .then(Commands.literal("list").executes(ctx -> {
                                            String msg = TechEditOps.listRecipes(ctx.getSource().getServer());
                                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                            return 1;
                                        }))
                                        .then(Commands.literal("new")
                                                .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                        TechEditOps.createBlankRecipe(ctx.getSource().getPlayerOrException(), "", "")))
                                                .then(Commands.argument("id", StringArgumentType.word())
                                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                TechEditOps.createBlankRecipe(ctx.getSource().getPlayerOrException(),
                                                                        StringArgumentType.getString(ctx, "id"), "")))
                                                        .then(Commands.argument("tech", StringArgumentType.word())
                                                                .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                        TechEditOps.createBlankRecipe(ctx.getSource().getPlayerOrException(),
                                                                                StringArgumentType.getString(ctx, "id"),
                                                                                StringArgumentType.getString(ctx, "tech")))))))
                                        .then(Commands.literal("del")
                                                .then(Commands.argument("id", StringArgumentType.word())
                                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                TechEditOps.deleteRecipe(ctx.getSource().getPlayerOrException(),
                                                                        StringArgumentType.getString(ctx, "id"))))))
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .then(Commands.literal("time")
                                                        .then(Commands.argument("sec", IntegerArgumentType.integer(1, TechCatalog.MAX_FACTORY_SEC))
                                                                .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                        TechEditOps.patchRecipe(ctx.getSource().getPlayerOrException(),
                                                                                StringArgumentType.getString(ctx, "id"), "time",
                                                                                Integer.toString(IntegerArgumentType.getInteger(ctx, "sec")))))))
                                                .then(Commands.literal("name")
                                                        .then(Commands.argument("value", StringArgumentType.greedyString())
                                                                .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                        TechEditOps.patchRecipe(ctx.getSource().getPlayerOrException(),
                                                                                StringArgumentType.getString(ctx, "id"), "name",
                                                                                StringArgumentType.getString(ctx, "value"))))))
                                                .then(Commands.literal("mat")
                                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                TechEditOps.addRecipeMatFromHand(ctx.getSource().getPlayerOrException(),
                                                                        StringArgumentType.getString(ctx, "id")))))
                                                .then(Commands.literal("matclear")
                                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                TechEditOps.clearRecipeMats(ctx.getSource().getPlayerOrException(),
                                                                        StringArgumentType.getString(ctx, "id")))))))
                                .then(Commands.literal("list").executes(ctx -> {
                                    String msg = TechEditOps.listText(ctx.getSource().getServer());
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                }))
                                .then(Commands.literal("new")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .executes(ctx -> {
                                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                    String msg = TechEditOps.createBlank(p, StringArgumentType.getString(ctx, "id"));
                                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                                    return 1;
                                                })))
                                .then(Commands.literal("mat")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .executes(ctx -> {
                                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                    String msg = TechEditOps.addMatFromHand(p, StringArgumentType.getString(ctx, "id"));
                                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                                    return 1;
                                                })))
                                .then(Commands.literal("product")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .executes(ctx -> {
                                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                    String msg = TechEditOps.productFromHand(p, StringArgumentType.getString(ctx, "id"));
                                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                                    return 1;
                                                })))
                                .then(Commands.literal("del")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .executes(ctx -> {
                                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                                    String msg = TechEditOps.delete(p, StringArgumentType.getString(ctx, "id"));
                                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                                    return 1;
                                                })))
                                .then(Commands.literal("time")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .then(Commands.argument("sec", IntegerArgumentType.integer(1, 43200))
                                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                TechEditOps.patchField(ctx.getSource().getPlayerOrException(),
                                                                        StringArgumentType.getString(ctx, "id"), "time",
                                                                        Integer.toString(IntegerArgumentType.getInteger(ctx, "sec"))))))))
                                .then(Commands.literal("cheque")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .then(Commands.argument("n", IntegerArgumentType.integer(0, 9999))
                                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                TechEditOps.patchField(ctx.getSource().getPlayerOrException(),
                                                                        StringArgumentType.getString(ctx, "id"), "cheque",
                                                                        Integer.toString(IntegerArgumentType.getInteger(ctx, "n"))))))))
                                .then(Commands.literal("rp")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .then(Commands.argument("n", IntegerArgumentType.integer(0, 9999))
                                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                TechEditOps.patchField(ctx.getSource().getPlayerOrException(),
                                                                        StringArgumentType.getString(ctx, "id"), "rp",
                                                                        Integer.toString(IntegerArgumentType.getInteger(ctx, "n"))))))))
                                .then(Commands.literal("name")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                TechEditOps.patchField(ctx.getSource().getPlayerOrException(),
                                                                        StringArgumentType.getString(ctx, "id"), "name",
                                                                        StringArgumentType.getString(ctx, "value")))))))
                                .then(Commands.literal("blurb")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                TechEditOps.patchField(ctx.getSource().getPlayerOrException(),
                                                                        StringArgumentType.getString(ctx, "id"), "blurb",
                                                                        StringArgumentType.getString(ctx, "value")))))))
                                .then(Commands.literal("media")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .then(Commands.argument("value", StringArgumentType.greedyString())
                                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                TechEditOps.patchField(ctx.getSource().getPlayerOrException(),
                                                                        StringArgumentType.getString(ctx, "id"), "media",
                                                                        StringArgumentType.getString(ctx, "value")))))))
                                .then(Commands.literal("prereq")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .then(Commands.argument("value", StringArgumentType.word())
                                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                                        TechEditOps.patchField(ctx.getSource().getPlayerOrException(),
                                                                                StringArgumentType.getString(ctx, "id"), "prereq",
                                                                                StringArgumentType.getString(ctx, "value")))))))
                        )
                        .then(Commands.literal("news")
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    String msg = NewsPaperOps.open(p, "", p.hasPermissions(2) ? "editor" : "daily");
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                })
                                .then(Commands.literal("read")
                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                NewsPaperOps.open(ctx.getSource().getPlayerOrException(), "", "daily"))))
                                .then(Commands.literal("list").requires(s -> s.hasPermission(2)).executes(ctx -> {
                                    String msg = NewsPaperOps.listText(ctx.getSource().getServer());
                                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                                    return 1;
                                }))
                                .then(Commands.literal("new").requires(s -> s.hasPermission(2))
                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                NewsPaperOps.open(ctx.getSource().getPlayerOrException(), "", "add"))))
                                .then(Commands.literal("give").requires(s -> s.hasPermission(2))
                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                NewsPaperOps.open(ctx.getSource().getPlayerOrException(), "", "give"))))
                                .then(Commands.literal("daily").requires(s -> s.hasPermission(0))
                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                NewsPaperOps.open(ctx.getSource().getPlayerOrException(), "", "daily"))))
                                .then(Commands.literal("taov").requires(s -> s.hasPermission(2))
                                        .executes(ctx -> ok(ctx.getSource().getPlayerOrException(),
                                                NewsPaperOps.open(ctx.getSource().getPlayerOrException(), "", "daily"))))
                        )
        );
    }

    private static int ok(ServerPlayer p, String msg) {
        if (p != null) p.sendSystemMessage(Component.literal(msg));
        return 1;
    }
}
