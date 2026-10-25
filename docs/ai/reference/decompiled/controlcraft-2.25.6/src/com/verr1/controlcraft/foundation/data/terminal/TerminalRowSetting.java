package com.verr1.controlcraft.foundation.data.terminal;

import com.simibubi.create.foundation.utility.Couple;

public record TerminalRowSetting(Couple<Double> min_max, Boolean enabled, boolean isReversed) {
}
