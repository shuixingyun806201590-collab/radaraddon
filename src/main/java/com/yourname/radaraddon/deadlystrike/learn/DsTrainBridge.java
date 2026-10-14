package com.yourname.radaraddon.deadlystrike.learn;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Line protocol for one training session. Responses are the only stdout. */
public final class DsTrainBridge {

	public static final long TIMEOUT_NS = 2_000_000_000L;
	private final DsApproxEnv env = new DsApproxEnv();
	private int nextSeq = 1;
	private boolean open;
	private long firstId;
	private long lastNanos = System.nanoTime();

	public synchronized String handle(String line) {
		if (line == null || line.isBlank() || line.length() > 2048) {
			return "err empty";
		}
		String[] part = line.trim().split("\\s+");
		String cmd = part[0];
		if ("reset".equals(cmd)) {
			if (part.length != 3) {
				return "err reset";
			}
			long ship;
			try {
				ship = Long.parseLong(part[1]);
                if (ship <= 0 || !"1".equals(part[2])) return "err reset";
			} catch (NumberFormatException ex) {
				return "err reset";
			}
			DsLearnEpisode episode = env.reset(ship);
			if (firstId == 0L) {
				firstId = episode.id;
			}
			open = true;
			nextSeq = 1;
			lastNanos = System.nanoTime();
			return "ok episode=" + episode.id + " seq=1 approx=1";
		}
		if (!open) {
			return "err no-session";
		}
		if ("close".equals(cmd) || "cancel".equals(cmd)) {
			DsLearnEpisode episode = env.episode();
			if ("cancel".equals(cmd) && episode != null) {
				episode.truncated = true;
			}
			if (episode != null) {
				episode.seal(Math.max(0, episode.lastTick), true);
			}
			open = false;
			return "ok " + cmd + " episode=" + (episode == null ? 0 : episode.id);
		}
		lastNanos = System.nanoTime();
		if ("act".equals(cmd)) {
			if (part.length != 4) return "err act";
			int seq; DsRuleAction action; long tick;
			try { seq = Integer.parseInt(part[1]); tick = Long.parseLong(part[2]); action = DsRuleAction.valueOf(part[3]); }
			catch (RuntimeException ex) { return "err act"; }
			if (seq != nextSeq) return "err sequence";
			DsLearnTransition row = env.act(action, tick);
			if (row == null) return "err act";
			nextSeq++;
			return "ok action=" + action.name() + " executed=" + row.executed + " outcome=" + row.outcome.name()
					+ " range=" + row.obs.range + " approx=1";
		}
		if (!"step".equals(cmd) || part.length != 11) {
			return "err unknown";
		}
		int seq;
		try {
			seq = Integer.parseInt(part[1]);
		} catch (NumberFormatException ex) {
			return "err sequence";
		}
		if (seq != nextSeq) {
			return "err sequence";
		}
        DsLearnTransition row;
        try {
            long tick = Long.parseLong(part[2]);
            int dt = Integer.parseInt(part[3]);
            for (int i = 4; i <= 8; i++) if (!"0".equals(part[i]) && !"1".equals(part[i])) return "err step";
            DsLearnObs obs = new DsLearnObs(bit(part[4]), bit(part[5]), bit(part[6]), bit(part[7]), bit(part[8]),
                    Double.parseDouble(part[9]), Double.parseDouble(part[10]));
            row = env.step(obs, tick, dt);
        } catch (NumberFormatException ex) { return "err step"; }
		if (row == null) {
			return "err step";
		}
		nextSeq++;
		String proposed = row.proposed == null ? "NONE" : row.proposed.name();
		return "ok action=" + proposed + " executed=false spawned=0 outcome=" + row.outcome.name()
				+ " seq=" + seq + " approx=1";
	}

	public synchronized String recover(long now) {
		if (open && now - lastNanos > TIMEOUT_NS) {
			DsLearnEpisode episode = env.episode();
			if (episode != null) { episode.truncated = true; episode.seal(Math.max(0, episode.lastTick), true); }
			open = false;
			return "err timeout";
		}
		return "ok";
	}

	public static void main(String[] args) throws Exception {
		DsTrainBridge bridge = new DsTrainBridge();
		BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
		String line;
		while ((line = readLine(in)) != null) {
			System.out.println(bridge.handle(line));
		}
	}

	private static boolean bit(String raw) {
		return "1".equals(raw);
	}

    private static String readLine(java.io.Reader in) throws java.io.IOException {
        StringBuilder line = new StringBuilder(); boolean overflow = false; int c;
        while ((c = in.read()) != -1 && c != '\n') {
            if (line.length() < 2048) line.append((char)c); else overflow = true;
        }
        if (c == -1 && line.length() == 0 && !overflow) return null;
        return overflow ? "" : line.toString();
    }
}
