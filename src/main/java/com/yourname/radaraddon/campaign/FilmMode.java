package com.yourname.radaraddon.campaign;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yourname.radaraddon.campaign.siege.SiegeSightings;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Camera operators stay ordinary players for networking, collision, world loading and human observers. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class FilmMode {
    private static final Set<UUID> hidden=ConcurrentHashMap.newKeySet();
    private FilmMode(){}
    public static boolean hidden(Entity e){return e instanceof ServerPlayer && hidden(e.getUUID());}
    public static boolean hidden(UUID id){return id!=null && !hidden.isEmpty() && hidden.contains(id);}

    static boolean change(UUID id,boolean on){return on ? hidden.add(id) : hidden.remove(id);}
    static LiteralArgumentBuilder<CommandSourceStack> commands(){
        return Commands.literal("film").requires(s->s.hasPermission(2))
            .then(Commands.argument("player",EntityArgument.player())
                .executes(ctx->apply(ctx,null))
                .then(Commands.literal("status").executes(ctx->apply(ctx,null)))
                .then(Commands.literal("on").executes(ctx->apply(ctx,true)))
                .then(Commands.literal("off").executes(ctx->apply(ctx,false))));
    }

    private static int apply(CommandContext<CommandSourceStack> ctx,Boolean enable)throws CommandSyntaxException{
        ServerPlayer player=EntityArgument.getPlayer(ctx,"player");
        UUID id=player.getUUID();
        if(enable!=null && change(id,enable) && enable)forget(player);
        boolean on=hidden(id);
        ctx.getSource().sendSuccess(()->Component.literal(player.getGameProfile().getName()
            +(on?" 已开启拍摄隐身，敌我 AI 忽略该玩家。退出服务器后自动关闭。":" 未开启拍摄隐身。")),false);
        return 1;
    }

    /** Only run at the transition. Do not clear another player's aggro or stop the battle. */
    private static void forget(ServerPlayer player){
        UUID id=player.getUUID();
        var level=player.serverLevel();
        SiegeSightings.forgetPerson(player.getId());
        var data=CampaignSavedData.get(level.getServer().overworld());
        for(var u:data.units.values())if(id.equals(u.hostile)){
            if("RAID".equals(u.task) || "RETURN".equals(u.task))u.hostile=null;
            else CampaignRuntime.lostContact(u);
            data.setDirty();
        }
        for(Entity entity:level.getAllEntities())if(entity instanceof Mob mob){
            var brain=mob.getBrain();
            boolean target=mob.getTarget()==player;
            boolean attack=brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null)==player;
            if(target)mob.setTarget(null);
            if(attack)brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            if(target || attack)mob.getNavigation().stop();
            if(brain.hasMemoryValue(MemoryModuleType.ANGRY_AT)
                    && id.equals(brain.getMemory(MemoryModuleType.ANGRY_AT).orElse(null)))
                brain.eraseMemory(MemoryModuleType.ANGRY_AT);
            if(mob.getLastHurtByMob()==player)mob.setLastHurtByMob(null);
            if(mob instanceof NeutralMob neutral && id.equals(neutral.getPersistentAngerTarget())){
                neutral.setPersistentAngerTarget(null);
                neutral.setRemainingPersistentAngerTime(0);
            }
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void target(LivingChangeTargetEvent event){
        if(hidden(event.getNewTarget()))event.setCanceled(true);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){
        if(event.getEntity() instanceof ServerPlayer p)change(p.getUUID(),false);
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event){hidden.clear();}
}
