package com.yourname.radaraddon.testflight.craft;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** Four physical bindings. A negative key below -1 encodes mouse button -2-key. */
public record SeatWireLayout(int[] keys, int toggleMask, String[] notes) {
    static final SeatWireLayout EMPTY = new SeatWireLayout(new int[]{-1,-1,-1,-1},0,new String[]{"","","",""});

    public SeatWireLayout {
        keys=keys.clone();
        notes=notes.clone();
    }

    boolean valid() {
        if (keys.length!=4 || notes.length!=4 || (toggleMask & ~15)!=0) return false;
        for (int i=0;i<4;i++) {
            int key=keys[i];
            if (key < -9 || (key > -1 && key < 32) || key==256 || key>348) return false;
            for (int j=0;j<i;j++) if (key!=-1 && keys[j]==key) return false;
            if (notes[i]==null || notes[i].length()>16 || notes[i].chars().anyMatch(c->c<32 || c==127 || c==167))
                return false;
        }
        return true;
    }

    int bound() {
        int mask=0;
        for (int i=0;i<4;i++) if (keys[i]!=-1) mask|=1<<i;
        return mask;
    }

    void write(FriendlyByteBuf buf) {
        buf.writeByte(toggleMask);
        for (int i=0;i<4;i++) { buf.writeShort(keys[i]); buf.writeUtf(notes[i],16); }
    }

    static SeatWireLayout read(FriendlyByteBuf buf) {
        int toggles=buf.readUnsignedByte();
        int[] keys=new int[4];
        String[] notes=new String[4];
        for (int i=0;i<4;i++) { keys[i]=buf.readShort(); notes[i]=buf.readUtf(16); }
        return new SeatWireLayout(keys,toggles,notes);
    }

    void save(CompoundTag tag) {
        tag.putIntArray("Keys",keys);
        tag.putInt("Toggles",toggleMask);
        for (int i=0;i<4;i++) tag.putString("Note"+i,notes[i]);
    }

    static SeatWireLayout load(CompoundTag tag) {
        String[] notes=new String[4];
        for (int i=0;i<4;i++) notes[i]=tag.getString("Note"+i);
        var layout=new SeatWireLayout(tag.getIntArray("Keys"),tag.getInt("Toggles"),notes);
        return layout.valid() ? layout : EMPTY;
    }
}
