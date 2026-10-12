package com.yourname.radaraddon.economy;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 航线看板同步快照（含虚拟股市） */
public final class EconomySnapshot {

    public boolean taovOk;
    public int chequePoints;
    public int pendingShipYard;
    public int tradeRep;
    public int maxContracts;
    public int weekDeliveries;
    public int weekScout;
    public int weekKinds;
    public boolean weekRewardClaimed;
    public int dayNetProfit;
    public int dailyProfitCap;
    public int maxLots;
    public final List<HarborView> harbors = new ArrayList<>();
    public final List<RouteSuggestion> routes = new ArrayList<>();
    public final List<TradeContract> contracts = new ArrayList<>();
    public final List<StockLine> stocks = new ArrayList<>();
    public final List<MarketSeries.TickerView> tickers = new ArrayList<>();
    public final List<PositionView> positions = new ArrayList<>();

    public record HarborView(UUID id, String name, int x, int y, int z, boolean mine) {
        void write(FriendlyByteBuf buf) {
            buf.writeUUID(id);
            buf.writeUtf(name == null ? "" : name, 64);
            buf.writeVarInt(x);
            buf.writeVarInt(y);
            buf.writeVarInt(z);
            buf.writeBoolean(mine);
        }
        static HarborView read(FriendlyByteBuf buf) {
            return new HarborView(buf.readUUID(), buf.readUtf(64), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readBoolean());
        }
    }

    public record StockLine(String id, String name, int count) {
        void write(FriendlyByteBuf buf) {
            buf.writeUtf(id == null ? "" : id, 128);
            buf.writeUtf(name == null ? "" : name, 64);
            buf.writeVarInt(count);
        }
        static StockLine read(FriendlyByteBuf buf) {
            return new StockLine(buf.readUtf(128), buf.readUtf(64), buf.readVarInt());
        }
    }

