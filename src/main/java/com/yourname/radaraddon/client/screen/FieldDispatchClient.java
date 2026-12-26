package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.campaign.CampaignNetwork;
import com.yourname.radaraddon.campaign.FieldDispatchRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import java.lang.ref.WeakReference;

public final class FieldDispatchClient {
    private static WeakReference<ClientPacketListener> connection=new WeakReference<>(null);
    private static BlockPos hall=BlockPos.ZERO;
    private static CompoundTag archive=new CompoundTag();
    private static boolean unread;
    private static long received;

    // Interpolate only the newest report between the server's five-second updates.
    static String pulse(CompoundTag board) {
        String clock=board.getString("pulse");
        int seconds=board.getInt("pulseSeconds");
        if(seconds<=0) return clock;
        var level=Minecraft.getInstance().level;
        if(level==null) return clock;
        int passed=(int)Math.min(5,Math.max(0,(level.getGameTime()-received)/20));
        if(passed==0) return clock;
        int left=Math.max(0,seconds-passed);
        return (left/60<10?"0":"")+left/60+":"+(left%60<10?"0":"")+left%60;
    }

    private static void bind() {
        var active=Minecraft.getInstance().getConnection();
        if(connection.get()!=active || active==null) {
            connection=new WeakReference<>(active);
            hall=BlockPos.ZERO;
            archive=new CompoundTag();
            unread=false;
        }
    }

    static void status(BlockPos pos) {
        bind();
        hall=pos;
        send(FieldDispatchRequest.STATUS,0);
    }
    static void milu() { send(FieldDispatchRequest.MILU,0); }
    static void refresh() { send(FieldDispatchRequest.READ,latest().getLong("no")); }
    static void claim(long no) { send(FieldDispatchRequest.CLAIM,no); }
    static CompoundTag latest() { bind(); return archive; }
    static boolean unread() { bind(); return unread; }

    private static void send(int action,long no) {
        if(!hall.equals(BlockPos.ZERO) && connection.get()!=null)
            CampaignNetwork.dispatch(new FieldDispatchRequest(hall,action,no));
    }

    public static void receive(CompoundTag tag) {
        bind();
        unread=tag.getBoolean("unread");
        if(!tag.contains("issues")) {
            if(Minecraft.getInstance().screen instanceof FieldDispatchScreen && archive.getLong("no")!=tag.getLong("no"))
                refresh();
            return;
        }
        var level=Minecraft.getInstance().level;
        received=level!=null?level.getGameTime():0;
        if(tag.getBoolean("delta")) {
            var current=archive.getList("issues",Tag.TAG_COMPOUND);
            if(tag.getLong("no")==archive.getLong("no") && !current.isEmpty())
                current.set(0,tag.getList("issues",Tag.TAG_COMPOUND).getCompound(0));
        } else archive=tag;
    }
}
