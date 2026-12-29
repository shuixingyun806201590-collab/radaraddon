package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.ClientDisconnectGuard;
import com.yourname.radaraddon.client.RadioNetClient;
import com.yourname.radaraddon.client.worldmap.RadioCopChrome;
import com.yourname.radaraddon.client.worldmap.RadioCopHandoff;
import com.yourname.radaraddon.client.worldmap.RadioNatoMenu;
import com.yourname.radaraddon.client.worldmap.RadioNatoSymbology;
import com.yourname.radaraddon.client.worldmap.RadioNetMarksOverlay;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.client.worldmap.RadioTerrain;
import com.yourname.radaraddon.client.worldmap.WorldMapEngine;
import com.yourname.radaraddon.client.worldmap.WorldMapShips;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.client.MiluHoldClient;
import com.yourname.radaraddon.client.RadioStockView;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RadioNetActionPacket;
import com.yourname.radaraddon.radionet.RadioCallSnap;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.radionet.RadioNetPhrases;
import com.yourname.radaraddon.radionet.RadioStationSnap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * 战术电台 COP：两行顶栏 + GPS 北约兵牌 + NET + INBOX 回读。禁止内部 record。
 */
public class TacticalRadioScreen extends Screen {

    private static final int DRAG_CLICK = 10;
    private static final int INBOX_H = 90;
    private static final int NET_H = 14;

    private final BlockPos radio;
    private final Screen parent;
    private int operationPoll;
    private final com.yourname.radaraddon.client.worldmap.RadioCommandMap command;
    @Override public void tick() {
        command.tick();
        RadioStockView.tick();
        if(operationPoll++%20==0) com.yourname.radaraddon.campaign.client.OperationView.poll();
    }
    private final WorldMapView mapView = new WorldMapView();
    private boolean mapCentered;
    private boolean mapDragging;
    private int mapDragPx;
    private int inboxScroll;
    private int netScroll;

    private IffXpdrPanel iff;
    private RadioCallsignPanel cs;
    private final RadioTerrain terrain=new RadioTerrain();
    private int mapX, mapY, mapW, mapH;
    private int netX, netY, netW, netH;
    private int sideX, sideY, sideW, sideH;

    private int selectedMarkCode = -1;
    private BlockPos selectedStation = BlockPos.ZERO;
    private int selectedCallId = -1;
    private RadioMarkSnap detailMark;
    private RadioStationSnap detailStation;

    public TacticalRadioScreen(BlockPos radio) {
        this(radio, null);
    }

