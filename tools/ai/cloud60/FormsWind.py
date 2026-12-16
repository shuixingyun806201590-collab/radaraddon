"""CloudShear input for native GLSL tests, preserving the full signed tick."""
import math


def layer_drift(tick):
    low = (int(tick) % 4800) / 4800.0 * math.tau
    high = (int(tick) % 8400) / 8400.0 * math.tau
    return [104 * math.sin(low), 65 * math.cos(low), 830 * math.sin(high), 645 * math.cos(high)]
