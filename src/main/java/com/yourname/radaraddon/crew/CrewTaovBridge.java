package com.yourname.radaraddon.crew;

import com.verr1.taov.entities.npcs.TaovBaseNpc;
import com.verr1.taov.entities.npcs.crew.BaseCrewNpc;
import com.verr1.taov.items.npc_tool.NPCToolItem;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * CREW-P1 card 3.1 (TAOV bridge; user 11-17 D6 "own crew + TAOV compatible"). The ONLY class in crew/ that imports TAOV; loaded
 * only through {@link CrewTaovInstall} when taov_core is present. Written against the decompiled TAOV 0.7.21
 * (research/taov-controlcraft-ai-20261025): {@code BaseCrewNpc extends TaovBaseNpc extends PathfinderMob}
 * ({@code TaovBaseNpc.isWorking}, {@code getUp(Level)}), {@code NPCToolItem.getUUIDs(ItemStack)} (static, :48) reading the item
 * NBT string list {@code SelectedNPCs} (written by the private setUUIDs, :66).
 * <ul>
 * <li>Holding TAOV's NPC tool and right clicking one of OUR crew seats: always cancelled (client too, result SUCCESS) so TAOV's
 *     own handling (seat-teleport / bed / formation move, NPCToolItem:110-222) does not also run; the selected TAOV crew within
 *     {@link CrewRules#TAOV_PICK_RADIUS} are woken ({@code getUp}), taken off whatever they ride, {@code isWorking=false} (exactly
 *     what the NPC tool itself does, :128/:140-142, TK-018 #4d exception) and sent through the same boarding as ours.</li>
 * <li>Every TAOV crew NPC joining a server level gets our {@link CrewBoardGoal} (inactive unless we gave it an order).</li>
 * </ul>
 * TAOV's NPC tool on Create seats, beds and the ground is untouched (we only act on our seat blocks). Top-level.
 */
public final class CrewTaovBridge {
    private CrewTaovBridge() {}

    static final String SELECTED = "SelectedNPCs";
    /** SRG name of Mob.goalSelector (also visible in the decompiled BaseCrewNpc.registerGoals). */
    static final String GOAL_SELECTOR = "f_21345_";
    /** Resolved once at install (code review 11): a missing field means no bridge, not an exception per TAOV crew joining. */
    private static java.lang.reflect.Field goalSelector;

    static void install() throws ReflectiveOperationException {
        // the API this bridge was written against; a different TAOV throws here and CrewTaovInstall logs it
        NPCToolItem.class.getMethod("getUUIDs", ItemStack.class);
        TaovBaseNpc.class.getField("isWorking");
        TaovBaseNpc.class.getMethod("getUp", Level.class);
        goalSelector = ObfuscationReflectionHelper.findField(Mob.class, GOAL_SELECTOR);
        CrewKinds.setTaov(e -> e instanceof BaseCrewNpc);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, PlayerInteractEvent.RightClickBlock.class, CrewTaovBridge::onRightClick);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, EntityJoinLevelEvent.class, CrewTaovBridge::onJoin);
        CrewSeats.log("TAOV crew bridge installed (NPC tool on crew seats, boarding goal on TAOV crew)");
    }

    static void onJoin(EntityJoinLevelEvent e) {
        if (!(e.getEntity() instanceof BaseCrewNpc npc) || e.getLevel().isClientSide) return;
        try {
            if (goalSelector.get(npc) instanceof GoalSelector goals) goals.addGoal(1, new CrewBoardGoal(npc));
        } catch (IllegalAccessException ex) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CREW] TAOV crew {}: boarding goal not added", npc.getStringUUID(), ex);
        }
    }

    static void onRightClick(PlayerInteractEvent.RightClickBlock e) {
        ItemStack stack = e.getItemStack();
        if (!(stack.getItem() instanceof NPCToolItem)) return;
        BlockPos pos = e.getPos();
        if (!(e.getLevel().getBlockState(pos).getBlock() instanceof CrewSeatBlock)) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (!(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof ServerPlayer player)) return;
        Vec3 seatW = CrewSeats.blockWorld(level, pos);
        List<UUID> ids = NPCToolItem.getUUIDs(stack);
        List<PathfinderMob> crew = new ArrayList<>();
        int far = 0;
        for (UUID id : ids) {
            Entity en = level.getEntity(id);
            if (!(en instanceof BaseCrewNpc npc) || !npc.isAlive() || npc.getVehicle() instanceof CrewSeatEntity) continue;
            Vec3 w = CrewSeats.worldPos(npc);
            if (w == null || seatW == null || w.distanceTo(seatW) > CrewRules.TAOV_PICK_RADIUS) {
                far++;
                continue;
            }
            if (npc.getPose() == Pose.SLEEPING) npc.getUp(level);
            if (npc.isPassenger()) npc.stopRiding();
            npc.isWorking = false;
            crew.add(npc);
        }
        int n = crew.isEmpty() ? 0 : CrewBoarding.board(level, pos, crew, player);
        // the ones we sent leave the tool's selection, same format TAOV writes (string list)
        ListTag keep = new ListTag();
        for (UUID id : ids) if (!CrewOrders.has(id)) keep.add(StringTag.valueOf(id.toString()));
        stack.getOrCreateTag().put(SELECTED, keep);
        player.displayClientMessage(Component.translatable("crew.radaraddon.taov_aboard", n, far), true);
    }
}
