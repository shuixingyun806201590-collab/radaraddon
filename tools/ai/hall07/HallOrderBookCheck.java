package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanyOffer;
import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.strike.StrikeContractData;
import com.yourname.radaraddon.company.strike.StrikeTargetPicker;

import java.util.List;
import java.util.UUID;

/** Runs against the compiled production snapshot and order classes. No game world needed. */
public final class HallOrderBookCheck {
    private static void expect(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static CompanyOffer offer(int i) {
        var t=StrikeTargetPicker.pick(i,"北港",0,0,250,new int[0],new int[0],null,null,101L+i);
        var o=new CompanyOffer(new UUID(1,i),CompanyContract.Kind.BOMB,0,0,i,0,"",0,3000,256,7200,"","",t.label(),true);
        o.strike=t;
        return o;
    }

    private static CompanyContract signed(int i) {
        var c=new CompanyContract(new UUID(2,i),CompanyContract.Kind.BOMB,0,0,i,0,"",0,3000,256,0,0,
                "","","",true,false,false,false,0,0);
        c.strike=new StrikeContractData(offer(i).strike,0,12020);
        return c;
    }

    private static CompanySnapshot snapshot(CompanyContract... contracts) {
        var s=new CompanySnapshot();
        s.contracts.addAll(List.of(contracts));
        return s;
    }

    public static void main(String[] args) {
        var b=new HallOrderBook();
        var a=snapshot();
        a.offers.addAll(List.of(offer(1),offer(2)));
        b.update(a);
        expect(b.selected==null && b.urgent.isEmpty(),"initial page");
        b.select(b.available.get(1));
        var refreshed=snapshot();
        refreshed.offers.addAll(List.of(offer(2),offer(1)));
        b.update(refreshed);
        expect(b.selected==b.available.get(0),"same-size reorder");
        expect(b.selected.title().equals("摧毁敌军通信枢纽") && b.selected.status(0).startsWith("限 "),"offer label");
        expect(b.sign()==refreshed.offers.get(0),"acceptance UUID");
        var c=signed(2);
        b.update(snapshot(signed(1),c));
        expect(b.reveal && b.contract()==c && b.urgent.isEmpty(),"new signed UUID");
        for (int i=0;i<20;i++) b.tick();
        expect(b.urgent.size()==2 && b.selected.status(b.time()).equals("10:00"),"urgency threshold");
        for (int i=0;i<100;i++) b.tick();
        expect(b.time()==40,"stale clock");
        var ready=signed(2);
        ready.strike.photoState=StrikeContractData.PHOTO_READY;
        b.update(snapshot(ready));
        expect(b.awaitingPhoto(ready.id) && b.contract()==ready,"light refresh without bytes");
        ready.strike.photo=new byte[]{1};
        b.update(snapshot(ready));
        expect(!b.awaitingPhoto(ready.id),"photo returned");
        var retake=signed(2);
        retake.strike.photo=ready.strike.photo;
        b.update(snapshot(retake));
        expect(b.awaitingPhoto(retake.id),"retake keeps previous print pending");
        retake.strike.photoState=StrikeContractData.PHOTO_READY;
        retake.strike.photo=new byte[0];
        b.update(snapshot(retake));
        expect(b.awaitingPhoto(retake.id),"light reply after retake must fetch full photo");
        retake.strike.photo=new byte[]{2};
        retake.strike.reachedTick=1;
        var done=snapshot(retake);
        done.gameTime=1000;
        b.update(done);
        expect(!b.awaitingPhoto(retake.id) && b.urgent.isEmpty(),"replacement / reached yield");
        retake.claimed=true;
        b.update(snapshot(retake));
        expect(b.signed.isEmpty() && b.selected==null,"settlement");
        var f=new HallFieldOrder("site/1","紧急回防","据点 1","01:23","","","","");
        b.fieldOrders(List.of(f));
        b.select(b.urgent.get(0));
        expect(b.sign()==null && b.contract()==null,"front dispatch cannot be signed");
        b.fieldOrders(List.of());
        expect(b.selected==null,"dispatch gone");
        b.update(a);
        b.select(b.available.get(0));
        b.sign();
        b.select(b.available.get(1));
        var other=snapshot(signed(1));
        other.offers.add(offer(2));
        b.update(other);
        expect(b.selected.offer()==other.offers.get(0),"late acceptance cannot steal selection");
        b.update(snapshot());
        expect(b.selected==null,"removed offer");
        System.out.println("PASS 07-OPS selection, signing, urgency, photo retake and stale orders");
    }
}
