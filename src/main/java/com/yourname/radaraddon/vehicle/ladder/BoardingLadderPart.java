package com.yourname.radaraddon.vehicle.ladder;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.entity.PartEntity;

/**
 * One collision cell of a boarding ladder (BL-1): a small solid box players stand on and click (Forge multipart, like the
 * ender dragon's parts). Its box is set by the ladder every tick on both sides from BoardingLadderGeometry; clicks and
 * hits go to the ladder. Never saved or sent on its own (the ladder's id + 1 + index on both sides). Not in Forge's global
 * part table: LadderPartIndex hands the parts to Level.getEntities and getEntityOrPart (BL-4).
 */
public class BoardingLadderPart extends PartEntity<BoardingLadderEntity> {
    final int index, kind;

    public BoardingLadderPart(BoardingLadderEntity parent, int index, int kind) {
        super(parent);
        this.index = index;
        this.kind = kind;
        this.noPhysics = true;
    }

    @Override
    protected void defineSynchedData() {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean canBeCollidedWith() { return true; }

    @Override
    public boolean isPickable() { return true; }

    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) { return getParent().interactPart(this, player, hand); }

    @Override
    public boolean hurt(DamageSource source, float amount) { return getParent().hurtPart(source); }

    @Override
    public boolean is(Entity other) { return this == other || getParent() == other; }

    @Override
    public ItemStack getPickResult() { return getParent().getPickResult(); }
}
