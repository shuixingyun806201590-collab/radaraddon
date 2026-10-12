package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.magazine.MagazineMountBind;
import com.yourname.radaraddon.magazine.MagazineReadyRack;
import com.yourname.radaraddon.magazine.MagazineZone;
import net.minecraft.world.item.ItemStack;

/** 界面本地的闪光和回弹。不进数据包。 */
public final class MagazineConsoleAnim {

    public final int[] counts = new int[12];
    public boolean primed;
    public long wellFlashUntil;
    public int wellFlash = -1;
    public long shakeUntil;
    public int lastFail;
    public long selectUntil;
    public int selected = -1;
    public int prevSelected = -1;

    public final int[] seenTicks = new int[8];
    public final int[] seenPhase = new int[8];
    public final long[] seenAt = new long[8];
    public int lastMounts;
    public long slideUntil;
    public boolean held;
    public int lastHp = -1;
    public long repairUntil;
    public final int[] powderSeen = new int[8];
    public final boolean[] powderReady = new boolean[8];
    public int powderSlideMount = -1;
    public int powderDir;
    public long powderSlideUntil;
    public final ItemStack[] rackPrev = new ItemStack[MagazineReadyRack.COUNT];
    public boolean rackPrimed;
    public static final long SHIFT_MS = 500L;
    public long shiftUntil;
    public final long[] riseUntil = new long[MagazineReadyRack.COUNT];
    public final float[] heldBeat = new float[8];
    public boolean lockHeld;
    public float lockU;
    public ItemStack shiftShell = ItemStack.EMPTY;
    public boolean shipDrag;
    public double shipDragX;
    public double shipDragY;
    public double shipPressX;
    public double shipPressY;
    public int shipPressMount = -1;
    public float shipPanX;
    public float shipPanY;
    public float shipZoom = 1f;
    /** 炮座卡片滚过的行数。可见始终 3 行。 */
    public int cardScroll;

    public void observe(MagazineZone zone, int fail, int hp) {
        long now = System.currentTimeMillis();
        if (zone != null) {
            int n = Math.min(counts.length, zone.items.getSlots());
            boolean first = !primed;
            if (first) {
                for (int i = 0; i < n; i++) counts[i] = count(zone, i);
                primed = true;
            } else {
                for (int i = 0; i < n; i++) {
                    int c = count(zone, i);
                    if (c < counts[i]) {
                        wellFlash = i;
                        wellFlashUntil = now + 180L;
                    }
                    counts[i] = c;
                }
            }
            int mounts = zone.mounts.size();
            if (!first && mounts > lastMounts) slideUntil = now + 200L;
            lastMounts = mounts;
            int tracked = Math.min(powderSeen.length, mounts);
            for (int i = 0; i < tracked; i++) {
                int powder = zone.mounts.get(i).powder;
                if (powderReady[i] && powder != powderSeen[i] && !zone.mounts.get(i).quickfire) {
                    powderSlideMount = i;
                    powderDir = powder > powderSeen[i] ? 1 : -1;
                    powderSlideUntil = now + 200L;
                }
                powderSeen[i] = powder;
                powderReady[i] = true;
            }
            watchRack(zone, now);
        }
        if (lastHp >= 0 && hp > lastHp) repairUntil = now + 1000L;
        lastHp = hp;
        if (fail != 0 && lastFail == 0) shakeUntil = now + 280L;
        lastFail = fail;
    }

    private void watchRack(MagazineZone zone, long now) {
        boolean loading = false;
        for (int i = 0; i < zone.mounts.size(); i++) {
            int phase = zone.mounts.get(i).phase;
            if (phase == MagazineMountBind.HOIST || phase == MagazineMountBind.RAM) {
                loading = true;
                break;
            }
        }
        if (loading) shiftUntil = 0L;
        ItemStack[] cur = new ItemStack[MagazineReadyRack.COUNT];
        for (int i = 0; i < cur.length; i++) {
            ItemStack stack = zone.rack.shells.getStackInSlot(i);
            cur[i] = stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
        }
        if (!rackPrimed) {
            for (int i = 0; i < cur.length; i++) rackPrev[i] = cur[i];
            rackPrimed = true;
            return;
        }
        int shift = 0;
        if (rackPrev[0] != null && !rackPrev[0].isEmpty() && !sameStack(rackPrev[0], cur[0])) {
            for (int k = 1; k < cur.length; k++) {
                if (sameStack(rackPrev[k], cur[0])) {
                    shift = k;
                    break;
                }
                if (rackPrev[k] != null && !rackPrev[k].isEmpty()) break;
            }
            if (shift == 0 && cur[0].isEmpty()) shift = 1;
        }
        if (shift > 0) {
            shiftShell = rackPrev[0] == null ? ItemStack.EMPTY : rackPrev[0].copy();
            if (!loading) {
                shiftUntil = now + SHIFT_MS;
                if (!cur[cur.length - 1].isEmpty() && !sameStack(rackPrev[cur.length - 1], cur[cur.length - 1])) {
                    riseUntil[cur.length - 1] = now + SHIFT_MS;
                }
            }
        } else if (!loading) {
            for (int i = 0; i < cur.length; i++) {
                if ((rackPrev[i] == null || rackPrev[i].isEmpty()) && !cur[i].isEmpty()) {
                    riseUntil[i] = now + SHIFT_MS;
                }
            }
        }
        for (int i = 0; i < cur.length; i++) rackPrev[i] = cur[i];
    }

    private static boolean sameStack(ItemStack a, ItemStack b) {
        boolean ae = a == null || a.isEmpty();
        boolean be = b == null || b.isEmpty();
        if (ae || be) return ae && be;
        return ItemStack.isSameItemSameTags(a, b) && a.getCount() == b.getCount();
    }

    public float beat(int index, int phase, int ticks, int need) {
        int i = index < 0 || index >= seenTicks.length ? 0 : index;
        long now = System.currentTimeMillis();
        boolean restart = seenPhase[i] != phase || (ticks + 8 < seenTicks[i] && ticks < 5);
        if (restart) {
            seenPhase[i] = phase;
            seenTicks[i] = ticks;
            seenAt[i] = now;
            heldBeat[i] = 0f;
        } else if (ticks > seenTicks[i]) {
            seenTicks[i] = ticks;
            seenAt[i] = now;
        }
        int extra = (int) ((now - seenAt[i]) / 50L);
        int t = Math.min(Math.max(0, need), seenTicks[i] + Math.max(0, extra));
        float b = need <= 0 ? 0f : t / (float) need;
        if (b < heldBeat[i]) b = heldBeat[i];
        heldBeat[i] = b;
        return b;
    }

    public void noteSelect(int slot) {
        if (slot == selected && System.currentTimeMillis() < selectUntil) return;
        prevSelected = selected;
        selected = slot;
        selectUntil = System.currentTimeMillis() + 280L;
    }

    public int shakeX() {
        long now = System.currentTimeMillis();
        if (now > shakeUntil) return 0;
        return (now / 40L) % 2L == 0L ? 1 : -1;
    }

    public boolean wellHot(int slot) {
        return slot == wellFlash && System.currentTimeMillis() < wellFlashUntil;
    }

    public boolean selectHot(int slot) {
        return slot == selected && System.currentTimeMillis() < selectUntil;
    }

    private static int count(MagazineZone zone, int slot) {
        ItemStack stack = zone.items.getStackInSlot(slot);
        return stack.isEmpty() ? 0 : stack.getCount();
    }
}