    public record PositionView(UUID id, String itemId, String name, boolean isLong, int lots,
                               int entry, int mark, int unrealized, int margin) {
        void write(FriendlyByteBuf buf) {
            buf.writeUUID(id);
            buf.writeUtf(itemId, 128);
            buf.writeUtf(name, 64);
            buf.writeBoolean(isLong);
            buf.writeVarInt(lots);
            buf.writeVarInt(entry);
            buf.writeVarInt(mark);
            buf.writeVarInt(unrealized);
            buf.writeVarInt(margin);
        }
        static PositionView read(FriendlyByteBuf buf) {
            return new PositionView(buf.readUUID(), buf.readUtf(128), buf.readUtf(64), buf.readBoolean(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
        }
    }

    public static EconomySnapshot build(ServerPlayer player) {
        EconomySnapshot s = new EconomySnapshot();
        s.taovOk = TaovTradeBridge.available();
        EconomySavedData data = EconomySavedData.get(player.serverLevel());
        EconomyProfile profile = data.profile(player.getUUID());
        long now = System.currentTimeMillis();
        profile.ensureWeek(now);
        profile.ensureDay(now);
        EconomyOps.touchTradeIdentifier(player.serverLevel());

        CommodityLedger.Snapshot ledger = CommodityLedger.scan(player.getInventory());
        s.chequePoints = ledger.chequePoints();
        s.pendingShipYard = EconomyOps.shipYardPending(player);
        s.tradeRep = profile.tradeRep;
        s.maxContracts = profile.maxActiveContracts();
        s.weekDeliveries = profile.weekDeliveries;
        s.weekScout = profile.weekScout;
        s.weekKinds = profile.weekKindsTried;
        s.weekRewardClaimed = profile.weekRewardClaimed;
        s.dayNetProfit = profile.dayNetProfit;
        s.dailyProfitCap = MarketConfig.dailyProfitCap(profile.tradeRep);
        s.maxLots = MarketConfig.maxLots(profile.tradeRep);

        for (HarborSample h : data.harbors) {
            if (!h.dim.equals(player.level().dimension())) continue;
            boolean mine = h.ownerId != null && h.ownerId.equals(player.getUUID());
            s.harbors.add(new HarborView(h.id, h.name, h.pos.getX(), h.pos.getY(), h.pos.getZ(), mine));
        }
        s.routes.addAll(PriceOracle.suggest(player.serverLevel(), data, profile.tradeRep));
        for (TradeContract c : profile.contracts) {
            if (!c.claimed) s.contracts.add(c);
        }
        for (Map.Entry<String, Integer> e : ledger.stocks().entrySet()) {
            s.stocks.add(new StockLine(e.getKey(), CommodityIds.displayName(e.getKey()), e.getValue()));
        }

        for (CommodityIds.StockDef def : CommodityIds.allRoutable()) {
            if (!MarketConfig.tickerUnlocked(def.id(), profile.tradeRep)) continue;
            MarketSeries series = data.series(def.id());
            if (series.count == 0 && series.lastPrice <= 0) {
                series.push(def.basePrice());
            }
            s.tickers.add(new MarketSeries.TickerView(
                    def.id(), def.displayZh(), series.lastPrice, series.changeFromPrev(),
                    series.openInterestLong, series.openInterestShort, series.orderedCloses()));
        }

        for (VirtualPosition p : profile.positions) {
            MarketSeries series = data.series(p.itemId);
            int mark = series.lastPrice > 0 ? series.lastPrice : p.entryPrice;
            s.positions.add(new PositionView(
                    p.id, p.itemId, CommodityIds.displayName(p.itemId), p.isLong, p.lots,
                    p.entryPrice, mark, p.unrealized(mark), p.marginPaid));
        }
        return s;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(taovOk);
        buf.writeVarInt(chequePoints);
        buf.writeVarInt(pendingShipYard);
        buf.writeVarInt(tradeRep);
        buf.writeVarInt(maxContracts);
        buf.writeVarInt(weekDeliveries);
        buf.writeVarInt(weekScout);
        buf.writeVarInt(weekKinds);
        buf.writeBoolean(weekRewardClaimed);
        buf.writeVarInt(dayNetProfit);
        buf.writeVarInt(dailyProfitCap);
        buf.writeVarInt(maxLots);
        buf.writeVarInt(harbors.size());
        for (HarborView h : harbors) h.write(buf);
        buf.writeVarInt(routes.size());
        for (RouteSuggestion r : routes) r.write(buf);
        buf.writeVarInt(contracts.size());
        for (TradeContract c : contracts) c.write(buf);
        buf.writeVarInt(stocks.size());
        for (StockLine l : stocks) l.write(buf);
        buf.writeVarInt(tickers.size());
        for (MarketSeries.TickerView t : tickers) {
            buf.writeUtf(t.itemId(), 128);
            buf.writeUtf(t.name(), 64);
            buf.writeVarInt(t.price());
            buf.writeVarInt(t.change());
            buf.writeVarInt(t.oiLong());
            buf.writeVarInt(t.oiShort());
            buf.writeVarInt(t.history().length);
            for (int v : t.history()) buf.writeVarInt(v);
        }
        buf.writeVarInt(positions.size());
        for (PositionView p : positions) p.write(buf);
    }

    public static EconomySnapshot read(FriendlyByteBuf buf) {
        EconomySnapshot s = new EconomySnapshot();
        s.taovOk = buf.readBoolean();
        s.chequePoints = buf.readVarInt();
        s.pendingShipYard = buf.readVarInt();
        s.tradeRep = buf.readVarInt();
        s.maxContracts = buf.readVarInt();
        s.weekDeliveries = buf.readVarInt();
        s.weekScout = buf.readVarInt();
        s.weekKinds = buf.readVarInt();
        s.weekRewardClaimed = buf.readBoolean();
        s.dayNetProfit = buf.readVarInt();
        s.dailyProfitCap = buf.readVarInt();
        s.maxLots = buf.readVarInt();
        int hn = buf.readVarInt();
        for (int i = 0; i < hn; i++) s.harbors.add(HarborView.read(buf));
        int rn = buf.readVarInt();
        for (int i = 0; i < rn; i++) s.routes.add(RouteSuggestion.read(buf));
        int cn = buf.readVarInt();
        for (int i = 0; i < cn; i++) s.contracts.add(TradeContract.read(buf));
        int sn = buf.readVarInt();
        for (int i = 0; i < sn; i++) s.stocks.add(StockLine.read(buf));
        int tn = buf.readVarInt();
        for (int i = 0; i < tn; i++) {
            String id = buf.readUtf(128);
            String name = buf.readUtf(64);
            int price = buf.readVarInt();
            int ch = buf.readVarInt();
            int ol = buf.readVarInt();
            int os = buf.readVarInt();
            int n = buf.readVarInt();
            int[] hist = new int[n];
            for (int j = 0; j < n; j++) hist[j] = buf.readVarInt();
            s.tickers.add(new MarketSeries.TickerView(id, name, price, ch, ol, os, hist));
        }
        int pn = buf.readVarInt();
        for (int i = 0; i < pn; i++) s.positions.add(PositionView.read(buf));
        return s;
    }
}
