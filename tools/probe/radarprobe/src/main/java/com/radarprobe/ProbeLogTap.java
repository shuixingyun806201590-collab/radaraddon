package com.radarprobe;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.Property;

/**
 * Copies Early Warning's diagnostic lines ([terminal], [weapon-destruction], [fleet-burst], [MissileDetonate], ...)
 * into the probe file, so one file has the round's events and the mod's own verdicts in order. Read-only appender on
 * the root logger; never logs itself.
 */
public final class ProbeLogTap extends AbstractAppender {
	private static final String[] MARKS = {"[terminal]", "[weapon-destruction]", "[fleet-burst]", "[MissileDetonate]", "[naval-warhead]",
			"ai-combat-mass", "[CannonMissile]", "[AamSeeker]", "[MissileNaN]", "破坏任务失败", "船体损伤事件失败", "CIWS"};
	private static ProbeLogTap installed;

	private ProbeLogTap() {
		super("RadarProbeTap", null, null, true, Property.EMPTY_ARRAY);
	}

	@Override
	public void append(LogEvent event) {
		try {
			String logger = event.getLoggerName() == null ? "" : event.getLoggerName();
			String msg = event.getMessage() == null ? "" : event.getMessage().getFormattedMessage();
			if (msg == null || logger.startsWith("com.radarprobe")) return;
			boolean ours = logger.contains("radaraddon");
			boolean marked = false;
			for (String m : MARKS) {
				if (msg.contains(m)) {
					marked = true;
					break;
				}
			}
			if (!marked && !(ours && event.getLevel().isMoreSpecificThan(Level.WARN))) return;
			Json j = Json.of("log").s("level", event.getLevel().name()).s("logger", logger).s("thread", event.getThreadName()).s("msg", msg);
			if (event.getThrown() != null) j.s("thrown", event.getThrown().toString());
			ProbeWriter.emit(j);
		} catch (Throwable ignored) {
			// an appender must never throw into the logging system
		}
	}

	static synchronized void install() {
		if (installed != null) return;
		try {
			LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
			Configuration cfg = ctx.getConfiguration();
			ProbeLogTap tap = new ProbeLogTap();
			tap.start();
			cfg.addAppender(tap);
			cfg.getRootLogger().addAppender(tap, Level.INFO, null);
			ctx.updateLoggers();
			installed = tap;
		} catch (Throwable t) {
			RadarProbe.LOGGER.warn("[radarprobe] log tap not installed: {}", t.toString());
		}
	}

	static synchronized void uninstall() {
		if (installed == null) return;
		try {
			LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
			ctx.getConfiguration().getRootLogger().removeAppender(installed.getName());
			ctx.updateLoggers();
			installed.stop();
		} catch (Throwable ignored) {
		}
		installed = null;
	}
}
