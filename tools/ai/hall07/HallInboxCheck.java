package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.company.CompanyContract;
import com.yourname.radaraddon.company.CompanyOffer;
import com.yourname.radaraddon.company.CompanySnapshot;
import com.yourname.radaraddon.company.strike.StrikeConfig;
import com.yourname.radaraddon.company.strike.StrikeContractData;
import com.yourname.radaraddon.company.strike.StrikeTarget;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Run with the Forge 1.20.1 development classpath. All data stays in memory. */
public final class HallInboxCheck {
    public final List<Object> news = new ArrayList<>();
    public String key() { return "screen.taov_core.economy_daily.news.ads1"; }

    private static void check(boolean value, String why) {
        if (!value) throw new AssertionError(why);
    }

    private static CompanyOffer offer(CompanyContract.Kind kind) {
        return new CompanyOffer(UUID.randomUUID(), kind, 0, 0, 0, 0, "", 0, 0, 0, 0, "", "", "", true);
    }

    private static CompanyContract contract(CompanyContract.Kind kind) {
        return new CompanyContract(UUID.randomUUID(), kind, 0, 0, 0, 0, "", 0, 0, 0,
                0, 1, "", "", "", true, false, false, false, 0, 0);
    }

    static HallInbox read(CompanySnapshot snapshot) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            snapshot.withPhotos = false;
            snapshot.write(buf);
            var copy = CompanySnapshot.read(buf);
            check(!buf.isReadable(), "light sync consumed");
            return HallInbox.fromSnapshot(copy, false);
        } finally {
            buf.release();
        }
    }

    private static void rewards(CompanyOffer offer) {
        var s = new CompanySnapshot();
        s.maxActive = 1;
        s.pendingMoney = s.pendingRp = 50;
        var cargo = contract(CompanyContract.Kind.CARGO);
        cargo.completed = true;
        s.contracts.add(cargo);
        var c = contract(CompanyContract.Kind.BOMB);
        s.contracts.add(c);
        check(!read(s).claimable(), "campaign balance, ordinary reward and missing strike");
        var d = c.strike = StrikeContractData.start(offer.strike, 0, UUID.randomUUID());
        check(d.record(d.target.cx, d.target.cz, StrikeConfig.REQUIRED_YIELD, 1), "on target");
        s.gameTime = d.reachedTick + StrikeConfig.SETTLE_GRACE_TICKS - 1;
        check(!read(s).claimable(), "projected payout still in grace");
        s.gameTime++;
        check(HallInbox.fromSnapshot(s, false).claimable() && !d.settled && !c.claimed,
                "claim can settle due strike without mutating preview");
        d.settle(s.gameTime, false);
        c.completed = true;
        check(d.claim(0, 0).give > 0 && read(s).claimable() && !read(s).special(), "uncollected reward");
        s.offers.add(offer);
        check(read(s).special() && read(s).claimable(), "offer and reward coexist");
        var next = contract(CompanyContract.Kind.BOMB);
        next.strike = StrikeContractData.start(offer.strike, s.gameTime, UUID.randomUUID());
        s.contracts.add(next);
        s.gameTime = next.strike.deadlineTick - 1;
        check(read(s).urgent() && read(s).claimable() && !read(s).special(), "previous reward and active deadline");
        s.contracts.remove(next);
        c.claimed = true;
        check(!read(s).claimable(), "already collected");
        c.claimed = c.completed = false;
        d = c.strike = StrikeContractData.start(offer.strike, 0, UUID.randomUUID());
        s.gameTime = d.deadlineTick;
        check(!read(s).claimable(), "timeout without delivery");
        d.settle(s.gameTime, false);
        c.completed = c.failed = true;
        check(d.debt > 0 && !read(s).claimable() && !read(s).special(), "fine is never a reward");
        c.completed = c.failed = false;
        d = c.strike = StrikeContractData.start(offer.strike, 0, UUID.randomUUID());
        check(d.record(d.target.cx, d.target.cz, 32, 1) && read(s).claimable(), "partial reward at deadline");
    }

    public static void main(String[] args) throws Exception {
        check(!new HallInbox(false, true, -1).claimable(), "legacy constructor");
        var snapshot = new CompanySnapshot();
        snapshot.maxActive = 2;
        snapshot.gameTime = 40 * 60 * 20;
        snapshot.offers.add(offer(CompanyContract.Kind.CARGO));
        snapshot.offers.add(offer(CompanyContract.Kind.SWEEP));
        snapshot.offers.add(offer(CompanyContract.Kind.HOLD));
        snapshot.contracts.add(contract(CompanyContract.Kind.CARGO));
        check(!read(snapshot).special() && !read(snapshot).urgent() && !read(snapshot).unread(), "ordinary offers, expiry and clock");
        var o = offer(CompanyContract.Kind.BOMB);
        snapshot.offers.add(o);
        check(!read(snapshot).special(), "invalid target");
        o.strike = new StrikeTarget(3, "town", "rail", "B7", 0, 0, 55,
                new int[]{0, 20, 20}, new int[]{0, 0, 20}, 0, 0, 50, 192, 0);
        rewards(o);
        check(read(snapshot).special(), "available strike");
        snapshot.activeCount = 2;
        check(!read(snapshot).special(), "full slots");
        snapshot.activeCount = 1;
        var strike = contract(CompanyContract.Kind.BOMB);
        snapshot.contracts.add(strike);
        var data = StrikeContractData.start(o.strike, snapshot.gameTime, UUID.randomUUID());
        strike.strike = data;
        check(!read(snapshot).special() && !read(snapshot).urgent() && read(snapshot).remainingSeconds()==7200, "active limit, 2h clock");
        snapshot.gameTime += StrikeConfig.DURATION_TICKS - 12001;
        check(!read(snapshot).urgent() && read(snapshot).remainingSeconds()==601, "eleven-minute side of threshold");
        snapshot.gameTime++;
        check(read(snapshot).urgent() && read(snapshot).remainingSeconds()==600, "warning threshold");
        snapshot.gameTime = data.deadlineTick-1;
        check(read(snapshot).urgent() && read(snapshot).remainingSeconds()==1, "last tick");
        data.reachedTick = snapshot.gameTime;
        check(!read(snapshot).urgent(), "already delivered");
        data.reachedTick = -1;
        strike.failed = true;
        check(!read(snapshot).urgent(), "failed");
        strike.failed = false;
        snapshot.gameTime++;
        check(read(snapshot).remainingSeconds()==-1 && !read(snapshot).urgent(), "deadline");
        data.settled = true;
        strike.completed = true;
        data.debt = 12;
        check(!read(snapshot).special(), "debt");
        data.debt = 0;
        check(read(snapshot).special() && !read(snapshot).claimable(), "slot restored, zero payout");
        var paper = new HallInboxCheck();
        paper.news.add(paper);
        check(HallInbox.headlines(paper).isEmpty(), "advertisement excluded");
        check(!HallInbox.hasNewLines(List.of("A","B"), List.of("B")), "removed line");
        check(!HallInbox.hasNewLines(List.of("A","B"), List.of("B","A")), "reordered lines");
        check(HallInbox.hasNewLines(List.of("A"), List.of("A","A")), "repeated edition entry");
        check(HallInbox.hasNewLines(List.of("A","B"), List.of("C","B")), "edited issue");
        check(!HallInbox.hasNewLines(List.of(), List.of()), "empty issue");
        check(HallInbox.fromSnapshot(snapshot,true).unread(), "paper independent of contract");
        System.out.println("PASS HallInbox: light snapshot, offers, rewards, slots, debt, game time, deadline, grace, ads, new articles");
    }
}
