package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.network.CompanyHallActionPacket;
import com.yourname.radaraddon.shipyard.ChequeCurrency;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/** C2S contains no recipient, balance, clock, story or kill totals. */
public record FieldDispatchRequest(BlockPos hall,int action,long no) {
    public static final int STATUS=0,READ=1,CLAIM=2,MILU=3;
    static final int REWARD=20;
    private static final Map<ServerPlayer,long[]> last=new WeakHashMap<>();

    static void encode(FieldDispatchRequest p,FriendlyByteBuf b) {
        b.writeBlockPos(p.hall); b.writeByte(p.action); b.writeLong(p.no);
    }
    static FieldDispatchRequest decode(FriendlyByteBuf b) {
        return new FieldDispatchRequest(b.readBlockPos(),b.readUnsignedByte(),b.readLong());
    }
    static void handle(FieldDispatchRequest p,Supplier<NetworkEvent.Context> s) {
        var context=s.get();
        var player=context.getSender();
        if(player!=null) context.enqueueWork(()->p.accept(player));
        context.setPacketHandled(true);
    }

    private void accept(ServerPlayer p) {
        if(action<STATUS || action>MILU || !DispatchFront.eligible(p)
                || !CompanyHallActionPacket.requireNearHall(p,hall)) return;
        var l=p.server.overworld();
        var data=CampaignSavedData.get(l);
        if(data.foreign!=null) return;
        long now=l.getGameTime()+1;
        long[] times=last.computeIfAbsent(p,ignored->new long[5]);
        long previous=times[action];
        if(previous>0 && now-previous<(action==STATUS?10:action==READ?5:1)) return;
        times[action]=now;
        if(action==MILU) {
            times[4]=previous==0 || now-previous>240 ? 1 : times[4]+1;
            if(times[4]==5) FieldDispatchData.hit(l,"milu");
            return;
        }
        // Reads and signatures must not run the publication clock.
        var press=data.dispatch;
        var archive=press.archive;
        if(action==STATUS) { notice(p,press); return; }
        boolean full=false;
        if(action==CLAIM) {
            if(no<=0 || no>archive.latest()) return;
            if(!archive.signed(p.getUUID(),no)) {
                if(CampaignRewards.fits(p,REWARD)!=REWARD) {
                    full=true;
                } else if(archive.sign(p.getUUID(),no)) {
                    data.setDirty();
                    ChequeCurrency.giveChequePoints(p,REWARD);
                    p.getInventory().setChanged();
                    p.containerMenu.broadcastChanges();
                }
            }
        }
        boolean delta=action==READ && no>0 && no==archive.latest();
        var reply=status(p,press);
        var pages=archive.export(p.getUUID(),delta);
        if(!pages.isEmpty()) {
            var front=pages.getCompound(0);
            front.put("board",press.board(l,p,data));
            front.put("bulletins",FieldDispatchArchive.lines(press.wires(l,p,data,front.getString("body"))));
        }
        if(full) reply.putLong("needsSpace",no);
        reply.put("issues",pages);
        reply.putBoolean("delta",delta);
        CampaignNetwork.dispatch(p,new FieldDispatchSnapshot(reply));
    }

    private static CompoundTag status(ServerPlayer p,FieldDispatchData press) {
        var tag=new CompoundTag();
        long latest=press.archive.latest();
        tag.putLong("no",latest);
        tag.putBoolean("unread",latest>0 && !press.archive.signed(p.getUUID(),latest));
        return tag;
    }
    static void notice(ServerPlayer p,FieldDispatchData press) {
        CampaignNetwork.dispatch(p,new FieldDispatchSnapshot(status(p,press)));
    }
}
