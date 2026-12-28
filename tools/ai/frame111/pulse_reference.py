"""Tiny CPU oracle for the FramePulse proposal. No renderer, native handles or presentation."""
from dataclasses import dataclass
from math import floor, isfinite
from threading import Lock
from time import perf_counter_ns


MS = 1_000_000
IDENTITY = (1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 1., 0., 0., 0., 0., 1.)


def matrix(values):
    m = tuple(map(float, values))
    if len(m) != 16 or not all(map(isfinite, m)):
        raise ValueError("a finite row-major 4x4 matrix is required")
    return m


@dataclass(frozen=True)
class Snapshot:
    epoch: int
    sequence: int
    time_ns: int
    width: int
    height: int
    world: tuple       # Unblended, HUD-free packed RGBA8.
    final: tuple       # Real frame including HUD.
    hud_mask: bytes    # Nonzero covers all HUD pixels including partially transparent edges.
    depth: tuple       # Conventional GL window depth, 0 near and 1 far.
    velocity: tuple    # (dx,dy) residual object motion in pixels/ms, excluding camera motion.
    clip_to_world: tuple = IDENTITY
    near_over_far: float = 0.05 / 1024

    def __post_init__(self):
        n = self.width * self.height
        if (self.width < 1 or self.height < 1 or n > 512 * 512 or
                not 0 < self.near_over_far < 1):
            raise ValueError("invalid calibration or reference fixture size")
        for name in ("world", "final", "hud_mask", "depth", "velocity"):
            if len(getattr(self, name)) != n:
                raise ValueError("incomplete " + name)
        # No reference to caller buffers, per-pixel vectors, or mutable matrices escapes.
        for name in ("world", "final"):
            colors = tuple(map(int, getattr(self, name)))
            if any(c < 0 or c > 0xffffffff for c in colors):
                raise ValueError("invalid packed pixel")
            object.__setattr__(self, name, colors)
        object.__setattr__(self, "hud_mask", bytes(self.hud_mask))
        object.__setattr__(self, "depth", tuple(map(float, self.depth)))
        object.__setattr__(self, "velocity", tuple((float(x), float(y)) for x, y in self.velocity))
        object.__setattr__(self, "clip_to_world", matrix(self.clip_to_world))


@dataclass(frozen=True)
class Pose:
    epoch: int
    time_ns: int
    world_to_clip: tuple

    def __post_init__(self):
        object.__setattr__(self, "world_to_clip", matrix(self.world_to_clip))


@dataclass(frozen=True)
class Candidate:
    sequence: int
    reason: str
    pixels: tuple
    rejected_pixels: int = 0


