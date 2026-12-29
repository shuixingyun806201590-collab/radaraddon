package com.yourname.radaraddon.factory.client;

import com.yourname.radaraddon.campaign.client.OperationScreen;
import com.yourname.radaraddon.client.screen.CompanyHallScreen;
import com.yourname.radaraddon.factory.FactoryNetwork;
import net.minecraft.client.Minecraft;

public final class FactoryClient {
    private FactoryClient() {}
    public static void receive(FactoryNetwork.Reply r) {
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null || r.data()==null) return;
        switch(r.kind()) {
            case RADIO -> RadioDepotLayer.receive(r);
            case SCOPE -> WrenchOverlay.update(r.data());
            case STOCK -> {
                if(mc.screen instanceof CompanyHallScreen hall) hall.applyFactory(r.pos(),r.data(),r.message());
            }
            case MAP -> {
                if(mc.screen instanceof OperationScreen ops) ops.updateSupply(r.pos(),r.data());
            }
            case FOB,PORT -> {
                if(r.open()) {
                    if(mc.screen==null && !r.data().isEmpty()) mc.setScreen(r.kind()==FactoryNetwork.Kind.FOB
                            ?new FobTerminalScreen(r):new DispatchTerminalScreen(r));
                } else if(mc.screen instanceof FobTerminalScreen cop) cop.update(r);
                else if(mc.screen instanceof TerminalScreen screen) screen.update(r);
            }
            default -> {}
        }
    }
}
