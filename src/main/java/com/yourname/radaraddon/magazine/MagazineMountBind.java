package com.yourname.radaraddon.magazine;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.ItemStack;

/** 一门炮架在一座弹药区上的绑定。顶层类，避免写进 tick 类。 */
public final class MagazineMountBind {

    public static final int IDLE = 0;
    public static final int HOIST = 1;
    public static final int RAM = 2;

    public BlockPos pos;
    public long shipId;
    public int slot = -1;
    public int powder = 1;
    public int ready;
    public int phase = IDLE;
    public int phaseTicks;
    public int phaseNeed;
    /** 0 正常，1 找不到炮，2 药室拒装，3 等待弹头，4 药筒未进闩，5 药室已满。 */
    public int fail;
    public int seatKind;
    public int borePower;
    public boolean shellInBore;
    public boolean boreFull;
    public boolean boreDamp;
    /** 速射闩，药量锁 1。 */
    public boolean quickfire;
    /** 已经从待发架取下、还没进膛的这一发。 */
    public ItemStack hoisted = ItemStack.EMPTY;
    /** 进膛后界面上留的弹名。 */
    public String loadedName = "";

    public MagazineMountBind(BlockPos pos, long shipId) {
        this.pos = pos.immutable();
        this.shipId = shipId;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("Pos", NbtUtils.writeBlockPos(pos));
        tag.putLong("Ship", shipId);
        tag.putInt("Slot", slot);
        tag.putInt("Powder", powder);
        tag.putInt("Ready", ready);
        tag.putInt("Phase", phase);
        tag.putInt("PhaseTicks", phaseTicks);
        tag.putInt("PhaseNeed", phaseNeed);
        tag.putInt("Fail", fail);
        tag.putInt("Seat", seatKind);
        tag.putInt("BorePower", borePower);
        tag.putBoolean("ShellIn", shellInBore);
        tag.putBoolean("BoreFull", boreFull);
        tag.putBoolean("BoreDamp", boreDamp);
        tag.putBoolean("Qf", quickfire);
        tag.put("Hoisted", hoisted == null || hoisted.isEmpty() ? new CompoundTag() : hoisted.save(new CompoundTag()));
        tag.putString("LoadedName", loadedName == null ? "" : loadedName);
        return tag;
    }

    public static MagazineMountBind load(CompoundTag tag) {
        MagazineMountBind b = new MagazineMountBind(NbtUtils.readBlockPos(tag.getCompound("Pos")), tag.getLong("Ship"));
        b.slot = tag.getInt("Slot");
        b.powder = tag.getInt("Powder");
        b.ready = tag.getInt("Ready");
        b.phase = tag.getInt("Phase");
        b.phaseTicks = tag.getInt("PhaseTicks");
        b.phaseNeed = tag.getInt("PhaseNeed");
        b.fail = tag.getInt("Fail");
        b.seatKind = tag.getInt("Seat");
        b.borePower = tag.getInt("BorePower");
        b.shellInBore = tag.getBoolean("ShellIn");
        b.boreFull = tag.getBoolean("BoreFull");
        b.boreDamp = tag.getBoolean("BoreDamp");
        b.quickfire = tag.getBoolean("Qf");
        b.hoisted = tag.contains("Hoisted") ? ItemStack.of(tag.getCompound("Hoisted")) : ItemStack.EMPTY;
        b.loadedName = tag.getString("LoadedName");
        return b;
    }

    public String phaseText() {
        if (fail == 1) return "找不到炮";
        if (fail == 2) return "药室拒装";
        if (fail == 3) return "等待弹头";
        if (fail == 4) return "药筒未进闩";
        if (fail == 5) return "药室已满";
        if (phase == HOIST) return "扬弹";
        if (phase == RAM) return "送弹";
        if (ready > 0) return "待送";
        return "待命";
    }
}