def reproject(a, pose, now_ns, max_rejected):
    """Forward nearest-texel scatter with a projected Z test. Never blend frames."""
    def hold(reason, count=0):
        return Candidate(a.sequence, reason, a.final, count)

    if (pose is None or pose.epoch != a.epoch or pose.time_ns <= a.time_ns or
            not 0 <= now_ns - pose.time_ns <= 8 * MS):
        return hold("pose")
    # Both matrices must refer to the same world origin. Coordinates are top-left.
    m, inv = pose.world_to_clip, a.clip_to_world
    t = tuple(sum(m[r+k] * inv[4*k+c] for k in range(4))
              for r in (0, 4, 8, 12) for c in range(4))

    def project(x, y, z):
        q = t[12]*x + t[13]*y + t[14]*z + t[15]
        if not isfinite(q) or q <= 1e-6:
            return None
        v = tuple((t[r]*x + t[r+1]*y + t[r+2]*z + t[r+3]) / q for r in (0, 4, 8))
        return v if all(map(isfinite, v)) else None

    for x, y in ((0, 0), (-1, -1), (-1, 1), (1, -1), (1, 1)):
        p = project(x, y, 1.)
        if p is None or max(abs(p[0] - x), abs(p[1] - y)) > .32:
            return hold("turn")

    dt = (pose.time_ns - a.time_ns) / MS
    w, h = a.width, a.height
    owner = [-1] * (w*h)
    front = [float("inf")] * (w*h)
    invalid = bytearray(w*h)
    for i, d in enumerate(a.depth):
        dx, dy = a.velocity[i]
        if (not 0 <= d <= 1 or not isfinite(dx) or not isfinite(dy)
                or max(abs(dx)*dt/w, abs(dy)*dt/h) > .16):
            invalid[i] = 1
            continue
        p = project((2*(i % w)+1)/w-1, 1-(2*(i//w)+1)/h, 2*d-1)
        if p is None or not -1 <= p[2] <= 1:
            continue
        u = (.5 + .5*p[0])*w + dx*dt
        v = (.5 - .5*p[1])*h + dy*dt
        if 0 <= u < w and 0 <= v < h:
            j = floor(v)*w + floor(u)
            if p[2] < front[j]:
                front[j], owner[j] = p[2], i

    out = list(a.final)
    rejected = visible = 0
    for j, i in enumerate(owner):
        if a.hud_mask[j]:
            continue
        visible += 1
        if i == -1 or invalid[j]:
            rejected += 1
            continue
        # Inverse linear depth, up to a common factor, in A's camera space.
        src = 1 - (1 - a.near_over_far)*a.depth[i]
        dst = 1 - (1 - a.near_over_far)*a.depth[j]
        if max(src, dst) > 1.2 * min(src, dst):
            rejected += 1
            continue
        out[j] = a.world[i]
    if not visible or rejected > max_rejected * visible:
        return hold("coverage", rejected)
    return Candidate(a.sequence, "warp", tuple(out), rejected)


@dataclass
class Counters:
    attempts: int = 0
    candidates: int = 0
    cap_holds: int = 0
    clarity_holds: int = 0
    superseded: int = 0
    cost_ns: int = 0

    @property
    def mean_cpu_ms(self):
        return self.cost_ns / max(self.attempts, 1) / MS


class Pulse:
    """One producer, one independent polling consumer. Neither waits for frame B."""
    def __init__(self, deadline_ms=20, limit=2, cadence_ms=10, max_rejected=.125):
        if not 18 <= deadline_ms <= 22 or type(limit) is not int or not 1 <= limit <= 3:
            raise ValueError("deadline must be 18..22 ms, limit 1..3")
        if not 1 <= cadence_ms <= 20 or not 0 <= max_rejected < 1:
            raise ValueError("bad cadence or disocclusion threshold")
        self.deadline = round(deadline_ms * MS)
        self.cadence = round(cadence_ms * MS)
        self.limit, self.max_rejected = limit, max_rejected
        self.counters = Counters()
        self._lock = Lock()
        self._frame = None
        self._epoch = 0

    def cut(self):
        """Invoke before a world, camera, perspective or resolution change."""
        with self._lock:
            self._frame = None
            self._epoch += 1
            return self._epoch

    def publish(self, frame):
        with self._lock:
            a = self._frame
            if frame.epoch != self._epoch or (a and (frame.sequence <= a.sequence or
                    frame.time_ns <= a.time_ns or (a.width, a.height) != (frame.width, frame.height))):
                return False
            self._frame, self._due, self._count = frame, frame.time_ns + self.deadline, 0
            return True

    def poll(self, now_ns, pose):
        # No sleeps or queue draining. A miss never creates a burst of catch-up frames.
        if not self._lock.acquire(blocking=False):
            return None
        try:
            a = self._frame
            if a is None or self._due is None or now_ns < self._due:
                return None
            if self._count == self.limit:
                self._due = None
                self.counters.cap_holds += 1
                return Candidate(a.sequence, "limit", a.final)
            if now_ns - a.time_ns > 80*MS:
                self._due = None
                self.counters.clarity_holds += 1
                return Candidate(a.sequence, "stale", a.final)
            self._due = now_ns + self.cadence
        finally:
            self._lock.release()

        # Publication and epoch cuts remain possible throughout CPU reprojection.
        start = perf_counter_ns()
        candidate = reproject(a, pose, now_ns, self.max_rejected)
        self.counters.attempts += 1
        self.counters.cost_ns += perf_counter_ns() - start
        if not self._lock.acquire(blocking=False):
            self.counters.superseded += 1
            return None
        try:
            if self._frame is not a:
                self.counters.superseded += 1
                return None
            if candidate.reason == "warp":
                self.counters.candidates += 1
                self._count += 1
            else:
                self._due = None
                self.counters.clarity_holds += 1
            return candidate
        finally:
            self._lock.release()
