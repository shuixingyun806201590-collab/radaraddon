package com.yourname.radaraddon.client;

import com.yourname.radaraddon.network.RadioNetChannel;
import com.yourname.radaraddon.network.RadioStockRequest;
import com.yourname.radaraddon.network.RadioStockSnapshot;
import com.yourname.radaraddon.radionet.AirSupportCatalog;
import com.yourname.radaraddon.radionet.MiluStrikeCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import java.lang.ref.WeakReference;

/** Client-thread only. The map and wheel share a poll even if open in the same tick. */
public final class RadioStockView {
    private static WeakReference<LocalPlayer> actor = new WeakReference<>(null);
    private static int session, sent, received;
    private static RadioStockSnapshot stock;
    private static int revision;

    private RadioStockView() {}

    public static void tick() {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        int now = p.tickCount;
        if (p != actor.get()) {
            actor = new WeakReference<>(p);
            session++;
            sent = now - 20;
            stock = null;
            revision++;
        }
        if (stock != null && now - received > 60) {
            stock = null;
            revision++;
        }
        if (now - sent >= 20) {
            sent = now;
            RadioNetChannel.sendToServer(new RadioStockRequest(session));
        }
    }

    public static void receive(RadioStockSnapshot next) {
        var p = Minecraft.getInstance().player;
        if (p == null || p != actor.get() || next.session() != session) return;
        received = p.tickCount;
        if (!next.equals(stock)) {
            stock = next;
            revision++;
        }
    }

    public static int revision() { return revision; }

    private static String count(int n) { return n < 0 ? "–" : String.valueOf(n); }

    public static String aircraft(int index) {
        String blueprint = AirSupportCatalog.BLUEPRINTS.get(index);
        return count(stock == null ? -1 : stock.available(blueprint));
    }

    public static String infantry() { return count(stock == null ? -1 : stock.infantry()); }
    public static String lift() { return count(stock == null ? -1 : stock.ch53()); }
    public static String armor() { return count(stock == null ? -1 : stock.n90m()); }
    public static String transport() { return count(stock == null ? -1 : stock.il76()); }

    public static String armorLabel() {
        return "空投 N90M ×" + armor() + " · IL-76 ×" + transport();
    }

    public static String flightLabel(int i) {
        return "余 " + aircraft(i) + "  " + AirSupportCatalog.LABELS.get(i);
    }

    public static String summary() {
        if (stock == null) return "基地库存待同步";
        return "可用  步兵 " + infantry() + "班  对地 " + stock.attack() + "  制空 " + stock.fighter()
                + "  武直 " + stock.rseji() + "  CH-53 " + lift() + "  N90M " + armor() + "  IL-76 " + transport();
    }

    public static String quote() {
        var a = stock == null ? null : MiluStrikeCatalog.byId(stock.ammo());
        return a == null ? "支援" : a.zh + " " + MiluStrikeCatalog.costPerVolley(a) + "券/轮";
    }
}
