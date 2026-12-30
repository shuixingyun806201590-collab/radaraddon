package com.yourname.radaraddon.testflight.craft;

import io.netty.buffer.Unpooled;
import java.util.Arrays;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** Standalone offline test. No optional wire classes, physical key presses or client required. */
public final class SeatWireStateTest {
    private static final String[] NOTES={"前灯","舱门","制动","备用"};
    private static final int[] KEYS={65,66,-2,-9};

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    private static void checkLayout(SeatWireLayout layout) {
        check(layout.valid() && layout.toggleMask()==10);
        check(Arrays.equals(layout.keys(),KEYS) && Arrays.equals(layout.notes(),NOTES));
    }

    public static void main(String[] args) {
        var state=new SeatWireState();
        check(state.input(15)==0);
        for (int toggle=0;toggle<16;toggle++) {
            var layout=new SeatWireLayout(KEYS,toggle,NOTES);
            check(layout.valid());
            for (int mask=0;mask<16;mask++) {
                state.restore(layout,0);
                check(state.input(mask)==mask && state.signals()==mask);
                check(state.input(mask)==0);
                check(state.input(0)==(mask & ~toggle) && state.signals()==(mask & toggle));
                check(state.input(mask)==mask && state.signals()==(mask & ~toggle));
                state.input(0);
                check(state.signals()==0);
            }
        }
        var layout=new SeatWireLayout(KEYS,10,NOTES);
        state.configure(layout);
        state.input(15);
        CompoundTag saved=new CompoundTag();
        layout.save(saved);
        saved.putInt("Latched",state.latched());
        var loaded=SeatWireLayout.load(saved);
        checkLayout(loaded);
        state.restore(loaded,saved.getInt("Latched"));
        check(state.signals()==10 && state.input(0)==0);
        check(state.configure(new SeatWireLayout(new int[]{65,-1,67,68},10,NOTES))==2);
        check(state.signals()==8 && state.input(2)==0);
        check(state.configure(SeatWireLayout.EMPTY)==8 && state.signals()==0);
        check(!new SeatWireLayout(new int[]{42,42,43,44},0,NOTES).valid());
        check(!new SeatWireLayout(new int[]{-10,42,43,44},0,NOTES).valid());
        check(!new SeatWireLayout(KEYS,16,NOTES).valid());
        check(SeatWireLayout.load(new CompoundTag()).bound()==0);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            SeatWireFrame.encode(new SeatWireFrame(71,10,layout),buf);
            var frame=SeatWireFrame.decode(buf);
            check(frame.target()==71 && frame.signals()==10);
            checkLayout(frame.layout());
            SeatWireInput.encode(new SeatWireInput(71,5,null),buf);
            check(buf.readableBytes()==5);
            check(SeatWireInput.decode(buf).equals(new SeatWireInput(71,5,null)));
            SeatWireInput.encode(new SeatWireInput(SeatWireFrame.EDIT,0,layout),buf);
            checkLayout(SeatWireInput.decode(buf).edit());
            SeatWireInput.encode(new SeatWireInput(SeatWireFrame.EDIT,0,null),buf);
            check(SeatWireInput.decode(buf).edit()==null && !buf.isReadable());
        } finally {
            buf.release();
        }
        System.out.println("PASS 256 mode/input combinations, dismount, rebind, NBT, validation, packet round trips");
    }
}
