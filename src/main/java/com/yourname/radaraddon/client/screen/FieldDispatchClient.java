package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.campaign.CampaignNetwork;
import com.yourname.radaraddon.campaign.FieldDispatchRequest;
import com.yourname.radaraddon.campaign.DispatchDay;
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
    private static long checkedDay=-1, announced;

    // The current edition counts down locally. Archived pages keep their printed time.
    static String pulse(CompoundTag board) {
        String clock=board.getString("pulse");
        int seconds=board.getInt("pulseSeconds");
        if(seconds<=0) return clock;
        var level=Minecraft.getInstance().level;
        if(level==null) return clock;
        int left=DispatchDay.secondsLeft(level.getDayTime());
        return (left/60<10?"0":"")+left/60+":"+(left%60<10?"0":"")+left%60;
    }

    private static void bind() {
        var active=Minecraft.getInstance().getConnection();
        if(connection.get()!=active || active==null) {
            connection=new WeakReference<>(active);
            hall=BlockPos.ZERO;
            archive=new CompoundTag();
            unread=false;
            checkedDay=-1;
            announced=0;
        }
    }

    // Bound to the connection, not a screen instance: resizing or opening another radio
    // must not force another poll. Keep the position current for receipts.
    static boolean checkDay(BlockPos pos,long dayTime) {
        bind();
        hall=pos;
        long day=DispatchDay.of(dayTime);
        if(connection.get()==null || day<=checkedDay) return false;
        checkedDay=day;
        send(FieldDispatchRequest.STATUS,0);
        return true;
    }
    static void milu() { send(FieldDispatchRequest.MILU,0); }
    static void requestMissing() {
        long cached=latest().getLong("no");
        if(cached==0 || cached!=announced) send(FieldDispatchRequest.READ,cached);
    }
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
        announced=tag.getLong("no");
        if(!tag.contains("issues")) {
            if(Minecraft.getInstance().screen instanceof FieldDispatchScreen) requestMissing();
            return;
        }
        if(tag.getBoolean("delta")) {
            var current=archive.getList("issues",Tag.TAG_COMPOUND);
            if(tag.getLong("no")==archive.getLong("no") && !current.isEmpty())
                current.set(0,tag.getList("issues",Tag.TAG_COMPOUND).getCompound(0));
        } else archive=tag;
    }
}
