package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.client.worldmap.RadioNatoSymbology;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RadioNetActionPacket;
import com.yourname.radaraddon.network.MiluStrikeFirePacket;
import com.yourname.radaraddon.network.MiluStrikePacket;
import com.yourname.radaraddon.network.RadioNetChannel;
import com.yourname.radaraddon.network.RadioNetOpPacket;
import com.yourname.radaraddon.radionet.AirSupportCatalog;
import com.yourname.radaraddon.radionet.AirSupportWheel;
import com.yourname.radaraddon.radionet.MiluStrikeAmmo;
import com.yourname.radaraddon.radionet.MiluStrikeCatalog;
import com.yourname.radaraddon.radionet.RadioCallSnap;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import com.yourname.radaraddon.radionet.RadioNatoCatalog;
import com.yourname.radaraddon.radionet.RadioNatoType;
import com.yourname.radaraddon.radionet.RadioNetPhrase;
import com.yourname.radaraddon.radionet.RadioNetPhrases;
import com.yourname.radaraddon.radionet.RadioNetSavedData;
import com.yourname.radaraddon.radionet.RadioStationSnap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 对讲机（radaraddon:firesupportcallermortar）的 commo rose（用户 11-05 重置："卡卡的，参考战争附言 / 丝瓜的 T 键"）：
 * 轻点右键 = 准星处快速标敌（2 km 射线，满 3 个先替换我最旧的）；长按右键 {@link RadioRoseModel#TAP_TICKS} tick 开轮盘，
 * 光标逐帧直接跟鼠标（{@link #captureMouse}，经 EoMouseInput 链，视角不动）；松开右键执行光标下的标记 / 修改 / 回执，
 * 回到中心松开 = 取消；左键进入子菜单或执行（付费的场外支援 / 队友机与发送呼叫只认左键）。"我的标记…"可改敌友、改类型、
 * 移到准星处、删除。规则在 {@link RadioRoseModel}。禁止 grabMouse/releaseMouse。禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class RadioWheelOverlay {

    private static final int HOLD_TICKS = RadioRoseModel.TAP_TICKS;
    private static final int USE_MAX = 72000;
    private static final int ENTER_MS = RadioRoseModel.ENTER_MS;

    private static boolean open;
    private static int layer;
    private static int hover = -1;
    private static BlockPos target = BlockPos.ZERO;
    private static int mission;
    private static final List<String> phraseIds = new ArrayList<>();
    private static int resumeLayer;
    private static int phrasePage;
    private static final List<String> labels = new ArrayList<>();
    private static final List<Integer> kinds = new ArrayList<>();

    private static final int KIND_NOP = 0;
    private static final int KIND_MARK = 1;
    private static final int KIND_CLEAR = 2;
    private static final int KIND_CALL = 3;
    private static final int KIND_ACK = 4;
    private static final int KIND_CLOSE = 5;
    private static final int KIND_BACK = 6;
    private static final int KIND_STATION = 7;
    private static final int KIND_MILU = 8;
    private static final int KIND_FIRE = 9;
    private static final int KIND_AIR = 10;
    private static final int KIND_SPOT = 11;
    private static final int KIND_PHRASE = 12;
    private static final int KIND_PAGE = 13;
    private static final int KIND_REMARK = 14;
    private static final int KIND_SEND = 15;
    private static final int KIND_NATO_AFF = 16;
    private static final int KIND_NATO_CAT = 17;
    private static final int KIND_NATO_FN = 18;
    private static final int KIND_NATO_NOW = 19;
    private static final int KIND_MILU_KIND = 20;
    private static final int KIND_MILU_AMMO = 21;
    private static final int KIND_MILU_VOLLEY = 22;
    private static final int KIND_MILU_SCATTER = 24;
    private static final int KIND_MILU_GRIEF = 23;
    private static final int KIND_MILU_CANCEL = 25;
    /** PL-014 R6：场外支援种类里的队友机（召唤 / 打击本网标记 / 解散），走 radionet 既有 op 3/4/5。 */
    private static final int KIND_LIFT_MENU=46,KIND_LIFT=47,LAYER_LIFT=20;
    private static final int KIND_WING = 26;
    private static final int KIND_WING_TYPE = 27;
    private static final int KIND_WING_STRIKE = 28;
    private static final int KIND_WING_MARK = 29;
    private static final int KIND_WING_DISMISS = 30;
    private static final int KIND_ARMOR_DROP = 39;
    private static final int KIND_REGION=40, KIND_ORDER=41, KIND_POINT=42, KIND_EXIT=43,
        KIND_JOIN_REGION=44, KIND_NEXT_REGION=45, KIND_SMOKE=60, KIND_SIGNAL=61, KIND_SQUAD=62, LAYER_REGION=19;
    private static int smokeIndex;
    private static String smokeKey="";
    private static java.util.List<String> smokeGroups(){
        var groups=new java.util.ArrayList<String>();
        for(var tag:region.members()){
            var row=(net.minecraft.nbt.CompoundTag)tag;
            if(row.getBoolean("available") && row.getString("key").startsWith("F") && row.getInt("type")==1)
                groups.add(row.getString("key"));
        }
        groups.sort(String::compareTo);return groups;
    }
    private static RegionLink region;
    private static final List<BlockPos> regionPoints=new java.util.ArrayList<>();
    private static final List<String> regionNames=new java.util.ArrayList<>();
    private static int regionPoint,regionOption;
    private static boolean confirmExit;
    private static net.minecraft.nbt.CompoundTag joinOption;
    private static String regionStatus="";

    private static void startRegion(Minecraft mc,BlockPos radio) {
        region=new RegionLink(com.yourname.radaraddon.network.RegionRequest.HAND,radio);
        smokeKey="";smokeIndex=regionPoint=regionOption=0;confirmExit=false;
        regionPoints.clear();regionNames.clear();
        Vec3 aim=aimNow(mc);
        if(aim!=null){regionPoints.add(BlockPos.containing(aim));regionNames.add("准星");}
        for(RadioMarkSnap m:RadioNetClient.marks)if(m.iff>0 && m.iff==RadioNetClient.iff()) {
            regionPoints.add(BlockPos.containing(m.x,m.y,m.z));
            regionNames.add("标记 "+m.code);
        }
        resumeLayer=LAYER_REGION;
    }

    private static void regionSlices() {
        regionStatus=region.status();
        if(region.mayOrder()) {
            if(!regionPoints.isEmpty())for(String name:RegionLink.PRESETS)add(name,KIND_ORDER);
            else add("准星无落点",KIND_NOP);
            if(regionPoints.size()>1)add("切换落点",KIND_POINT);
            var squads=smokeGroups();
            if(!squads.isEmpty()){
                smokeKey=squads.get(Math.floorMod(smokeIndex,squads.size()));
                if(squads.size()>1)add("换班 "+smokeKey,KIND_SQUAD);
                add("投掷烟幕 "+smokeKey,KIND_SMOKE);
                if(!regionPoints.isEmpty())add("标记橙烟",KIND_SIGNAL);
            }
        }
        if(region.active())add(region.leader()?(confirmExit?"确认取消":"取消任务"):"退出编组",KIND_EXIT);
        else if(!region.options().isEmpty()) {
            joinOption=region.options().getCompound(regionOption%region.options().size());
            add("加入 "+joinOption.getString("name"),KIND_JOIN_REGION);
            if(region.options().size()>1)add("下一队",KIND_NEXT_REGION);
        }
        add("返回",KIND_BACK);
    }
    private static final int KIND_AIRDROP = 38;
    /** 轮盘重置（11-05）：一步快标、我的标记、修改。 */
    private static final int KIND_QUICK = 31;
    private static final int KIND_MINE = 32;
    private static final int KIND_MINE_PICK = 33;
    private static final int KIND_EDIT_AFF = 34;
    private static final int KIND_EDIT_TYPE = 35;
    private static final int KIND_EDIT_MOVE = 36;
    private static final int KIND_EDIT_DEL = 37;

    private static final int LAYER_MILU_KIND = 10;
    private static final int LAYER_MILU_AMMO = 11;
    private static final int LAYER_MILU_VOLLEY = 12;
    private static final int LAYER_MILU_SCATTER = 13;
    private static final int LAYER_MILU_GRIEF = 14;
    private static final int LAYER_WING = 15;
    private static final int LAYER_WING_MARK = 16;
    private static final int LAYER_MINE = 17;
    private static final int LAYER_EDIT = 18;

    private static byte miluKind;
    private static byte miluAmmo;
    private static byte miluVolleys = 1;
    private static byte miluScatter = MiluStrikeCatalog.SCATTER_MED;
    private static int miluAmmoPage;
    private static int wingMarkPage;
    private static int stockRevision;
    /** 正在修改的我的标记代号；patching = 兵牌大类 / 类型层是在改它而不是新标。 */
    private static int editCode;
    private static boolean patching;
    /** 开轮盘时准星（冻结视线）2 km 射线的落点；null = 看天。 */
    private static Vec3 aimHold;

    private static final List<BlockPos> stationPos = new ArrayList<>();
    private static final List<String> phrasePick = new ArrayList<>();
    private static final List<Byte> natoBytes = new ArrayList<>();

    private static float holdYaw;
    private static float holdPitch;
    private static double stickX;
    private static double stickY;
    private static Vec3 pickHold;
    private static boolean dcArmed;
    private static long enterAt;
    private static long lastClickMs;
    private static boolean consumeHold;

    private RadioWheelOverlay() {}

    private static boolean isWalkie(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && stack.is(MianbaosModernwarfareModItems.FIRESUPPORTCALLERMORTAR.get());
    }

    @SubscribeEvent
    public static void onUseTick(LivingEntityUseItemEvent.Tick event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || event.getEntity() != mc.player) return;
        if (!isWalkie(event.getItem())) return;
        int used = USE_MAX - event.getDuration();
        if (used >= HOLD_TICKS && !open) {
            if (consumeHold) return;
            open = true;
            layer = resumeLayer;
            armFreeze(mc);
            RadioStockView.tick();
            aimHold = aimFar(mc);
            rebuild();
            beginEnter();
        }
    }

    @SubscribeEvent
    public static void onUseStop(LivingEntityUseItemEvent.Stop event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || event.getEntity() != mc.player) return;
        if (isWalkie(event.getItem())) {
            if (open) {
                // 松开右键 = 执行光标下的标记 / 修改 / 回执；中心死区 = 取消；付费项与发送仍要左键
                pickHover(mc);
                if (hover >= 0 && hover < kinds.size() && releaseExecutes(kinds.get(hover))) activate(mc);
            } else if (!consumeHold && RadioRoseModel.isTap(USE_MAX - event.getDuration())) {
                placeAt(mc, RadioMarkSnap.AFF_HOSTILE, RadioMarkSnap.FN_UNKNOWN); // 轻点 = 快速标敌，之后在"我的标记"里改
            }
        }
        closeWheel();
        consumeHold = false;
    }

    /** 轮盘开着时吃掉鼠标转动（EoMouseInput 链最前）：视角不动，光标逐帧跟鼠标，不再"转了再拉回"。 */
    public static boolean captureMouse(double dYawDeg, double dPitchDeg) {
        if (!open) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) return true;
        double cap = Math.min(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight()) * RadioRoseModel.CURSOR_CAP;
        double[] c = RadioRoseModel.cursor(stickX, stickY, dYawDeg, dPitchDeg, cap);
        stickX = c[0];
        stickY = c[1];
        return true;
    }

    /** 松开右键就执行的项：标记、改敌友、移动、回执。付费 / 删除 / 清除 / 发送 / 进子菜单都不在内。 */
    private static boolean releaseExecutes(int kind) {
        return kind == KIND_SMOKE || kind == KIND_SIGNAL || kind == KIND_ORDER || kind == KIND_QUICK || kind == KIND_NATO_FN || kind == KIND_NATO_NOW || kind == KIND_ACK
                || kind == KIND_EDIT_AFF || kind == KIND_EDIT_MOVE;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMouse(InputEvent.MouseButton.Pre event) {
        if (!open) return;
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return;
        event.setCanceled(true);
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        if (now - lastClickMs < 80L) return;
        lastClickMs = now;
        pickHover(mc);
        if (hover < 0) return;
        activate(mc);
        if (mc.getSoundManager() != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.15f));
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!open) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            closeWheel();
            return;
        }
        RadioStockView.tick();
        if (layer == LAYER_WING && stockRevision != RadioStockView.revision()) rebuild();
        if(layer==LAYER_REGION && region!=null) {
            region.tick();
            if(!regionStatus.equals(region.status()) && (hover<0 || kinds.size()==1))rebuild();
        }
        driveFreeze(mc);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        if (!open) return;
        pinLook(Minecraft.getInstance());
        event.setYaw(holdYaw);
        event.setPitch(holdPitch);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (!open || event.phase != TickEvent.Phase.START) return;
        pinLook(Minecraft.getInstance());
    }

    @SubscribeEvent
    public static void onHud(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (!open) {
            String hold = MiluHoldClient.hudLine();
            if (hold != null) {
                GuiGraphics g = event.getGuiGraphics();
                Font font = mc.font;
                int w = mc.getWindow().getGuiScaledWidth();
                int h = mc.getWindow().getGuiScaledHeight();
                int tw = font.width(hold);
                g.drawString(font, hold, (w - tw) / 2, h - 28, 0xFFE8C14A, false);
            }
            return;
        }
        if (!isWalkie(mc.player.getUseItem()) && !isWalkie(mc.player.getMainHandItem())) {
            closeWheel();
            return;
        }
        driveFreeze(mc);
        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        int cx = w / 2;
        int cy = h / 2;
        hover = hoverIndex(w, h);
        if (labels.isEmpty()) rebuild();
        float t = enterT();
        float s = 0.86f + 0.14f * t;
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(s, s, 1f);
        g.pose().translate(-cx, -cy, 0);
        drawStickWheel(g, font, cx, cy, w, h, t);
        String head = hover >= 0 && hover < labels.size() ? labels.get(hover) : layerTitle();
        String hint;
        if (hover < 0 || hover >= kinds.size()) {
            hint = aimHold == null ? "准星无落点 · 回中心松开取消"
                    : "准星 " + Math.round(mc.player.getEyePosition().distanceTo(aimHold)) + "m · 回中心松开取消";
        } else {
            int k = kinds.get(hover);
            if (k == KIND_BACK) hint = "左键返回";
            else if (releaseExecutes(k)) hint = "松开右键执行";
            else if (isLeafKind(k) || k == KIND_SEND) hint = "左键执行";
            else hint = "左键进入";
        }
        if(layer==LAYER_REGION && region!=null) {
            if(hover<0) {
                head=region.status();
                if(regionPoints.isEmpty())hint="准星无落点";
                else {
                    BlockPos p=regionPoints.get(regionPoint);
                    hint=regionNames.get(regionPoint)+"  "+p.getX()+", "+p.getZ();
                }
            } else if(kinds.get(hover)==KIND_ORDER)hint="松开右键 · "+regionNames.get(regionPoint);
            else if(kinds.get(hover)!=KIND_BACK)hint="左键选择";
        }
        int tw = font.width(head);
        int boxW = Math.max(Math.max(tw, font.width(hint)), font.width("松开右键关闭")) + 16;
        g.fill(cx - boxW / 2, cy - 16, cx + boxW / 2, cy + 18, withAlpha(0xAA000000, t));
        g.drawCenteredString(font, head, cx, cy - 12, withAlpha(hover >= 0 ? 0xFFFFFFFF : 0xFFC8C8C8, t));
        g.drawCenteredString(font, hint, cx, cy + 2, withAlpha(hover >= 0 ? 0xFFFFFFFF : 0xFF888888, t));
        g.pose().popPose();
        int foot = cy + wheelOuter(w, h) + 8;
        if(layer==LAYER_REGION && region!=null) {
            g.drawCenteredString(font,region.status()+"   /   左键切换 · 松开下令",cx,Math.min(h-14,foot),withAlpha(0xffdddddd,t));
            return;
        }
        g.drawCenteredString(font, "轻点右键 = 快速标敌 · 长按选择 · 松开执行", cx, foot, withAlpha(0xFF888888, t));
        foot += 12;
        if (RadioNetClient.iff() <= 0) {
            g.drawCenteredString(font, "先打开电台/火控设置 IFF", cx, foot, withAlpha(0xFFC0C0C0, t));
            foot += 12;
        }
        if (!phraseIds.isEmpty() && layer == 3) {
            g.drawCenteredString(font, RadioNetPhrases.format(String.join(",", phraseIds)),
                    cx, foot, withAlpha(0xFFB0B0B0, t));
            foot += 12;
        }
        if (dcArmed) {
            g.drawCenteredString(font, "再选发送确认 DANGER CLOSE", cx, foot, withAlpha(0xFFFFFFFF, t));
            foot += 12;
        }
        boolean wingHover = hover >= 0 && hover < kinds.size() && kinds.get(hover) == KIND_WING;
        if (layer == LAYER_WING || layer == LAYER_WING_MARK || wingHover) {
            g.drawCenteredString(font, layer == LAYER_WING_MARK
                            ? "选本网标记：对地机下一轮进场打，制空 / 直升机飞过去交战"
                            : "调用基地库存 · CH-53 准星选落点，看天在附近降落",
                    cx, foot, withAlpha(0xFFB0B0B0, t));
            foot += 12;
        } else if (layer >= LAYER_MILU_KIND && layer <= LAYER_MILU_GRIEF) {
            boolean selected = hover >= 0 && hover < kinds.size() && kinds.get(hover) == KIND_MILU_AMMO;
            MiluStrikeAmmo a = MiluStrikeCatalog.byId(selected ? natoByteAt(hover) : miluAmmo);
            String quote = layer == LAYER_MILU_KIND || a == null || layer == LAYER_MILU_AMMO && !selected
                    ? "按轮扣券 · 选择弹种查看单价"
                    : a.zh + (a.laser ? " · 激光" : "") + " · 每轮 " + MiluStrikeCatalog.costPerVolley(a)
                    + "券 · 后续轮开火再扣";
            g.drawCenteredString(font, quote,
                    cx, foot, withAlpha(0xFFB0B0B0, t));
            foot += 12;
            if (layer == LAYER_MILU_SCATTER) {
                g.drawCenteredString(font, "圈内纯随机 · 激光照射会收束",
                        cx, foot, withAlpha(0xFFB0B0B0, t));
            }
        }
    }

    private static int wheelOuter(int w, int h) {
        return (int) (Math.min(w, h) * 0.40);
    }

    private static int wheelInner(int w, int h) {
        return (int) (Math.min(w, h) * 0.18);
    }

    private static void drawStickWheel(GuiGraphics g, Font font, int cx, int cy, int w, int h, float fade) {
        int n = Math.max(1, labels.size());
        float outer = wheelOuter(w, h);
        float inner = wheelInner(w, h);
        RadioWheelChrome.annulus(g, cx, cy, inner, outer, withAlpha(0x66000000, fade));
        if (hover >= 0 && hover < n) {
            double a0 = -Math.PI / 2 + hover * (Math.PI * 2 / n);
            double a1 = a0 + Math.PI * 2 / n;
            RadioWheelChrome.wedge(g, cx, cy, inner, outer, a0, a1, withAlpha(0x99FFFFFF, fade));
            RadioWheelChrome.spoke(g, cx, cy, inner, outer, a0, withAlpha(0xCCFFFFFF, fade));
            RadioWheelChrome.spoke(g, cx, cy, inner, outer, a1, withAlpha(0xCCFFFFFF, fade));
        }
        RadioWheelChrome.ring(g, cx, cy, outer, 1.4f, withAlpha(0x88FFFFFF, fade));
        RadioWheelChrome.ring(g, cx, cy, inner, 1.4f, withAlpha(0x66FFFFFF, fade));
        for (int i = 0; i < n; i++) {
            double a0 = -Math.PI / 2 + i * (Math.PI * 2 / n);
            boolean hi = i == hover;
            RadioWheelChrome.spoke(g, cx, cy, inner, outer, a0, withAlpha(hi ? 0xAAFFFFFF : 0x44FFFFFF, fade));
        }
        GuiShaderSafeMesh.restoreAfterGuiMesh();
        g.flush();
        float iconR = (inner + outer) * 0.5f;
        for (int i = 0; i < n; i++) {
            double ang = -Math.PI / 2 + (i + 0.5) * (Math.PI * 2 / n);
            int lx = cx + (int) (Math.cos(ang) * iconR);
            int ly = cy + (int) (Math.sin(ang) * iconR);
            int kind = kinds.size() > i ? kinds.get(i) : KIND_NOP;
            boolean hi = i == hover;
            drawSliceIcon(g, font, lx, ly, kind, natoByteAt(i));
            drawSliceFace(g, font, lx, ly, kind, labels.get(i), hi, fade);
        }
        int px = cx + (int) Math.round(stickX);
        int py = cy + (int) Math.round(stickY);
        g.fill(px - 3, py - 3, px + 4, py + 4, withAlpha(0xCCFFFFFF, fade));
        g.fill(px - 1, py - 1, px + 2, py + 2, withAlpha(0xFF000000, fade));
    }

    private static void drawSliceFace(GuiGraphics g, Font font, int lx, int ly, int kind, String label, boolean hi, float fade) {
        int ink = hi ? 0xFFFFFFFF : 0xFFB8B8B8;
        // The center still shows the full action. Keep both inventory figures in the narrow sector.
        if (kind == KIND_ARMOR_DROP && font.width(label) > 86) {
            String armor = RadioStockView.armor(), lift = RadioStockView.transport();
            label = "N90M×" + armor + " IL76×" + lift;
            if (font.width(label) > 86) label = "坦" + armor + " 机" + lift;
        }
        String shortL = clipLabel(font, label, 86);
        int tw = font.width(shortL);
        g.fill(lx - tw / 2 - 4, ly - 1, lx + tw / 2 + 4, ly + 11, withAlpha(hi ? 0xCC000000 : 0x66000000, fade));
        if (hi) {
            g.fill(lx - tw / 2 - 4, ly - 1, lx + tw / 2 + 4, ly, withAlpha(0xFFFFFFFF, fade));
            g.fill(lx - tw / 2 - 4, ly + 10, lx + tw / 2 + 4, ly + 11, withAlpha(0xFFFFFFFF, fade));
        }
        g.drawCenteredString(font, shortL, lx, ly, withAlpha(ink, fade));
    }

    /** 兵牌项画一个北约符号（敌友形状 + 类型），在文字上方。 */
    private static void drawSliceIcon(GuiGraphics g, Font font, int lx, int ly, int kind, byte b) {
        byte aff, fn;
        switch (kind) {
            case KIND_REGION -> { aff=RadioMarkSnap.AFF_FRIEND; fn=RadioMarkSnap.FN_C2; }
            case KIND_QUICK -> { aff = RadioMarkSnap.AFF_HOSTILE; fn = b; }
            case KIND_NATO_AFF -> { aff = b; fn = RadioNatoPick.fn; }
            case KIND_NATO_FN -> { aff = iconAff(); fn = b; }
            case KIND_EDIT_AFF -> {
                RadioMarkSnap m = RadioNetClient.markByCode(editCode);
                aff = b;
                fn = m == null ? RadioMarkSnap.FN_UNKNOWN : m.function;
            }
            case KIND_MINE_PICK -> {
                RadioMarkSnap m = RadioNetClient.markByCode(b & 0xFF);
                if (m == null) return;
                aff = m.affiliation;
                fn = m.function;
            }
            default -> { return; }
        }
        RadioNatoSymbology.drawSymbol(g, font, lx, ly - 9, aff, fn, "", null, 5);
    }

    /** 类型层的图标颜色：改类型时用那个标记的敌友，否则用当前选的。 */
    private static byte iconAff() {
        if (patching) {
            RadioMarkSnap m = RadioNetClient.markByCode(editCode);
            if (m != null) return m.affiliation;
        }
        return RadioNatoPick.aff;
    }

    private static String clipLabel(Font font, String label, int max) {
        if (label == null) return "";
        if (font.width(label) <= max) return label;
        String s = label;
        while (s.length() > 1 && font.width(s + "…") > max) {
            s = s.substring(0, s.length() - 1);
        }
        return s + "…";
    }

    private static void pinLook(Minecraft mc) {
        if (mc.player == null) return;
        mc.player.setYRot(holdYaw);
        mc.player.setXRot(holdPitch);
        mc.player.yRotO = holdYaw;
        mc.player.xRotO = holdPitch;
        mc.player.yHeadRot = holdYaw;
        mc.player.yHeadRotO = holdYaw;
        mc.player.yBodyRot = holdYaw;
        mc.player.yBodyRotO = holdYaw;
    }

    private static void armFreeze(Minecraft mc) {
        if (mc.player == null) return;
        stickX = 0;
        stickY = 0;
        holdYaw = mc.player.getYRot();
        holdPitch = mc.player.getXRot();
        pickHold = pickLook(mc.player);
        // 不调用 releaseMouse：VS 船上松 GLFW 会把镜头甩到船坞坐标。
    }

    private static void driveFreeze(Minecraft mc) {
        if (mc.player == null) return;
        float yaw = mc.player.getYRot();
        float pitch = mc.player.getXRot();
        float dyaw = yaw - holdYaw;
        float dpitch = pitch - holdPitch;
        pinLook(mc);
        // 后备：鼠标已被 captureMouse 吃掉时视角不变、这里为 0；没吃到（别的模组改了 MouseHandler）才按转角推光标
        if (dyaw == 0f && dpitch == 0f) return;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        double[] c = RadioRoseModel.cursor(stickX, stickY, dyaw, dpitch, Math.min(sw, sh) * RadioRoseModel.CURSOR_CAP);
        stickX = c[0];
        stickY = c[1];
    }

    private static void closeWheel() {
        open = false;
        patching = false;
        aimHold = null;
        region=null;joinOption=null;regionPoints.clear();regionNames.clear();
        resumeLayer = 0;
        layer = 0;
        hover = -1;
        // 从未松过 GLFW 鼠标，不要 grabMouse。
    }

    private static void beginEnter() {
        enterAt = Util.getMillis();
    }

    private static float enterT() {
        if (enterAt <= 0L) return 1f;
        float t = Mth.clamp((Util.getMillis() - enterAt) / (float) ENTER_MS, 0f, 1f);
        return 1f - (1f - t) * (1f - t);
    }

    private static int withAlpha(int argb, float fade) {
        int a = (argb >>> 24) & 255;
        int na = Mth.clamp((int) (a * Mth.clamp(fade, 0f, 1f)), 0, 255);
        return (na << 24) | (argb & 0x00FFFFFF);
    }

    private static boolean isLeafKind(int kind) {
        return kind==KIND_LIFT || kind == KIND_CLEAR || kind == KIND_ACK || kind == KIND_CLOSE
                || kind == KIND_NATO_FN || kind == KIND_NATO_NOW || kind == KIND_REMARK
                || kind == KIND_NOP || kind == KIND_MILU_GRIEF || kind == KIND_MILU_CANCEL
                || kind == KIND_WING_TYPE || kind == KIND_WING_MARK || kind == KIND_WING_DISMISS || kind == KIND_AIRDROP || kind == KIND_ARMOR_DROP
                || kind == KIND_QUICK || kind == KIND_EDIT_AFF || kind == KIND_EDIT_MOVE || kind == KIND_EDIT_DEL;
    }

    private static String layerTitle() {
        if (layer == 3) {
            List<String> gs = RadioNetPhrases.groupsFor(mission);
            if (!gs.isEmpty()) {
                String g = gs.get(Math.floorMod(phrasePage, gs.size()));
                return "备注 / " + RadioNetPhrases.groupTitle(g);
            }
        }
        if (patching && (layer == 5 || layer == 6)) return "标记 " + String.format("%02d", editCode) + " · 改类型";
        return switch (layer) {
            case 0 -> "电台网 · 标记";
            case LAYER_MINE -> "我的标记（每人 " + RadioNetSavedData.MAX_MARKS_PER_PLAYER + " 个）";
            case LAYER_EDIT -> "标记 " + String.format("%02d", editCode) + " · 修改";
            case 1 -> "选择呼叫对象";
            case 2 -> "选择支援打击";
            case 3 -> "备注 / 预制语";
            case 4 -> "兵牌归属";
            case 5 -> "兵牌大类";
            case 6 -> "兵牌类型 / " + RadioNatoCatalog.catZh(RadioNatoPick.cat);
            case LAYER_MILU_KIND -> "场外支援种类";
            case LAYER_MILU_AMMO -> "弹种 / " + MiluStrikeCatalog.kindZh(miluKind);
            case LAYER_MILU_VOLLEY -> "轮数（每轮单独扣券）";
            case LAYER_MILU_SCATTER -> "弹幕散布";
            case LAYER_MILU_GRIEF -> "是否破坏方块";
            case LAYER_LIFT -> "CH-53 · 降落";
            case LAYER_WING -> "航空支援 · 基地可用库存";
            case LAYER_WING_MARK -> "队友机打击 · 选标记";
            default -> "电台网";
        };
    }

    private static void rebuild() {
        labels.clear();
        kinds.clear();
        stationPos.clear();
        phrasePick.clear();
        natoBytes.clear();
        if (layer == 0) {
            addNato("标敌（快速）", KIND_QUICK, RadioMarkSnap.FN_UNKNOWN);
            addNato("敌步兵", KIND_QUICK, RadioMarkSnap.FN_INF);
            addNato("敌装甲", KIND_QUICK, RadioMarkSnap.FN_ARMOR);
            addNato("敌防空", KIND_QUICK, RadioMarkSnap.FN_AD);
            addNato("敌空中", KIND_QUICK, RadioMarkSnap.FN_AIR);
            add("更多兵牌…", KIND_MARK);
            add("我的标记…", KIND_MINE);
            add("呼叫支援…", KIND_CALL);
            add("回复已收到", KIND_ACK);
            add("区域指挥", KIND_REGION);
        } else if(layer==LAYER_REGION && region!=null) {
            regionSlices();
        } else if (layer == LAYER_MINE) {
            Player me = Minecraft.getInstance().player;
            double px = me == null ? 0 : me.getX(), pz = me == null ? 0 : me.getZ();
            boolean any = false;
            for (RadioMarkSnap m : RadioRoseModel.mine(RadioNetClient.marks, me == null ? null : me.getUUID(), RadioNetClient.iff())) {
                addNato(RadioRoseModel.label(m, affZh(m.affiliation), fnZh(m.function), px, pz), KIND_MINE_PICK, (byte) m.code);
                any = true;
            }
            if (any) add("清除我的全部标记", KIND_CLEAR);
            else add("还没有我的标记（轻点右键快速标敌）", KIND_NOP);
            add("返回", KIND_BACK);
        } else if (layer == LAYER_EDIT) {
            addNato("改为敌军", KIND_EDIT_AFF, RadioMarkSnap.AFF_HOSTILE);
            addNato("改为友军", KIND_EDIT_AFF, RadioMarkSnap.AFF_FRIEND);
            addNato("改为中立", KIND_EDIT_AFF, RadioMarkSnap.AFF_NEUTRAL);
            addNato("改为未知", KIND_EDIT_AFF, RadioMarkSnap.AFF_UNKNOWN);
            add("改类型…", KIND_EDIT_TYPE);
            add("移到准星处", KIND_EDIT_MOVE);
            add("删除", KIND_EDIT_DEL);
            add("返回", KIND_BACK);
        } else if (layer == 1) {
            BlockPos self = RadioNetClient.radio;
            for (RadioStationSnap s : RadioNetClient.stations) {
                if (s.pos.equals(self)) continue;
                add(s.label(), KIND_STATION);
                stationPos.add(s.pos);
            }
            if (MiluHoldClient.holding()) {
                add("取消场外支援", KIND_MILU_CANCEL);
            }
            add("场外支援", KIND_MILU);
            add("返回", KIND_BACK);
        } else if (layer == 2) {
            add("火力支援", KIND_FIRE);
            add("空中支援", KIND_AIR);
            add("发现敌方", KIND_SPOT);
            add("返回", KIND_BACK);
        } else if (layer == 4) {
            addNato("敌军", KIND_NATO_AFF, RadioMarkSnap.AFF_HOSTILE);
            addNato("友军", KIND_NATO_AFF, RadioMarkSnap.AFF_FRIEND);
            addNato("中立", KIND_NATO_AFF, RadioMarkSnap.AFF_NEUTRAL);
            addNato("未知", KIND_NATO_AFF, RadioMarkSnap.AFF_UNKNOWN);
            add("立即钉：" + RadioNatoPick.label(), KIND_NATO_NOW);
            add("返回", KIND_BACK);
        } else if (layer == 5) {
            byte[] cats = RadioNatoCatalog.cats();
            int page = Math.max(0, RadioNatoPick.catPage);
            int per = 6;
            int start = Math.floorMod(page, Math.max(1, (cats.length + per - 1) / per)) * per;
            for (int i = start; i < Math.min(cats.length, start + per); i++) {
                addNato(RadioNatoCatalog.catZh(cats[i]), KIND_NATO_CAT, cats[i]);
            }
            add("下一组", KIND_PAGE);
            add("返回", KIND_BACK);
        } else if (layer == 6) {
            List<RadioNatoType> types = RadioNatoCatalog.ofCat(RadioNatoPick.cat);
            int per = 6;
            int pages = Math.max(1, (types.size() + per - 1) / per);
            int start = Math.floorMod(RadioNatoPick.fnPage, pages) * per;
            for (int i = start; i < Math.min(types.size(), start + per); i++) {
                RadioNatoType t = types.get(i);
                addNato(t.zh, KIND_NATO_FN, t.fn);
            }
            add("下一组", KIND_PAGE);
            add("返回", KIND_BACK);
        } else if (layer == LAYER_MILU_KIND) {
            addNato(MiluStrikeCatalog.kindZh(MiluStrikeCatalog.KIND_MORTAR) + " 5发/轮", KIND_MILU_KIND, MiluStrikeCatalog.KIND_MORTAR);
            addNato(MiluStrikeCatalog.kindZh(MiluStrikeCatalog.KIND_CANNON) + " 5发/轮", KIND_MILU_KIND, MiluStrikeCatalog.KIND_CANNON);
            addNato(MiluStrikeCatalog.kindZh(MiluStrikeCatalog.KIND_ROCKET) + " 5发/轮", KIND_MILU_KIND, MiluStrikeCatalog.KIND_ROCKET);
            addNato(MiluStrikeCatalog.kindZh(MiluStrikeCatalog.KIND_MISSILE) + " 1发/轮", KIND_MILU_KIND, MiluStrikeCatalog.KIND_MISSILE);
            addNato(MiluStrikeCatalog.kindZh(MiluStrikeCatalog.KIND_BOMB) + " 1发/轮", KIND_MILU_KIND, MiluStrikeCatalog.KIND_BOMB);
            add("队友机与空投", KIND_WING);
            add("返回", KIND_BACK);
        } else if (layer == LAYER_WING) {
            stockRevision = RadioStockView.revision();
            for (int i = 0; i < AirSupportCatalog.LABELS.size(); i++)
                addNato(RadioStockView.flightLabel(i), KIND_WING_TYPE, (byte) i);
            add("队友机打击…", KIND_WING_STRIKE);
            add("CH-53 降落…",KIND_LIFT_MENU);
            add("解散我的队友机", KIND_WING_DISMISS);
            add("空投步兵 余" + RadioStockView.infantry() + "班", KIND_AIRDROP);
            add(RadioStockView.armorLabel(), KIND_ARMOR_DROP);
            add("返回", KIND_BACK);
        } else if(layer==LAYER_LIFT){
            addNato("在我附近降落",KIND_LIFT,(byte)0);
            addNato("准星处降落",KIND_LIFT,(byte)1);
            addNato("交还区域指挥",KIND_LIFT,(byte)4);
            add("返回",KIND_BACK);
        } else if (layer == LAYER_WING_MARK) {
            Player me = Minecraft.getInstance().player;
            double px = me == null ? 0 : me.getX(), pz = me == null ? 0 : me.getZ();
            List<RadioMarkSnap> ordered = AirSupportWheel.order(RadioNetClient.marks, RadioNetClient.iff(), px, pz);
            for (RadioMarkSnap m : AirSupportWheel.page(ordered, wingMarkPage)) {
                addNato(AirSupportWheel.label(m, px, pz), KIND_WING_MARK, (byte) m.code);
            }
            if (ordered.isEmpty()) add("没有本网标记（先「标记准星」）", KIND_NOP);
            if (ordered.size() > AirSupportWheel.MARKS_PER_PAGE) add("下一组", KIND_PAGE);
            add("返回", KIND_BACK);
        } else if (layer == LAYER_MILU_AMMO) {
            List<MiluStrikeAmmo> ammos = MiluStrikeCatalog.ofKind(miluKind);
            int per = MiluStrikeCatalog.AMMO_PER_PAGE;
            int pages = Math.max(1, (ammos.size() + per - 1) / per);
            int start = Math.floorMod(miluAmmoPage, pages) * per;
            for (int i = start; i < Math.min(ammos.size(), start + per); i++) {
                MiluStrikeAmmo a = ammos.get(i);
                addNato(a.zh + " " + MiluStrikeCatalog.costPerVolley(a) + "券", KIND_MILU_AMMO, a.id);
            }
            if (ammos.size() > per) add("下一组", KIND_PAGE);
            add("返回", KIND_BACK);
        } else if (layer == LAYER_MILU_VOLLEY) {
            MiluStrikeAmmo a = MiluStrikeCatalog.byId(miluAmmo);
            int unit = MiluStrikeCatalog.costPerVolley(a);
            int rounds = MiluStrikeCatalog.roundsPerVolley(miluKind);
            for (byte n = 1; n <= MiluStrikeCatalog.MAX_VOLLEYS; n++) {
                addNato(n + "轮 " + (n * rounds) + "发 " + (n * unit) + "券", KIND_MILU_VOLLEY, n);
            }
            add("返回", KIND_BACK);
        } else if (layer == LAYER_MILU_SCATTER) {
            addNato(MiluStrikeCatalog.scatterZh(MiluStrikeCatalog.SCATTER_NONE), KIND_MILU_SCATTER, MiluStrikeCatalog.SCATTER_NONE);
            addNato(MiluStrikeCatalog.scatterZh(MiluStrikeCatalog.SCATTER_SMALL), KIND_MILU_SCATTER, MiluStrikeCatalog.SCATTER_SMALL);
            addNato(MiluStrikeCatalog.scatterZh(MiluStrikeCatalog.SCATTER_MED), KIND_MILU_SCATTER, MiluStrikeCatalog.SCATTER_MED);
            addNato(MiluStrikeCatalog.scatterZh(MiluStrikeCatalog.SCATTER_LARGE), KIND_MILU_SCATTER, MiluStrikeCatalog.SCATTER_LARGE);
            addNato(MiluStrikeCatalog.scatterZh(MiluStrikeCatalog.SCATTER_HUGE), KIND_MILU_SCATTER, MiluStrikeCatalog.SCATTER_HUGE);
            add("返回", KIND_BACK);
        } else if (layer == LAYER_MILU_GRIEF) {
            addNato("破坏方块", KIND_MILU_GRIEF, (byte) 1);
            addNato("不破坏方块", KIND_MILU_GRIEF, (byte) 0);
            add("返回", KIND_BACK);
        } else {
            List<String> gs = RadioNetPhrases.groupsFor(mission);
            if (gs.isEmpty()) gs = List.of(RadioNetPhrases.G_TGT);
            String group = gs.get(Math.floorMod(phrasePage, gs.size()));
            for (RadioNetPhrase p : RadioNetPhrases.byGroup(group)) {
                String mark = phraseIds.contains(p.id) ? "● " : "";
                add(mark + p.zh, KIND_PHRASE);
                phrasePick.add(p.id);
            }
            add("下一组", KIND_PAGE);
            add("自由备注", KIND_REMARK);
            add(dcArmed ? "确认发送 DC" : "发送", KIND_SEND);
            add("返回", KIND_BACK);
        }
    }

    private static String affZh(byte aff) {
        return switch (aff) {
            case RadioMarkSnap.AFF_FRIEND -> "友";
            case RadioMarkSnap.AFF_NEUTRAL -> "中立";
            case RadioMarkSnap.AFF_UNKNOWN -> "未知";
            default -> "敌";
        };
    }

    private static String fnZh(byte fn) {
        RadioNatoType ty = RadioNatoCatalog.byFn(fn);
        return ty == null ? "" : ty.zh;
    }

    private static void addNato(String label, int kind, byte value) {
        add(label, kind);
        natoBytes.add(value);
    }

    private static void add(String label, int kind) {
        labels.add(label);
        kinds.add(kind);
    }

    private static int hoverIndex(int w, int h) {
        return RadioRoseModel.sector(stickX, stickY, labels.size(), wheelInner(w, h));
    }

    private static void pickHover(Minecraft mc) {
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        hover = hoverIndex(w, h);
    }

    private static void activate(Minecraft mc) {
        if (hover < 0 || hover >= kinds.size()) {
            return;
        }
        int kind = kinds.get(hover);
        Player player = mc.player;
        BlockPos radio = RadioNetClient.radio;
        switch (kind) {
            case KIND_REGION -> startRegion(mc,radio);
            case KIND_POINT -> {regionPoint=(regionPoint+1)%regionPoints.size();confirmExit=false;}
            case KIND_NEXT_REGION -> regionOption++;
            case KIND_SQUAD -> smokeIndex++;
            case KIND_SIGNAL,KIND_SMOKE -> {
                if(region.mayOrder() && !smokeKey.isEmpty() && (kind==KIND_SMOKE||!regionPoints.isEmpty()))
                    region.send(kind==KIND_SMOKE?"smoke":"signal",kind==KIND_SMOKE?null:regionPoints.get(regionPoint),smokeKey);
                closeWheel();consumeHold=true;return;
            }
            case KIND_ORDER -> {
                if(region.mayOrder() && hover<RegionLink.ORDERS.length && !regionPoints.isEmpty())
                    region.send(RegionLink.ORDERS[hover],regionPoints.get(regionPoint),"");
                closeWheel(); consumeHold=true; return;
            }
            case KIND_JOIN_REGION -> {
                region.join(joinOption);closeWheel();consumeHold=true;return;
            }
            case KIND_EXIT -> {
                if(region.leader() && !confirmExit)confirmExit=true;
                else {
                    region.send(region.leader()?"cancel":"leave",null,"");
                    closeWheel();consumeHold=true;return;
                }
            }
            case KIND_MARK -> {
                resumeLayer = 4;
            }
            case KIND_CLEAR -> {
                RadarAddonNetwork.sendToServer(RadioNetActionPacket.clear(radio));
                resumeLayer = 0;
            }
            case KIND_CALL -> {
                if (RadioNetClient.iff() <= 0) {
                    if (player != null) player.displayClientMessage(
                            net.minecraft.network.chat.Component.literal("§e先打开电台/火控设置 IFF"), true);
                    resumeLayer = 0;
                } else {
                    resumeLayer = 1;
                }
            }
            case KIND_ACK -> {
                RadarAddonNetwork.sendToServer(RadioNetActionPacket.ack(radio));
                resumeLayer = 0;
            }
            case KIND_CLOSE -> {
                resumeLayer = 0;
                phraseIds.clear();
                phrasePage = 0;
                target = BlockPos.ZERO;
                dcArmed = false;
            }
            case KIND_BACK -> {
                if(layer==LAYER_LIFT)resumeLayer=LAYER_WING;
                else if (layer == 6) resumeLayer = 5;
                else if (layer == 5) resumeLayer = patching ? LAYER_EDIT : 4;
                else if (layer == LAYER_EDIT) resumeLayer = LAYER_MINE;
                else if (layer == LAYER_MINE) resumeLayer = 0;
                else if (layer == 4) resumeLayer = 0;
                else if (layer == LAYER_MILU_GRIEF) resumeLayer = LAYER_MILU_SCATTER;
                else if (layer == LAYER_MILU_SCATTER) resumeLayer = LAYER_MILU_VOLLEY;
                else if (layer == LAYER_MILU_VOLLEY) resumeLayer = LAYER_MILU_AMMO;
                else if (layer == LAYER_MILU_AMMO) resumeLayer = LAYER_MILU_KIND;
                else if (layer == LAYER_WING_MARK) resumeLayer = LAYER_WING;
                else if (layer == LAYER_WING) resumeLayer = LAYER_MILU_KIND;
                else if (layer == LAYER_MILU_KIND) resumeLayer = 1;
                else if (resumeLayer == 3 || layer == 3) resumeLayer = 2;
                else if (layer == 2) resumeLayer = 1;
                else resumeLayer = 0;
            }
            case KIND_STATION -> {
                int si = 0;
                for (int i = 0; i < hover; i++) {
                    if (kinds.get(i) == KIND_STATION) si++;
                }
                if (si >= 0 && si < stationPos.size()) {
                    target = stationPos.get(si);
                    resumeLayer = 2;
                }
            }
            case KIND_MILU -> {
                if (RadioNetClient.iff() <= 0) {
                    if (player != null) player.displayClientMessage(
                            net.minecraft.network.chat.Component.literal("§e先打开电台/火控设置 IFF"), true);
                    resumeLayer = 1;
                } else {
                    miluAmmoPage = 0;
                    resumeLayer = LAYER_MILU_KIND;
                }
            }
            case KIND_MILU_KIND -> {
                miluKind = natoByteAt(hover);
                miluAmmoPage = 0;
                List<MiluStrikeAmmo> list = MiluStrikeCatalog.ofKind(miluKind);
                if (!list.isEmpty()) miluAmmo = list.get(0).id;
                resumeLayer = LAYER_MILU_AMMO;
            }
            case KIND_MILU_AMMO -> {
                miluAmmo = natoByteAt(hover);
                resumeLayer = LAYER_MILU_VOLLEY;
            }
            case KIND_MILU_VOLLEY -> {
                miluVolleys = natoByteAt(hover);
                if (miluVolleys < 1) miluVolleys = 1;
                resumeLayer = LAYER_MILU_SCATTER;
            }
            case KIND_MILU_SCATTER -> {
                miluScatter = MiluStrikeCatalog.clampScatter(natoByteAt(hover));
                resumeLayer = LAYER_MILU_GRIEF;
            }
            case KIND_MILU_GRIEF -> {
                RadarAddonNetwork.sendToServer(new MiluStrikePacket(
                        radio, miluKind, miluAmmo, miluVolleys, miluScatter, natoByteAt(hover) != 0,
                        0.0, 0.0, 0.0));
                resumeLayer = 0;
            }
            case KIND_MILU_CANCEL -> {
                RadarAddonNetwork.sendToServer(MiluStrikeFirePacket.cancel(radio));
                resumeLayer = 0;
            }
            case KIND_WING -> {
                wingMarkPage = 0;
                resumeLayer = LAYER_WING;
            }
            case KIND_QUICK -> {
                placeAt(mc, RadioMarkSnap.AFF_HOSTILE, natoByteAt(hover));
                resumeLayer = 0;
            }
            case KIND_MINE -> {
                patching = false;
                resumeLayer = LAYER_MINE;
            }
            case KIND_MINE_PICK -> {
                editCode = natoByteAt(hover) & 0xFF;
                resumeLayer = LAYER_EDIT;
            }
            case KIND_EDIT_AFF -> {
                RadioMarkSnap m = RadioNetClient.markByCode(editCode);
                if (m != null) RadarAddonNetwork.sendToServer(RadioNetActionPacket.patch(radio, editCode,
                        RadioMarkSnap.packMeta(natoByteAt(hover), m.function, m.source)));
                resumeLayer = 0;
            }
            case KIND_EDIT_TYPE -> {
                RadioMarkSnap m = RadioNetClient.markByCode(editCode);
                RadioNatoType ty = m == null ? null : RadioNatoCatalog.byFn(m.function);
                if (ty != null) RadioNatoPick.cat = ty.cat;
                RadioNatoPick.catPage = 0;
                patching = m != null;
                resumeLayer = m != null ? 5 : LAYER_MINE;
            }
            case KIND_EDIT_MOVE -> {
                RadioMarkSnap m = RadioNetClient.markByCode(editCode);
                Vec3 at = aimNow(mc);
                if (m == null || at == null) {
                    if (player != null) player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            m == null ? "§e这个标记已经没了" : "§c准星没有打到地面/船体（2 km 内）"), true);
                } else {
                    // 服务端没有"移动"：删掉再在准星处按原敌友 / 类型标一个（代号会换）
                    RadarAddonNetwork.sendToServer(RadioNetActionPacket.unmark(radio, editCode));
                    RadarAddonNetwork.sendToServer(RadioNetActionPacket.markAt(radio, at.x, at.y, at.z,
                            RadioMarkSnap.packMeta(m.affiliation, m.function, RadioMarkSnap.SRC_WALKIE)));
                }
                resumeLayer = 0;
            }
            case KIND_EDIT_DEL -> {
                RadarAddonNetwork.sendToServer(RadioNetActionPacket.unmark(radio, editCode));
                resumeLayer = 0;
            }
            case KIND_LIFT_MENU -> resumeLayer=LAYER_LIFT;
            case KIND_LIFT -> {
                int action=natoByteAt(hover);
                Vec3 at=action==1?aimFar(mc):Vec3.ZERO;
                if(at!=null)RadioNetChannel.sendToServer(RadioNetOpPacket.lift(action,at.x,at.z));
                else if(player!=null)player.displayClientMessage(net.minecraft.network.chat.Component.literal("请瞄准地面，或在地图指定降落点"),true);
                resumeLayer=0;
            }
            case KIND_WING_TYPE -> {
                Vec3 at = player == null ? null : AirSupportWheel.summonPoint(aimFar(mc), player.position());
                if (at != null) RadioNetChannel.sendToServer(RadioNetOpPacket.summon(radio, natoByteAt(hover), at.x, at.y, at.z));
                resumeLayer = 0;
            }
            case KIND_WING_STRIKE -> {
                wingMarkPage = 0;
                resumeLayer = LAYER_WING_MARK;
            }
            case KIND_WING_MARK -> {
                RadioNetChannel.sendToServer(RadioNetOpPacket.supportStrike(radio, natoByteAt(hover) & 0xFF));
                resumeLayer = 0;
            }
            case KIND_WING_DISMISS -> {
                RadioNetChannel.sendToServer(RadioNetOpPacket.supportDismiss());
                resumeLayer = 0;
            }
            case KIND_AIRDROP, KIND_ARMOR_DROP -> {
                Vec3 at = player == null ? null : AirSupportWheel.summonPoint(aimFar(mc), player.position());
                if (at != null) RadioNetChannel.sendToServer(RadioNetOpPacket.airdrop(radio,
                        kind == KIND_ARMOR_DROP ? 0 : com.yourname.radaraddon.radionet.AirdropCatalog.SEATS, at.x, at.y, at.z));
                resumeLayer = 0;
            }
            case KIND_FIRE -> {
                mission = RadioCallSnap.FIRE;
                phrasePage = 0;
                resumeLayer = 3;
            }
            case KIND_AIR -> {
                mission = RadioCallSnap.AIR;
                phrasePage = 0;
                resumeLayer = 3;
            }
            case KIND_SPOT -> {
                mission = RadioCallSnap.SPOT;
                phrasePage = 0;
                resumeLayer = 3;
            }
            case KIND_PHRASE -> {
                int pi = 0;
                for (int i = 0; i < hover; i++) {
                    if (kinds.get(i) == KIND_PHRASE) pi++;
                }
                if (pi >= 0 && pi < phrasePick.size()) {
                    String id = phrasePick.get(pi);
                    if (phraseIds.contains(id)) phraseIds.remove(id);
                    else phraseIds.add(id);
                    if ("dc".equals(id)) dcArmed = false;
                }
                resumeLayer = 3;
            }
            case KIND_PAGE -> {
                if (layer == 5) {
                    RadioNatoPick.catPage++;
                    resumeLayer = 5;
                } else if (layer == 6) {
                    RadioNatoPick.fnPage++;
                    resumeLayer = 6;
                } else if (layer == LAYER_MILU_AMMO) {
                    miluAmmoPage++;
                    resumeLayer = LAYER_MILU_AMMO;
                } else if (layer == LAYER_WING_MARK) {
                    wingMarkPage++;
                    resumeLayer = LAYER_WING_MARK;
                } else {
                    phrasePage++;
                    resumeLayer = 3;
                }
            }
            case KIND_REMARK -> {
                resumeLayer = 0;
                mc.setScreen(new com.yourname.radaraddon.client.screen.RadioRemarkScreen(
                        radio, target, mission, String.join(",", phraseIds)));
            }
            case KIND_SEND -> {
                if (target == null || target.equals(BlockPos.ZERO)) {
                    if (player != null) player.displayClientMessage(
                            net.minecraft.network.chat.Component.literal("§c先选呼叫对象"), true);
                    resumeLayer = 1;
                } else if (phraseIds.contains("dc") && !dcArmed) {
                    dcArmed = true;
                    if (player != null) player.displayClientMessage(
                            net.minecraft.network.chat.Component.literal("§eDANGER CLOSE：再选一次发送确认"), true);
                    resumeLayer = 3;
                } else {
                    RadarAddonNetwork.sendToServer(RadioNetActionPacket.call(
                            radio, target, mission, String.join(",", phraseIds), ""));
                    resumeLayer = 0;
                    phraseIds.clear();
                    dcArmed = false;
                }
            }
            case KIND_NATO_AFF -> {
                RadioNatoPick.aff = natoByteAt(hover);
                RadioNatoPick.catPage = 0;
                resumeLayer = 5;
            }
            case KIND_NATO_CAT -> {
                RadioNatoPick.cat = natoByteAt(hover);
                RadioNatoPick.fnPage = 0;
                List<RadioNatoType> ts = RadioNatoCatalog.ofCat(RadioNatoPick.cat);
                if (!ts.isEmpty()) RadioNatoPick.fn = ts.get(0).fn;
                resumeLayer = 6;
            }
            case KIND_NATO_FN -> {
                RadioNatoPick.fn = natoByteAt(hover);
                RadioMarkSnap m = patching ? RadioNetClient.markByCode(editCode) : null;
                if (m != null) {
                    RadarAddonNetwork.sendToServer(RadioNetActionPacket.patch(radio, editCode,
                            RadioMarkSnap.packMeta(m.affiliation, RadioNatoPick.fn, m.source)));
                } else {
                    sendWalkieMark(player, radio);
                }
                resumeLayer = 0;
            }
            case KIND_NATO_NOW -> {
                sendWalkieMark(player, radio);
                resumeLayer = 0;
            }
            default -> resumeLayer = 0;
        }
        applyAfterActivate(kind);
    }

    private static void applyAfterActivate(int kind) {
        if (kind == KIND_CLOSE || kind == KIND_REMARK
                || (kind == KIND_MILU_GRIEF && resumeLayer == 0)
                || (kind == KIND_MILU_CANCEL && resumeLayer == 0)
                || ((kind == KIND_WING_TYPE || kind == KIND_WING_MARK || kind == KIND_WING_DISMISS || kind == KIND_AIRDROP || kind == KIND_ARMOR_DROP) && resumeLayer == 0)
                || ((isLeafKind(kind) && kind != KIND_NOP || kind == KIND_SEND) && resumeLayer == 0)) {
            closeWheel();
            consumeHold = true;
            return;
        }
        int next = resumeLayer;
        boolean fade = kind == KIND_PAGE || next != layer
                || isLeafKind(kind) || (kind == KIND_SEND && next == 0);
        if(layer==LAYER_REGION || next==LAYER_REGION)stickX=stickY=0;
        layer = next;
        rebuild();
        hover = -1;
        if (fade && kind != KIND_PHRASE) beginEnter();
    }

    private static byte natoByteAt(int hoverIdx) {
        int n = 0;
        for (int i = 0; i < hoverIdx && i < kinds.size(); i++) {
            int k = kinds.get(i);
            if (k == KIND_NATO_AFF || k == KIND_NATO_CAT || k == KIND_NATO_FN
                    || k == KIND_MILU_KIND || k == KIND_MILU_AMMO
                    || k == KIND_MILU_VOLLEY || k == KIND_MILU_SCATTER
                    || k == KIND_MILU_GRIEF || k == KIND_WING_TYPE || k == KIND_WING_MARK || k == KIND_LIFT
                    || k == KIND_QUICK || k == KIND_MINE_PICK || k == KIND_EDIT_AFF) n++;
        }
        if (n >= 0 && n < natoBytes.size()) return natoBytes.get(n);
        return 0;
    }

    private static void sendWalkieMark(Player player, BlockPos radio) {
        byte fn = RadioNatoSymbology.functionFromPhrases(String.join(",", phraseIds));
        if (fn == RadioMarkSnap.FN_UNKNOWN) fn = RadioNatoPick.fn;
        placeAt(Minecraft.getInstance(), RadioNatoPick.aff, fn);
    }

    /**
     * 在准星处标一个（{@code markAt}，2 km 射线落点；服务端限 2100 格）。已有每人上限个标记时先删我最旧的那个（轻点快标不被
     * "最多 3 个"挡住）。准星没打到东西就提示，不发包。
     */
    private static void placeAt(Minecraft mc, byte aff, byte fn) {
        Player player = mc.player;
        if (player == null) return;
        Vec3 at = aimNow(mc);
        if (at == null) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("§c准星没有打到地面/船体（2 km 内）"), true);
            return;
        }
        BlockPos radio = RadioNetClient.radio == null ? BlockPos.ZERO : RadioNetClient.radio;
        int old = RadioRoseModel.replaceCode(RadioNetClient.marks, player.getUUID(), RadioNetClient.iff(), RadioNetSavedData.MAX_MARKS_PER_PLAYER);
        if (old > 0) RadarAddonNetwork.sendToServer(RadioNetActionPacket.unmark(radio, old));
        RadioNatoPick.aff = aff;
        RadioNatoPick.fn = fn;
        RadarAddonNetwork.sendToServer(RadioNetActionPacket.markAt(radio, at.x, at.y, at.z, RadioMarkSnap.packMeta(aff, fn, RadioMarkSnap.SRC_WALKIE)));
    }

    /** 轮盘开着时用开盘那一刻（视线冻结）的落点，轻点时用现在的视线。 */
    private static Vec3 aimNow(Minecraft mc) {
        return open && aimHold != null ? aimHold : aimFar(mc);
    }

    private static Vec3 pickStrike(Player player) {
        if (player == null) return null;
        RadioMarkSnap best = null;
        double bestD = Double.MAX_VALUE;
        for (RadioMarkSnap m : RadioNetClient.marks) {
            if (m == null) continue;
            double d = player.distanceToSqr(m.x, m.y, m.z);
            if (d < bestD) {
                bestD = d;
                best = m;
            }
        }
        if (best != null) return new Vec3(best.x, best.y, best.z);
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(2048.0));
        WorldShipRayHit hit = WorldShipRayClip.clip(player.level(), eye, end, 0L);
        if (hit != null && !hit.miss()) return hit.location();
        return pickHold != null ? pickHold : pickLook(player);
    }

    /** 队友机召唤点：冻结的视线方向打 {@link AirSupportWheel#AIM_RANGE} 格射线（跳过自己脚下的船）；没打到返回 null。 */
    private static Vec3 aimFar(Minecraft mc) {
        Player player = mc.player;
        if (player == null || mc.level == null) return null;
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(AirSupportWheel.AIM_RANGE));
        long skip = 0L;
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, player.blockPosition());
        if (ship != null) skip = VS2ReflectionHelper.getShipId(ship);
        WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, eye, end, skip);
        return hit == null || hit.miss() ? null : hit.location();
    }

    private static Vec3 pickLook(Player player) {
        if (player == null) return null;
        HitResult hr = player.pick(160.0, 0f, false);
        if (hr == null || hr.getType() == HitResult.Type.MISS) return null;
        if (hr instanceof BlockHitResult b) return b.getLocation();
        return hr.getLocation();
    }
}
