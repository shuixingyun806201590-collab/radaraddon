"""Read-only analysis of farmesh-flight CSV intervals. Prints a Markdown report."""
import argparse
import csv
import sys
from dataclasses import dataclass
from decimal import Decimal
from pathlib import Path


@dataclass(frozen=True, slots=True)
class Frame:
    us: int
    flags: int
    present: int
    generated: int
    cycles: int
    pauses: int


def read(path):
    frames = []
    required = ["context_flags", "present_completed", "generated_completed", "gc_cycle_n", "gc_pause_n"]
    with path.open(encoding="utf-8-sig", newline="") as stream:
        csv_rows = csv.DictReader(stream)
        fields = csv_rows.fieldnames or []
        if len(set(fields)) != len(fields) or not {"whole_ms", *required} <= set(fields):
            raise ValueError(f"{path.name} 缺少关键列或存在重复列名")
        for row in csv_rows:
            us = Decimal(row["whole_ms"]) * 1000
            if (None in row or None in row.values() or not us.is_finite()
                    or us <= 0 or us != us.to_integral_value()):
                raise ValueError(f"{path.name} 第 {csv_rows.line_num} 行损坏或时间格式不符")
            frames.append(Frame(int(us), *(int(row[k]) for k in required)))
    if not frames:
        raise ValueError(f"{path.name} 无采样行")
    return frames


def timings(frames):
    t = sorted((a.us for a in frames), reverse=True)
    if not t:
        return "—", "—", "—"
    slow = t[:(len(t)+99)//100]  # Match FlightTraceContext.Summary.report.
    return (f"{sum(t)/1e6:.3f}", f"{len(t)*1e6/sum(t):.2f}",
            f"{len(slow)*1e6/sum(slow):.2f}")


def observations(frames, key, *, changes=False):
    values = [getattr(a, key) for a in frames]
    if min(values, default=-1) < 0:
        return "—"
    return sum(x > 0 for x in values) if changes else sum(values)


def part(frames, name):
    seconds, rate, low = timings(frames)
    return (f"| {name} | {len(frames)} | {seconds} | {rate} | {low} | "
            f"{observations(frames, 'present')} | {observations(frames, 'generated')} | "
            f"{observations(frames, 'cycles', changes=True)} | {observations(frames, 'pauses', changes=True)} |")


def windows(clean, deadline):
    # When an actual interval ends exactly at a deadline, prioritize the real frame.
    full = [a for a in clean if deadline < a.us <= 80_000]
    band = [a for a in full if a.us >= 25_000]
    second = sum(a.us > deadline + 10_000 for a in band)
    capped = sum(a.us > deadline + 20_000 for a in band)
    return (len(full), len(full)-len(band), len(band), second, len(band)+second, capped)


def report(path):
    frames = read(path)
    clean = [a for a in frames if a.flags == 0]
    target = [a for a in clean if 25_000 <= a.us <= 80_000]
    spike = [a for a in clean if a.us > 100_000]
    print(f"## {path.name}")
    print()
    print("| 范围 | 区间数 | 时长 s | 渲染 Hz | 渲染 1% low | 成功呈现合计 | 其中生成 | cycle 同期区间 | pause 同期区间 |")
    print("|---|---:|---:|---:|---:|---:|---:|---:|---:|")
    for rows, name in ((frames, "全量"), (clean, "未标记"), (target, "未标记 25–80 ms"),
                       (spike, "未标记 >100 ms")):
        print(part(rows, name))
    print()
    print(f"全量 cycle 计数增量 {observations(frames, 'cycles')}，pause 计数增量 {observations(frames, 'pauses')}。"
          f"未标记 25–80 ms 内有生成计数变化的区间共 {observations(target, 'generated', changes=True)} 个。")
    if len(frames) == 65536:
        print("该文件记录到采样器上限 65,536 个区间，统计仅覆盖已记录部分。")
    print()
    print("| 截止 D (ms) | D < t ≤ 80 | 其中 t < 25 | 25–80 首次 | 25–80 二次 | 前两次合计 | 第三次因上限排除 |")
    print("|---:|---:|---:|---:|---:|---:|---:|")
    for d in (18, 20, 22):
        print("|", d, "|", " | ".join(map(str, windows(clean, d*1000))), "|")
    print()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("files", type=Path, nargs="+")
    args = parser.parse_args()
    sys.stdout.reconfigure(encoding="utf-8")
    print("# FramePulse 截止窗口核对")
    print("""
两段采样按原始文件分别统计。此处只有渲染区间与异步计数增量，没有逐次呈现时刻、晚到相机姿态、交换链可用性或外推画面。**截止窗口是时间条件的计数，不能用于预测提高了多少帧、开关收益或画面质量。**

- 未标记指 context_flags=0，排除大间隙、渲染边界未核实、暂停、位置校正和 spark 停止窗口。各区间取 whole_ms。1% low 沿用 FlightTraceContext，按最慢 1% 向上取整的平均耗时换算。子集的渲染 Hz 和 low 仅描述子集。
- present_completed 已包含 generated_completed，两者异步读取且可能跨行。分组按计数变化所在行，不把某个生成结果归给某个渲染帧。计数为零只能说明未观察到成功生成，不能确定开关是否关闭。缺列报错，负计数或空样本对应项以破折号表示。
- GC 同期按 gc_cycle_n 或 gc_pause_n 大于零的区间计数。周期可并发，计数同现不证明停顿原因，也不把周期耗时从渲染时间扣除。
- 每个未标记区间独立假设起点就有 A，下一真实帧在 t 到达。只有 t 严格晚于截止才计一次。限制 t ≤ 80 ms，间隔固定 10 ms，最多两次。25–80 ms 内二次指 t > D + 10 ms，第三次排除指 t > D + 20 ms，每区间最多记一次。前两次合计不代表可额外显示的帧数，已有 X2 输出可能重叠。真实调度还须检查资源、姿态、遮挡和真实帧抢占等条件。
""")
    for path in args.files:
        report(path)


if __name__ == "__main__":
    main()