    public TacticalRadioScreen(BlockPos radio, Screen parent) {
        super(Component.translatable("block.radaraddon.tactical_radio"));
        this.radio = radio == null ? BlockPos.ZERO : radio.immutable();
        this.parent = parent;
        command=new com.yourname.radaraddon.client.worldmap.RadioCommandMap(mapView,this.radio,net.minecraft.client.Minecraft.getInstance().level,
            pitch->net.minecraft.client.Minecraft.getInstance().getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK,pitch)));
        if(this.radio.equals(BlockPos.ZERO) && RadioNetClient.self==null)command.openCabinMap();
    }

    public void applySync() {
        if (iff != null && RadioNetClient.self != null) {
            iff.syncFrom(RadioNetClient.self.iff);
        }
        if (cs != null && RadioNetClient.self != null) {
            cs.syncFrom(RadioNetClient.self.callsign);
        }
    }

    @Override
    protected void init() {
        WorldMapEngine.INSTANCE.mapOpen = true;
        mapX = 8;
        mapY = RadioCopChrome.HEADER_H;
        if(!command.enabled())command.toggle();
        mapW=width-16;
        mapH=Math.max(160,height-mapY-14);
        int panel=Math.max(208,Math.min(240,mapW*28/100));
        netW=sideW=panel;
        netX=sideX=width-8-panel;
        command.layout(mapX,mapY,mapW,mapH,netX,panel);
        netY=mapY+85;
        netH=Math.max(30,Math.min(112,mapH-199));
        sideY=netY+netH+3;
        sideH=height-14-sideY;
        iff = new IffXpdrPanel().create(this.font, this::commitIff);
        iff.layout(netX+6,mapY+19);
        addRenderableWidget(iff.box);
        addRenderableWidget(iff.setBtn);
        addRenderableWidget(iff.clrBtn);

        cs = new RadioCallsignPanel().create(this.font, this::commitCallsign);
        cs.layout(netX+6,mapY+38);
        addRenderableWidget(cs.box);
        addRenderableWidget(cs.setBtn);
        addRenderableWidget(cs.clrBtn);
        applySync();
        if (!mapCentered && minecraft != null && minecraft.player != null) {
            Vec3 p = minecraft.player.position();
            mapView.center(p.x, p.z);
            mapView.pxPerBlock = 0.8;
            mapCentered = true;
        }
    }

    private void commitIff() {
        if (iff == null) return;
        RadarAddonNetwork.sendToServer(RadioNetActionPacket.setIff(radio, iff.parseCode()));
    }

    private void commitCallsign() {
        String v = cs == null ? "" : cs.value();
        RadarAddonNetwork.sendToServer(RadioNetActionPacket.setCallsign(radio, v));
    }

    @Override
    public void removed() {
        terrain.close();
        command.closeSurvey();command.flushTap();
        WorldMapEngine.INSTANCE.mapOpen = false;
        super.removed();
    }

    @Override
    public void onClose() {
        WorldMapEngine.INSTANCE.mapOpen = false;
        RadioCopHandoff.close();
        if (minecraft != null && parent != null) {
            minecraft.setScreen(parent);
            return;
        }
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if(key==256 && command.network()){closeNet();return true;}
        if (key == 257 || key == 335) {
            if (iff != null && iff.box != null && iff.box.isFocused()) {
                commitIff();
                return true;
            }
            if (cs != null && cs.box != null && cs.box.isFocused()) {
                commitCallsign();
                return true;
            }
        }
        if(!iff.box.isFocused() && !cs.box.isFocused() && command.key(key)){
            if(command.network())closeNet();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (ClientDisconnectGuard.closeIfSessionGone()) return;
        boolean network=command.network();
        g.fill(0,0,width,height,0xff081210);
        iff.box.visible=iff.setBtn.visible=iff.clrBtn.visible=network;
        cs.box.visible=cs.setBtn.visible=cs.clrBtn.visible=network;

        WorldMapEngine.INSTANCE.mapOpen = true;
        g.enableScissor(mapX, mapY, mapX + mapW, mapY + mapH);
        WorldMapShips.beginQuiet();
        try {
            terrain.mode(command.tactical(),command.grid());
            WorldMapApi.paint(g,mapX,mapY,mapW,mapH,mapView,mouseX,mouseY,null,terrain);
        } finally {
            WorldMapShips.endQuiet();
        }
        if (minecraft != null && minecraft.player != null) {
            Vec3 p = minecraft.player.position();
            {
                int[] own=RadioNetMarksOverlay.ownshipScreen(mapView,mapX,mapY,mapW,mapH,minecraft);
                if(own!=null)command.ownship(
                    g,own[0],own[1],RadioNetMarksOverlay.ownshipYaw(minecraft));
            }
        }
        drawLayers(g,mouseX,mouseY,partialTick);
    }

    private void field(GuiGraphics g,String label,net.minecraft.client.gui.components.EditBox box,
                       net.minecraft.client.gui.components.Button set,net.minecraft.client.gui.components.Button clear,
                       int count,int mx,int my){
        int x=box.getX(),y=box.getY();
        g.drawString(font,label,netX+8,y+2,0xffa4b9b0,false);
        String value=box.getValue();
        int stride=(box.getWidth()+2)/count;
        for(int i=0;i<count;i++){
            int at=x+i*stride;
            boolean caret=box.isFocused() && Math.min(count-1,box.getCursorPosition())==i;
            g.fill(at,y,at+stride-2,y+12,caret?0xff193c2b:0xff10231b);
            g.fill(at,y+11,at+stride-2,y+12,caret?0xff79f49f:0xff30453d);
            String digit=i<value.length()?value.substring(i,i+1):"–";
            g.drawString(font,digit,at+(stride-2-font.width(digit))/2,y+2,i<value.length()?0xffdfebe4:0xff688176,false);
        }
        fieldKey(g,set,"设置",mx,my);fieldKey(g,clear,"清除",mx,my);
    }
    private void fieldKey(GuiGraphics g,net.minecraft.client.gui.components.Button button,String label,int mx,int my){
        int x=button.getX(),y=button.getY();
        boolean hot=button.isMouseOver(mx,my);
        g.fill(x,y,x+24,y+12,hot?0xff193c2b:0xff10231b);
        g.renderOutline(x,y,24,12,hot?0xff79f49f:0xff30453d);
        g.drawString(font,label,x+(24-font.width(label))/2,y+2,hot?0xffffc968:0xffdfebe4,false);
    }

    private void drawStationHeader(GuiGraphics g) {


        g.fill(netX,mapY,netX+netW,height-14,0xff091310);
        g.renderOutline(netX,mapY,netW,height-mapY-14,0xff30453d);
        g.drawString(font,"通信  /  电台网",netX+7,mapY+5,0xff79f49f,false);
        g.drawString(font,"×",netX+netW-14,mapY+5,0xffa4b9b0,false);
        g.drawString(font,"标记 "+RadioNetClient.ownMarkCount()+"/3  ·  15 分钟",netX+netW-116,mapY+5,0xffa4b9b0,false);
        int top=mapY+58;
        g.fill(netX+5,top,netX+netW-5,top+21,0xff193c2b);
        String flight=command.flight();
        boolean active=command.surveyActive();
        g.drawString(font,active?"停止侦察":"航线侦察",netX+10,top+6,0xff79f49f,false);
        g.drawString(font,font.plainSubstrByWidth(flight.isEmpty()?"起点 → 终点  ·  9 区块宽":flight,netW-66),netX+58,top+6,0xffdfebe4,false);


    }

    private void drawLayers(GuiGraphics g,int mouseX,int mouseY,float partialTick) {

        new com.yourname.radaraddon.campaign.client.OperationView(mapView,mapX,mapY,mapW,mapH).tactical(g);
        RadioNetMarksOverlay.draw(g, this.font, mapX, mapY, mapW, mapH, mapView,
                selectedMarkCode, selectedStation, mouseX, mouseY);
        command.overlay(g,font,mouseX,mouseY);
        g.disableScissor();
        WorldMapApi.restoreGuiAfterBlit();
        command.draw(g,font,mouseX,mouseY);
        if(command.network()){
            drawStationHeader(g);
            drawNet(g,mouseX,mouseY);drawInbox(g,mouseX,mouseY);
        }
        super.render(g, mouseX, mouseY, partialTick);
        if(command.network()){
            field(g,"IFF",iff.box,iff.setBtn,iff.clrBtn,4,mouseX,mouseY);
            field(g,"CS",cs.box,cs.setBtn,cs.clrBtn,RadioCallsignPanel.CELLS,mouseX,mouseY);
        }
        if (RadioCopHandoff.isOpen()) {
            RadioCopHandoff.draw(g, this.font, mouseX, mouseY);
            return;
        }
        if(command.network()){
            String hint=MiluHoldClient.holding()?RadioStockView.quote()+" 待命  ·  右击选点开始打击":
                    MiluHoldClient.hot()?RadioStockView.quote()+" 来袭  "+MiluHoldClient.inboundSecondsLeft()+" 秒":
                    "右击地图  放置兵牌     中键  平移     Esc  收起通信";
            String stock=RadioStockView.summary();
            if(font.width(hint)+font.width(stock)+32<=width)hint+="     "+stock;
            else if(!MiluHoldClient.holding()&&!MiluHoldClient.hot()&&mouseY>=height-16)hint=stock;
            g.drawString(font,font.plainSubstrByWidth(hint,width-16),8,height-12,0xffa4b9b0,false);
        }else command.footer(g,font,width,height-12);
    }
    private void closeNet(){setFocused(null);mapDragging=false;command.showNetwork(false);}

    private void drawNet(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font,"同网电台",netX+6,netY,0xff79f49f,false);
        if(minecraft.player!=null && (detailMark!=null || detailStation!=null)){
            double wx=detailMark!=null?detailMark.x:detailStation.wx,wz=detailMark!=null?detailMark.z:detailStation.wz;
            var origin=minecraft.player.position();
            String name = detailMark == null ? com.yourname.radaraddon.client.worldmap.RadioNatoSymbology.displayLabel(detailStation.callsign)
                    : detailMark.code > 0 ? "#" + detailMark.code : "";
            String text=name+"  "+RadioCopChrome.distM(origin,wx,wz)+" m  "+Math.round(RadioCopChrome.brgDeg(origin,wx,wz))+"°";
            g.drawString(font,font.plainSubstrByWidth(text,netW-62),netX+54,netY,0xffdfebe4,false);
        }
        int y = netY + 10;
        if (RadioNetClient.iff() <= 0) {
            g.drawString(this.font, "IFF=0 不显示他台", netX + 6, y, 0xffa4b9b0, false);
            return;
        }
        Vec3 origin = minecraft != null && minecraft.player != null ? minecraft.player.position() : Vec3.ZERO;
        int max = Math.max(1, (netH - 16) / NET_H);
        int n = 0;
        for (RadioStationSnap s : RadioNetClient.stations) {
            if (RadioNetClient.self != null && s.pos.equals(RadioNetClient.self.pos)) continue;
            n++;
        }
        int start = Math.max(0, Math.min(netScroll, Math.max(0, n - max)));
        netScroll = start;
        int shown = 0;
        int idx = 0;
        for (RadioStationSnap s : RadioNetClient.stations) {
            if (RadioNetClient.self != null && s.pos.equals(RadioNetClient.self.pos)) continue;
            if (idx++ < start) continue;
            if (shown >= max) break;
            int ly = y + shown * NET_H;
            boolean hi = s.pos.equals(selectedStation);
            boolean inboxHit = selectedCallId > 0 && callFrom(s.pos);
            int col = hi ? 0xffffc968
                    : (inboxHit ? 0xff79f49f : 0xffdfebe4);
            int dist = RadioCopChrome.distM(origin, s.wx, s.wz);
            double brg = RadioCopChrome.brgDeg(origin, s.wx, s.wz);
            String line = RadioCopChrome.netLine(s.callsign, s.slugOrId(), dist, brg);
            if (this.font.width(line) > netW - 12) {
                line = this.font.plainSubstrByWidth(line, netW - 16) + "…";
            }
            g.drawString(this.font, line, netX + 6, ly, col, false);
            shown++;
        }
        if (n == 0) {
            g.drawString(this.font, "同网无其他电台", netX + 6, y, 0xffa4b9b0, false);
        }
    }

    private boolean callFrom(BlockPos pos) {
        for (RadioCallSnap c : RadioNetClient.calls) {
            if (c.id == selectedCallId && pos.equals(c.fromRadio)) return true;
        }
        return false;
    }

    private void drawInbox(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font,"通信记录",sideX+6,sideY,0xff79f49f,false);
        int y = sideY + 10;
        g.drawString(this.font, "标记 " + RadioNetClient.marks.size() + " / 呼叫 " + RadioNetClient.calls.size(),
                sideX + 6, y, 0xffa4b9b0, false);
        y += 12;
        int max = Math.max(1, (sideH - 24) / INBOX_H);
        int start = Math.max(0, Math.min(inboxScroll, Math.max(0, RadioNetClient.calls.size() - max)));
        inboxScroll = start;
        for (int i = 0; i < max; i++) {
            int idx = RadioNetClient.calls.size() - 1 - (start + i);
            if (idx < 0) break;
            RadioCallSnap c = RadioNetClient.calls.get(idx);
            int ly = y + i * INBOX_H;
            boolean sel = c.id == selectedCallId;
            int col = c.status == RadioCallSnap.ACKED || c.closed() ? 0xffa4b9b0 : 0xffffc968;
            int rail = switch (c.mission) {
                case RadioCallSnap.AIR -> RadioNatoSymbology.COL_FRIEND;
                case RadioCallSnap.SPOT -> 0xffffc968;
                default -> RadioNatoSymbology.COL_HOSTILE;
            };
            g.fill(sideX + 4, ly, sideX + sideW - 4, ly + INBOX_H - 2, sel ? 0x88122018 : 0x66000000);
            g.fill(sideX + 4, ly, sideX + 7, ly + INBOX_H - 2, rail);
            g.drawString(this.font, c.statusLabel() + "  " + c.missionLabel(), sideX + 10, ly + 2, col, false);
            g.drawString(this.font, c.fromName + " / " + (c.fromCallsign.isEmpty() ? "?" : c.fromCallsign)
                            + " → " + (c.toCallsign.isEmpty() ? "?" : c.toCallsign),
                    sideX + 10, ly + 12, 0xffdfebe4, false);
            g.drawString(this.font, "GRID " + (c.markCodes.isEmpty() ? "--" : c.markCodes),
                    sideX + 10, ly + 22, 0xFFFF8080, false);
            String tgt = RadioNetPhrases.formatGroup(c.phrases, RadioNetPhrases.G_TGT);
            String eng = RadioNetPhrases.formatGroup(c.phrases, RadioNetPhrases.G_ENGAGE);
            String ctl = RadioNetPhrases.formatGroup(c.phrases, RadioNetPhrases.G_CTRL);
            String l9 = RadioNetPhrases.formatGroup(c.phrases, RadioNetPhrases.G_L9);
            drawInboxLine(g, sideX + 10, ly + 32, tgt.isEmpty() ? "—" : tgt, 0xffa4b9b0);
            String row5 = joinSkip(eng, ctl, l9, c.remark);
            drawInboxLine(g, sideX + 10, ly + 42, row5.isEmpty() ? "—" : row5, 0xffa4b9b0);
            if (!c.mto.isEmpty()) {
                drawInboxLine(g, sideX + 10, ly + 52, c.mto, 0xff79f49f);
            }
            if (sel) {
                drawChip(g, sideX + 10, ly + 64, "回读");
                drawChip(g, sideX + 44, ly + 64, "MTO");
                drawChip(g, sideX + 78, ly + 64, "WILCO");
                drawChip(g, sideX + 120, ly + 64, "ROGER");
                drawChip(g, sideX + 10, ly + 76, "UNABLE");
                drawChip(g, sideX + 60, ly + 76, "SAY AGAIN");
                String close = closeChip(c);
                if (close != null) drawChip(g, sideX + 122, ly + 76, close);
            }
        }
        if (RadioNetClient.calls.isEmpty()) {
            g.drawString(this.font, "无来报", sideX + 6, y + 8, 0xffa4b9b0, false);
        }
    }

    private void drawInboxLine(GuiGraphics g, int x, int y, String line, int col) {
        if (this.font.width(line) > sideW - 16) {
            line = this.font.plainSubstrByWidth(line, sideW - 20) + "…";
        }
        g.drawString(this.font, line, x, y, col, false);
    }

    private static String joinSkip(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.isBlank()) continue;
            if (b.length() > 0) b.append(" · ");
            b.append(p);
        }
        return b.toString();
    }

    private void drawChip(GuiGraphics g, int x, int y, String t) {
        int tw = this.font.width(t);
        g.fill(x - 2, y - 1, x + tw + 2, y + 9, 0xCC122018);
        g.drawString(this.font, t, x, y, 0xff79f49f, false);
    }

    private boolean clickChip(double mx, double my, int x, int y, String t) {
        int tw = this.font.width(t);
        return mx >= x - 2 && mx <= x + tw + 2 && my >= y - 1 && my <= y + 9;
    }

    /** D7：收件站看到"完成"，发起人看到"撤销"；已结束的不显示。服务端另行校验权限。 */
    private String closeChip(RadioCallSnap c) {
        if (c == null || c.closed() || c.joint != null) return null;
        if (radio.equals(c.toRadio)) return "完成";
        return isMine(c) ? "撤销" : null;
    }

    private static boolean isMine(RadioCallSnap c) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        return mc.player != null && c != null && mc.player.getUUID().equals(c.from);
    }

    private void jumpTo(double wx, double wz) {
        mapView.center(wx, wz);
    }

    private void selectCall(RadioCallSnap c) {
        if (c == null) return;
        selectedCallId = c.id;
        RadioMarkSnap m = RadioNetClient.firstMarkOfCodes(c.markCodes);
        if (m != null) {
            selectedMarkCode = m.code;
            detailMark = m;
            detailStation = null;
            jumpTo(m.x, m.z);
        }
        selectedStation = c.fromRadio == null ? BlockPos.ZERO : c.fromRadio;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (ClientDisconnectGuard.closeIfSessionGone()) return true;
        if (RadioCopHandoff.isOpen() && RadioCopHandoff.click(mouseX, mouseY, button)) return true;
        if(button==0 && (command.switchHit(mouseX,mouseY) || command.network() && mouseX>=netX+netW-21 && mouseY>=mapY && mouseY<mapY+18)){
            if(command.network())closeNet();else command.showNetwork(true);
            return true;
        }
        if(command.network() && mouseY<mapY)closeNet();
        if(command.network() && mouseX>=netX){
            if(button==0 && iff.clickDigits(this,mouseX,mouseY))return true;
            if(button==0 && cs.clickCells(this,mouseX,mouseY))return true;
            if(button==0 && mouseY>=mapY+58 && mouseY<mapY+79){setFocused(null);command.surveyButton();return true;}
            if(button==0 && mouseY>=sideY)return clickInbox(mouseX,mouseY);
            if(button==0 && mouseY>=netY)return clickNet(mouseX,mouseY);
            return super.mouseClicked(mouseX,mouseY,button);
        }
        if(button==1 && command.radioPoint(mouseX,mouseY)){
            RadioMarkSnap m = RadioNetMarksOverlay.hitMark(mouseX, mouseY, mapX, mapY, mapW, mapH, mapView);
            if (m != null) {
                selectedMarkCode = m.code;
                detailMark = m;
                detailStation = null;
                RadioNatoMenu.openMark((int) mouseX, (int) mouseY, m, radio);
                return true;
            }
            Vec3 hit = mapView.screenToWorld(mouseX, mouseY, mapX, mapY, mapW, mapH);
            RadioNatoMenu.openPlace((int) mouseX, (int) mouseY, hit, radio);
            return true;
        }
        if(command.network() && mouseY>=mapY && mouseX>=mapX+24 && button==0){
            setFocused(null);mapDragging=true;mapDragPx=0;return true;
        }
        if(command.press(mouseX,mouseY,button))return true;
        return super.mouseClicked(mouseX,mouseY,button);
    }

    private boolean clickNet(double mouseX, double mouseY) {
        int y = netY + 10;
        int max = Math.max(1, (netH - 16) / NET_H);
        int shown = 0;
        int idx = 0;
        for (RadioStationSnap s : RadioNetClient.stations) {
            if (RadioNetClient.self != null && s.pos.equals(RadioNetClient.self.pos)) continue;
            if (idx++ < netScroll) continue;
            if (shown >= max) break;
            int ly = y + shown * NET_H;
            if (mouseY >= ly && mouseY <= ly + NET_H) {
                selectedStation = s.pos;
                detailStation = s;
                detailMark = null;
                selectedMarkCode = -1;
                jumpTo(s.wx, s.wz);
                return true;
            }
            shown++;
        }
        return true;
    }

    private boolean clickInbox(double mouseX, double mouseY) {
        int y = sideY + 22;
        int max = Math.max(1, (sideH - 24) / INBOX_H);
        for (int i = 0; i < max; i++) {
            int idx = RadioNetClient.calls.size() - 1 - (inboxScroll + i);
            if (idx < 0) break;
            RadioCallSnap c = RadioNetClient.calls.get(idx);
            int ly = y + i * INBOX_H;
            if (mouseY < ly || mouseY > ly + INBOX_H - 2) continue;
            if (c.id == selectedCallId) {
                if (clickChip(mouseX, mouseY, sideX + 10, ly + 64, "回读")) {
                    RadarAddonNetwork.sendToServer(RadioNetActionPacket.readback(radio, c.id));
                    return true;
                }
                if (clickChip(mouseX, mouseY, sideX + 44, ly + 64, "MTO")) {
                    RadarAddonNetwork.sendToServer(RadioNetActionPacket.mto(radio, c.id));
                    return true;
                }
                if (clickChip(mouseX, mouseY, sideX + 78, ly + 64, "WILCO")) {
                    RadarAddonNetwork.sendToServer(RadioNetActionPacket.ack(radio, c.id, "wilco"));
                    return true;
                }
                if (clickChip(mouseX, mouseY, sideX + 120, ly + 64, "ROGER")) {
                    RadarAddonNetwork.sendToServer(RadioNetActionPacket.ack(radio, c.id, "roger"));
                    return true;
                }
                if (clickChip(mouseX, mouseY, sideX + 10, ly + 76, "UNABLE")) {
                    RadarAddonNetwork.sendToServer(RadioNetActionPacket.ack(radio, c.id, "unable"));
                    return true;
                }
                if (clickChip(mouseX, mouseY, sideX + 60, ly + 76, "SAY AGAIN")) {
                    RadarAddonNetwork.sendToServer(RadioNetActionPacket.ack(radio, c.id, "say"));
                    return true;
                }
                String close = closeChip(c);
                if (close != null && clickChip(mouseX, mouseY, sideX + 122, ly + 76, close)) {
                    com.yourname.radaraddon.network.RadioNetChannel.sendToServer("完成".equals(close)
                            ? com.yourname.radaraddon.network.RadioNetOpPacket.complete(radio, c.id)
                            : com.yourname.radaraddon.network.RadioNetOpPacket.cancel(radio, c.id));
                    return true;
                }
            }
            selectCall(c);
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if(command.enabled() && command.drag(dx,dy))return true;
        if (mapDragging) {
            mapView.panPixels(dx, dy);
            mapDragPx += (int) Math.abs(dx) + (int) Math.abs(dy);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if(command.enabled() && command.release(mouseX,mouseY,button))return true;
        if (mapDragging && mapDragPx < DRAG_CLICK
                && mouseX >= mapX && mouseX <= mapX + mapW && mouseY >= mapY && mouseY <= mapY + mapH) {
            RadioMarkSnap m = RadioNetMarksOverlay.hitMark(mouseX, mouseY, mapX, mapY, mapW, mapH, mapView);
            RadioStationSnap s = RadioNetMarksOverlay.hitStation(mouseX, mouseY, mapX, mapY, mapW, mapH, mapView);
            if (m != null) {
                selectedMarkCode = m.code;
                detailMark = m;
                detailStation = null;
            } else if (s != null) {
                selectedStation = s.pos;
                detailStation = s;
                detailMark = null;
                selectedMarkCode = -1;
            }
        }
        mapDragging = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if(RadioNatoMenu.scroll(mouseX,mouseY,delta))return true;
        if(!command.network() || mouseX<netX)return command.scroll(mouseX,mouseY,delta);
        if(cs.scroll(mouseX,mouseY,delta))return true;
        if (mouseX >= netX && mouseY >= netY && mouseY <= netY + netH) {
            netScroll = (int) Math.max(0, netScroll - delta);
            return true;
        }
        if (mouseX >= sideX) {
            inboxScroll = (int) Math.max(0, inboxScroll - delta);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }
}
