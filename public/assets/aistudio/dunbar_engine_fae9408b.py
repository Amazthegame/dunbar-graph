"""Dunbar concentric graph scoring engine (Python 3.10+).

Outer ring (beyond 150) is represented as None everywhere.
Verdicts: STABLE | DECAY | PROMOTE. A drift alert is a flag, not a verdict.
"""
from __future__ import annotations

from datetime import datetime, timezone
from typing import Any

RINGS: tuple[int, ...] = (5, 15, 50, 150)  # inner -> outer

BASE_DAYS = {5: 14, 15: 30, 50: 90, 150: 180}          # silence threshold per ring
PULSE_DAYS = {5: 7, 15: 30, 50: 90, 150: 365}          # max connect interval per ring
MIN_CLOSE = {5: 9, 15: 7, 50: 5, 150: 3}               # min closeness per ring
CAPACITY = {5: 5, 15: 10, 50: 35, 150: 100}            # exclusive of inner rings

MULT = {
    "ROMANTIC_PARTNER": 1.0,         # assumption: configurable
    "KINSHIP_FAMILY": 3.0,           # applies to biological kin only
    "CHOSEN_FRIEND": 1.0,
    "PROFESSIONAL_FUNCTIONAL": 0.5,
}
NON_BIO_KIN_MULT = 1.0

DRIFT_RATIO = 1.0
DECAY_RATIO = 2.0
STREAK_REQUIRED = 2


def ts(value: str | datetime | None) -> datetime | None:
    if value is None:
        return None
    dt = value if isinstance(value, datetime) else datetime.fromisoformat(value.replace("Z", "+00:00"))
    return dt if dt.tzinfo else dt.replace(tzinfo=timezone.utc)


def idx(ring: int | None) -> int:
    """Lower = closer. Outer (None) sits one past the last ring."""
    return len(RINGS) if ring is None else RINGS.index(ring)


def ring_at(i: int) -> int | None:
    return None if i >= len(RINGS) else RINGS[i]


def multiplier(node: dict[str, Any]) -> float:
    rel = node["relationship"]
    if rel["type"] not in MULT:
        raise ValueError(f"unknown relationship type: {rel['type']}")
    if rel["type"] == "KINSHIP_FAMILY" and not rel.get("is_biological_kin"):
        return NON_BIO_KIN_MULT
    return MULT[rel["type"]]


def evaluate_drift(node: dict[str, Any], now: datetime) -> dict[str, Any]:
    ring = node["classification"]["current_ring"]
    if ring is None:
        return {"drift_state": "STABLE", "elapsed_days": 0.0, "effective_threshold_days": None}
    thr = BASE_DAYS[ring] * multiplier(node)
    anchor = ts(node["metrics"].get("last_touchpoint_at")) or ts(node["classification"]["classified_at"])
    elapsed = max((now - anchor).total_seconds() / 86400, 0.0)
    if elapsed >= DECAY_RATIO * thr:
        state = "DECAY"
    elif elapsed >= DRIFT_RATIO * thr:
        state = "DRIFT_ALERT"
    else:
        state = "STABLE"
    return {"drift_state": state, "elapsed_days": round(elapsed, 2), "effective_threshold_days": thr}


def evaluate_pulse(node: dict[str, Any]) -> dict[str, Any] | None:
    p = node["metrics"].get("latest_pulse")
    if not p or p.get("processed"):
        return None
    if not 1 <= p["closeness"] <= 10 or p["interval_days"] <= 0:
        raise ValueError("invalid pulse: closeness must be 1-10 and interval_days > 0")

    m = multiplier(node)
    by_closeness = next((r for r in RINGS if p["closeness"] >= MIN_CLOSE[r]), None)
    by_interval = next((r for r in RINGS if p["interval_days"] <= PULSE_DAYS[r] * m), None)
    pulse_ring = ring_at(max(idx(by_closeness), idx(by_interval)))  # outer of the two

    cur = idx(node["classification"]["current_ring"])
    up = node["metrics"].get("promote_streak", 0)
    down = node["metrics"].get("demote_streak", 0)
    if idx(pulse_ring) < cur:
        direction, up, down = "PROMOTE", up + 1, 0
    elif idx(pulse_ring) > cur:
        direction, up, down = "DEMOTE", 0, down + 1
    else:
        direction, up, down = "HOLD", 0, 0

    return {
        "pulse_ring": pulse_ring,
        "ring_by_closeness": by_closeness,
        "ring_by_interval": by_interval,
        "direction": direction,
        "promote_streak": up,
        "demote_streak": down,
    }


def evaluate_node(
    node: dict[str, Any],
    now: datetime | str | None = None,
    ring_occupancy: dict[int, int] | None = None,
) -> dict[str, Any]:
    """Returns a verdict dict. Does not mutate `node`."""
    now_dt = ts(now) if now else datetime.now(timezone.utc)
    current = node["classification"]["current_ring"]
    cur = idx(current)

    drift = evaluate_drift(node, now_dt)
    pulse = evaluate_pulse(node)

    up = pulse["promote_streak"] if pulse else node["metrics"].get("promote_streak", 0)
    down = pulse["demote_streak"] if pulse else node["metrics"].get("demote_streak", 0)

    verdict, reason, target, blocked = "STABLE", "NO_CHANGE", cur, False

    if drift["drift_state"] == "DECAY":
        verdict, reason, target = "DECAY", "DRIFT_DECAY", min(cur + 1, len(RINGS))
    elif down >= STREAK_REQUIRED:
        verdict, reason, target = "DECAY", "PULSE_DEMOTE", min(cur + 1, len(RINGS))
    elif up >= STREAK_REQUIRED and drift["drift_state"] == "STABLE" and cur > 0:
        dest = RINGS[cur - 1]
        if ring_occupancy is not None and ring_occupancy.get(dest, 0) >= CAPACITY[dest]:
            blocked, reason = True, "PROMOTE_BLOCKED_CAPACITY"
        else:
            verdict, reason, target = "PROMOTE", "PULSE_PROMOTE", cur - 1

    if current is None and verdict == "DECAY":  # already outer
        verdict, reason, target = "STABLE", "ALREADY_OUTER", cur

    changed = verdict != "STABLE" and target != cur
    if changed:
        up = down = 0

    return {
        "node_id": node["node_id"],
        "verdict": verdict,
        "reason": reason,
        "from_ring": current,
        "to_ring": ring_at(target) if changed else current,
        "drift_alert": drift["drift_state"] != "STABLE",
        "drift": drift,
        "pulse": pulse,
        "capacity_blocked": blocked,
        "updated_streaks": {"promote_streak": up, "demote_streak": down},
        "multiplier": multiplier(node),
    }
