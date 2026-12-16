package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.limb.ClawGuide;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.limb.LimbStationRules;
import com.yourname.radaraddon.limb.LimbStationStatePacket;
import com.yourname.radaraddon.limb.LimbTentacle;
import com.yourname.radaraddon.limb.LimbTentacleWheel;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * LIMB-11 (user 11-18 「戴上后会有对应的hud …… 风格和我们mod的其他gui一个风格 hud也是」): the control helmet's HUD in the
 * airborne HMD's style (HmdSymbology: phosphor lines, the user's HUD colours, unshadowed text). Linked: the walker's
 * heading tape on top; a panel top left - legs (count, gait), speed, each tentacle's task / hold; the reticle in the middle
 * (its colour by what the crosshair is on: ground green, a living thing amber, a ship red) with what and how far; beside
 * it the keys that do something on that target now (LimbTentacleWheel#keyOrder) and what they do. Not linked: why (the
 * link's status). The vanilla crosshair is hidden while linked. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class LimbHelmetHud {
	private LimbHelmetHud() {}
    private static long lastFrame, maxFrame, lastReport, worstTick;
    private static int slowFrames;

    @SubscribeEvent
    public static void frameTime(net.minecraftforge.event.TickEvent.RenderTickEvent e) {
        if (!com.yourname.radaraddon.limb.LimbToolTrace.ON || e.phase!=net.minecraftforge.event.TickEvent.Phase.START) return;
        var level=Minecraft.getInstance().level;
        var s=LimbStationClient.state();
        if (level==null || s==null || s.tasks.length==0) {
            lastFrame=lastReport=maxFrame=slowFrames=0;
            return;
        }
        long now=System.nanoTime();
        if(lastFrame!=0) {
            long ns=now-lastFrame;
            if(ns>=50_000_000) slowFrames++;
            if(ns>maxFrame) {maxFrame=ns; worstTick=level.getGameTime();}
            if(now-lastReport>=2_000_000_000L) {
                int count=0;
                for(byte task:s.tasks) if(task>=20 && task<=29) count++;
                com.mojang.logging.LogUtils.getLogger().info("[limb-frame] arms={} over50ms={} worstUs={} worstT={}",
                        count,slowFrames,maxFrame/1000,worstTick);
                lastReport=now; maxFrame=slowFrames=0;
            }
        } else lastReport=now;
        lastFrame=now;
    }

	@SubscribeEvent
	public static void onCrosshair(RenderGuiOverlayEvent.Pre e) {
		if (e.getOverlay() != VanillaGuiOverlay.CROSSHAIR.type()) return;
		var snapshot = LimbStationClient.state();
		if (snapshot != null && snapshot.status == LimbStationRules.OK && snapshot.tasks.length > 0 && !LimbTentacleOverlay.isOpen()) {
			e.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void onHud(net.minecraftforge.client.event.RenderGuiEvent.Post e) {
		if (!LimbStationClient.wearing()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.screen!=null || mc.options.hideGui || LimbTentacleOverlay.isOpen() || LimbTentacleClient.crewWheelsTurn(mc,mc.player)) {
			return;
		}
		HmdSymbology.applyHudPalette();
		try {
			render(e.getGuiGraphics(), mc, mc.font, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
		} finally {
			HmdSymbology.restoreHudPalette();
		}
	}

	private static void render(GuiGraphics g, Minecraft mc, Font font, int w, int h) {
		int cx = w / 2, cy = h / 2;
		int st = LimbStationClient.status();
		LimbStationStatePacket s = LimbStationClient.state();
		if (st != LimbStationRules.OK || s == null) {
			String head = Component.translatable("message.radaraddon.limb_station.hud.title").getString();
			String why = Component.translatable("message.radaraddon.limb_station.status." + LimbStationRules.KEYS[st]).getString();
			int bw = Math.max(font.width(head), font.width(why)) + 16;
			g.fill(cx - bw / 2, 6, cx + bw / 2, 30, 0x99020406);
			HmdSymbology.corners(g, cx - bw / 2, 6, bw, 24, 4, HmdSymbology.AMBER);
			g.drawString(font, head, cx - font.width(head) / 2, 9, HmdSymbology.DIM, false);
			g.drawString(font, why, cx - font.width(why) / 2, 19, HmdSymbology.AMBER, false);
			return;
		}
		HmdSymbology.drawHeadingTape(g, font, cx, 4, Math.min(220, w - 40), mc.player.getYRot(), s.heading, HmdSymbology.PHOS,
				Component.translatable("message.radaraddon.limb_helmet.hud.hull").getString());
		panel(g, font, s, 8, 28);
        if(s.legs>0) g.drawString(font,s.footHint.isEmpty()?(LimbFootInput.enabled()?"[R] 落脚  长按+滚轮 摆腿  "+LimbFootInput.shortcut()+" 退出":LimbFootInput.shortcut()+" 步态 / 分工"):s.footHint,8,h-48,HmdSymbology.PHOS,true);
		if (s.tasks.length > 0) reticle(g, mc, font, cx, cy);
	}

	/** The walker and its tentacles, top left. */
	private static void panel(GuiGraphics g, Font font, LimbStationStatePacket s, int x, int y) {
		int count=Math.min(s.tasks.length,Math.max(1,(g.guiHeight()-174)/10));
		int start=Math.max(0,Math.min(s.focus-count/2,s.tasks.length-count));
		int lines = 6 + count;
		int pw = 132, ph = 10 * lines + 8;
		g.fill(x - 4, y - 4, x + pw, y + ph - 4, 0x66020406);
		HmdSymbology.corners(g, x - 4, y - 4, pw + 4, ph, 4, HmdSymbology.DIM);
		g.drawString(font, Component.translatable("message.radaraddon.limb_station.hud.title").getString(), x, y, HmdSymbology.PHOS, false);
		y += 12;
		g.drawString(font, String.format(Locale.ROOT, "P %+.0f°  R %+.0f°", s.pitch, s.roll), x,y,
				Math.max(Math.abs(s.pitch),Math.abs(s.roll))>30 ? HmdSymbology.AMBER : HmdSymbology.PHOS,false);
		y += 10;
		String mode = s.nav==2 ? "FOLLOW" : s.nav==1 ? "NAV" : "MAN";
		String health = s.failed==0 ? mode+"  "+s.planted+"/"+s.legs : "OFF "+Integer.toUnsignedString(s.failed,2);
		g.drawString(font, health + (s.load>0 ? String.format(Locale.ROOT,"  %.2fx",s.load) : ""), x,y,
				s.failed!=0 || s.load>1 ? HmdSymbology.AMBER : HmdSymbology.DIM,false);
		y += 10;
		String legs = s.legs <= 0 ? Component.translatable("message.radaraddon.limb_station.hud.no_legs").getString()
				: Component.translatable("message.radaraddon.limb_station.hud.legs", s.legs,
						Component.translatable("message.radaraddon.limb_station.walk." + Math.max(0, Math.min(4, s.walk)))).getString();
		int legsCol = s.legs > 0 ? HmdSymbology.PHOS : HmdSymbology.DIM;
		if (s.crawlGrips >= 0) {   // LIMB-12: crawling on its tentacles - grips and the way left, or why it waits
			String why = LimbStationStatePacket.WHY[Math.max(0, Math.min(LimbStationStatePacket.WHY.length - 1, s.crawlWhy))];
			legs = !why.isEmpty() ? Component.translatable("message.radaraddon.limb_crawl.hud." + why, s.crawlGrips).getString()
					: Float.isFinite(s.crawlLeft) && s.crawlLeft > 0.05F
							? Component.translatable("message.radaraddon.limb_crawl.hud.going", s.crawlGrips, String.format(Locale.ROOT, "%.0f", s.crawlLeft)).getString()
							: Component.translatable("message.radaraddon.limb_crawl.hud.holding", s.crawlGrips).getString();
			legsCol = why.isEmpty() ? HmdSymbology.PHOS : HmdSymbology.AMBER;
		}
		g.drawString(font, legs, x, y, legsCol, false);
		y += 10;
		g.drawString(font, String.format(Locale.ROOT, "%s %.1f m/s", Component.translatable("message.radaraddon.limb_station.hud.speed").getString(), s.speed),
				x, y, HmdSymbology.PHOS, false);
		y += 10;
		g.drawString(font, Component.translatable("message.radaraddon.limb_station.hud.tentacles", s.tasks.length).getString(), x, y,
				s.tasks.length > 0 ? HmdSymbology.PHOS : HmdSymbology.DIM, false);
		y += 10;
		for (int i = start; i < start+count; i++) {
			int task = Math.max(0, Math.min(LimbTentacle.TASK_GRIP, s.tasks[i]));
			boolean idle = task == 0 && s.holds[i] == LimbTentacleWheel.HOLD_NONE;
			String line = String.format(Locale.ROOT, " T%d %s", i + 1, Component.translatable("message.radaraddon.limb_station.task." + task).getString());
			if (s.holds[i] != LimbTentacleWheel.HOLD_NONE) {
				line += " · " + Component.translatable("message.radaraddon.limb_station.hold." + s.holds[i]).getString();
			}
			if (s.tasks[i]>=20 && s.tasks[i]<=29) {
                line=" T"+(i+1)+" 光矛 "+switch(s.tasks[i]) {
                    case 21 -> "蓄能";
                    case 22 -> "发射";
                    case 23 -> "缺电";
                    case 24 -> "检查组件";
                    case 25 -> "冷却";
                    case 26 -> "转向中";
                    case 29 -> "姿态不可达";
                    case 27 -> "受阻";
                    case 28 -> "保持";
                    default -> "按住"+Minecraft.getInstance().options.keyAttack.getTranslatedKeyMessage().getString();
                };
            }
            int role=s.roles[i]&255;
			if ((role&ClawGuide.DIRECT)!=0) line=" T"+(i+1)+" "+hint("drag");
			if ((role&ClawGuide.ASSIST)!=0) line=" T"+(i+1)+" "+hint("assist");
			if ((role&ClawGuide.BRACE)!=0) line=" T"+(i+1)+" "+hint("brace");
			if ((role&ClawGuide.OTHER)!=0) line=" T"+(i+1)+" "+hint("other");
			if (i==s.focus) {
				g.fill(x-1,y-1,x+pw-3,y+9,0x66347855);
				g.fill(x-2,y-1,x,y+9,HmdSymbology.PHOS);
				idle=false;
			}
			boolean strike = s.holds[i] != LimbTentacleWheel.HOLD_NONE || task >= 3 && task != LimbTentacle.TASK_GRIP;
			g.drawString(font, line, x, y, idle ? HmdSymbology.DIM : strike ? HmdSymbology.AMBER : HmdSymbology.PHOS, false);
			y += 10;
		}
	}

	private static String hint(String key,Object... args) {
		return Component.translatable("message.radaraddon.limb_hand."+key,args).getString();
	}

	private static String action(int order) {
		return Component.translatable("message.radaraddon.limb_tentacle.act."+LimbTentacleWheel.KEYS[order]).getString();
	}

	private static void handHud(GuiGraphics g,Minecraft mc,Font font,LimbStationStatePacket s,int aim,int hold) {
		int ticks=LimbTentacleClient.handTicks(), id=s.focus;
		int flags=id<0 ? 0 : s.roles[id]&255;
		boolean direct=(flags&ClawGuide.DIRECT)!=0;
		boolean warn=(flags&(ClawGuide.LIMIT|ClawGuide.BLOCKED|ClawGuide.HEAVY))!=0;
		int accent=warn ? HmdSymbology.AMBER : HmdSymbology.PHOS;
		int w=g.guiWidth(),h=g.guiHeight();
		String key=mc.options.keyPickItem.getTranslatedKeyMessage().getString();
		String tap=action(LimbTentacleWheel.quick(aim,hold));
		String title, help;
		int recent=LimbTentacleClient.recentTap();
		if (ticks>=4) {
			title=hint("depth",String.format(Locale.ROOT,"%.1f",LimbTentacleClient.handDepth()));
			help=hint(hold==0 ? "free" : "carry");
		} else {
			title=hint("tap",key,tap);
			help=mc.player.getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity
					? hint("wheel",mc.options.keyUse.getTranslatedKeyMessage()) : hint("helmet");
		}
		boolean tools=false, claws=false;
        for(byte task:s.tasks) {
            if (task>=20 && task<=29) tools=true;
            else claws=true;
        }
        if (tools && ticks==0) {
            String attack=mc.options.keyAttack.getTranslatedKeyMessage().getString();
            if (claws) help="按住 ["+attack+"] 光矛  ·  "+help;
            else {
                title="按住 ["+attack+"] 光矛   松开保持 3 秒";
                help="移动时按住 ["+mc.options.keySprint.getTranslatedKeyMessage().getString()+"] 疾跑";
            }
        }
        if (LimbDriveClient.suspended(s)) help=hint("suspended");
		String state="";
		if (id>=0) {
			String status=(flags&ClawGuide.HEAVY)!=0 ? hint("heavy") : (flags&ClawGuide.BLOCKED)!=0 ? hint("blocked")
					: (flags&ClawGuide.LIMIT)!=0 ? hint("limit") : (flags&ClawGuide.DETOUR)!=0 ? hint("around")
					: direct ? hint(s.error<0.45?"arrived":"drag") : hint(s.holds[id]!=0?"holding":"reaching");
			state=String.format(Locale.ROOT,"T%d  %s   %.1f / %.1f m",id+1,status,s.extension,s.reach);
			if (direct) state+="   "+hint("error",String.format(Locale.ROOT,"%.1f",s.error));
			int[] tip=HudWorldProjector.projectOnScreen(mc,LimbStationClient.tip(s),w,h);
			if (tip!=null) {
				int u=tip[0],v=tip[1];
				HmdSymbology.corners(g,u-6,v-6,12,12,4,accent);
				g.drawString(font,"T"+(id+1),u+8,v-5,accent,true);
			}
		}
		if (ticks>=4 && !direct && id<0) {
			state=hint(LimbTentacleClient.waitingForGrip() ? "waiting" : ticks<12 ? "sync" : "busy");
			if (ticks>=12) accent=HmdSymbology.AMBER;
		} else if (recent>=0 && id<0) state=hint("sent",action(recent));
		int width=Math.min(w-12,Math.max(174,Math.max(font.width(state),Math.max(font.width(title),font.width(help)))+18));
		int x=(w-width)/2, bottom=h-50, top=bottom-(state.isEmpty()?30:44);
		g.fill(x,top,x+width,bottom,0xD0081718);
		HmdSymbology.corners(g,x,top,width,bottom-top,5,accent);
		int y=top+5;
		if (!state.isEmpty()) {
			g.drawString(font,font.plainSubstrByWidth(state,width-12),x+7,y,accent,false);
			y+=14;
		}
		g.drawString(font,font.plainSubstrByWidth(title,width-12),x+7,y,HmdSymbology.PHOS,false);
		g.drawString(font,font.plainSubstrByWidth(help,width-12),x+7,y+11,0xFFBBDED4,false);
		float portion=ticks>0 && ticks<4 ? ticks/4f : id>=0 ? Math.min(1,s.extension/s.reach) : 0;
		if (portion>0) g.fill(x+6,bottom-3,x+6+(int)((width-12)*portion),bottom-2,accent);
	}

	/** The reticle, what it is on and the keys that act on it. */
	private static void reticle(GuiGraphics g, Minecraft mc, Font font, int cx, int cy) {
		LimbAimHit a = LimbStationClient.aim();
		int aim = a == null ? LimbTentacleWheel.AIM_NONE : a.aim;
		int col = aim == LimbTentacleWheel.AIM_MOB ? HmdSymbology.AMBER : aim == LimbTentacleWheel.AIM_SHIP ? HmdSymbology.MISSILE
				: aim == LimbTentacleWheel.AIM_NONE ? HmdSymbology.DIM : HmdSymbology.PHOS;
		HmdSymbology.drawCircle(g, cx, cy, 7, col, 15);
		HmdSymbology.line(g, cx - 14, cy, cx - 9, cy, col);
		HmdSymbology.line(g, cx + 9, cy, cx + 14, cy, col);
		HmdSymbology.line(g, cx, cy - 14, cx, cy - 9, col);
		HmdSymbology.line(g, cx, cy + 9, cx, cy + 14, col);
		String what = Component.translatable("message.radaraddon.limb_tentacle.aim." + aim).getString();
		if (a != null && aim != LimbTentacleWheel.AIM_NONE) {
			what += String.format(Locale.ROOT, " %dm", Math.round(mc.player.getEyePosition().distanceTo(a.hit)));
		}
		g.drawString(font, what, cx - font.width(what) / 2, cy + 18, col, false);
		int hold = LimbStationClient.hold();
		int x = cx + 26, y = cy - 22;
		LimbStationStatePacket state=LimbStationClient.state();
		if (state==null) return;
		handHud(g,mc,font,state,aim,hold);
		if (!net.minecraft.client.gui.screens.Screen.hasAltDown()) return;
		for (int i = 0; i < LimbTentacleWheel.KEY_COUNT; i++) {
			int order = LimbTentacleWheel.keyOrder(i, aim, hold);
			if (order < 0) {
				continue;
			}
			String key = LimbHelmetKeys.KEYS[i].getTranslatedKeyMessage().getString();
			String act = Component.translatable("message.radaraddon.limb_tentacle.act." + LimbTentacleWheel.KEYS[order]).getString();
			g.drawString(font, "[" + key + "]", x, y, HmdSymbology.DIM, false);
			g.drawString(font, act, x + font.width("[" + key + "] "), y, HmdSymbology.PHOS, false);
			y += 10;
		}
	}
}
