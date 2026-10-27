package com.yourname.radaraddon.vehicle.ladder;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Places a boarding ladder (BL-1) on the clicked face, platform toward where the player looks. */
public class BoardingLadderItem extends Item {
    public BoardingLadderItem(Properties p) { super(p); }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        if (!(level instanceof ServerLevel sl)) return InteractionResult.SUCCESS;
        Vec3 at = ctx.getClickedFace() == net.minecraft.core.Direction.UP ? ctx.getClickLocation()
                : Vec3.atBottomCenterOf(ctx.getClickedPos().relative(ctx.getClickedFace()));
        BoardingLadderEntity ladder = BoardingLadderRegistry.LADDER.get().create(sl);
        if (ladder == null) return InteractionResult.FAIL;
        float yaw = ctx.getPlayer() == null ? 0 : ctx.getPlayer().getYRot();
        // on the packets' grid from the first add packet on, so client and server cells match (BL-3)
        ladder.moveTo(BoardingLadderGeometry.netPos(at.x, false), BoardingLadderGeometry.netPos(at.y, true), BoardingLadderGeometry.netPos(at.z, false),
                BoardingLadderGeometry.netYaw(yaw), 0);
        if (!sl.noCollision(ladder, ladder.getBoundingBox())) return InteractionResult.FAIL;
        sl.addFreshEntity(ladder);
        sl.gameEvent(ctx.getPlayer(), GameEvent.ENTITY_PLACE, at);
        if (ctx.getPlayer() == null || !ctx.getPlayer().getAbilities().instabuild) ctx.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("item.radaraddon.boarding_ladder.tip1"));
        tip.add(Component.translatable("item.radaraddon.boarding_ladder.tip2"));
        tip.add(Component.translatable("item.radaraddon.boarding_ladder.tip3"));
    }
}
