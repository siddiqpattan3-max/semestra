"""
Semestra Laptop App — Pro Backend Server, Cloud Sync & Wallpaper Bridge.
Runs strictly on 127.0.0.1 with per-launch CSRF token. Zero extra pip packages
required beyond Pillow (already installed).
"""
from __future__ import annotations

import base64
import datetime as dt
import json
import mimetypes
import os
import re
import secrets
import socket
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import webbrowser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any

import wallpaper_engine as we

SUPABASE_URL = "https://mhoevzdipytoclepbiss.supabase.co"
SUPABASE_ANON_KEY = "sb_publishable_Tuvu5bbCklSLeETv1-4bCw_Rt3ZvF1c"

APP_DIR = Path(__file__).resolve().parent
WEB_DIR = APP_DIR / "web"
DATA_DIR = we.DATA_DIR
SESSION_FILE = DATA_DIR / "session.json"
PROFILE_FILE = DATA_DIR / "profile.json"
WORKSPACE_FILE = we.WORKSPACE_FILE
CONFIG_FILE = we.CONFIG_FILE
DOWNLOADS_DIR = Path.home() / "Downloads" / "Semestra"

DEFAULT_CONFIG: dict[str, Any] = {
    "auto_sync_on_open": True,
    "auto_wallpaper": True,
    "wallpaper_theme": "slate",
    "wallpaper_gutter": "left",
    "wallpaper_left_px": 230,
    "wallpaper_right_px": 30,
    "wallpaper_top_px": 26,
    "wallpaper_bottom_px": 64,
    "wallpaper_done_days": 3,
    "wallpaper_text_scale": "normal",
    "wallpaper_sections": {"pending": True, "future": True, "schedule": True, "pulse": True},
    "wallpaper_interval_min": 15,
    "ui_theme": "dark",
}

def _default_vtu_timetable() -> list[dict[str, Any]]:
    raw = [
        (1, 540, 595, "Mathematics III", "1BCS301", False, True),
        (1, 595, 650, "Operating Systems", "1BCS304", False, True),
        (1, 665, 775, "DSA Lab", "1BCSL306", True, True),
        (1, 840, 1005, "Java Lab", "JAVA LAB", True, True),
        (2, 540, 595, "Operating Systems", "1BCS304", False, True),
        (2, 595, 650, "Digital Design & Computer Organization", "1BCS303", False, True),
        (2, 665, 720, "Java", "1BCS302", False, True),
        (2, 720, 775, "Library", "", False, False),
        (2, 840, 950, "Math for Lateral Entry", "", False, False),
        (3, 540, 595, "Data Structures & Algorithms", "1BCS305", False, True),
        (3, 595, 650, "Operating Systems", "1BCS304", False, True),
        (3, 665, 775, "Git Lab", "1BCSL307A", True, True),
        (4, 540, 595, "Mathematics III", "1BCS301", False, True),
        (4, 595, 650, "Java", "1BCS302", False, True),
        (4, 665, 720, "Data Structures & Algorithms", "1BCS305", False, True),
        (4, 720, 775, "Digital Design & Computer Organization", "1BCS303", False, True),
        (5, 540, 595, "Data Structures & Algorithms", "1BCS305", False, True),
        (5, 595, 650, "Mathematics III", "1BCS301", False, True),
        (5, 665, 720, "Java", "1BCS302", False, True),
        (5, 720, 775, "Digital Design & Computer Organization", "1BCS303", False, True),
        (6, 540, 595, "Mathematics III", "1BCS301", False, True),
        (6, 595, 650, "Digital Design & Computer Organization", "1BCS303", False, True),
        (6, 665, 720, "Java", "1BCS302", False, True),
        (6, 720, 775, "Library", "", False, False),
        (6, 840, 1005, "Physical Education", "", False, False),
        (7, 540, 595, "Data Structures & Algorithms", "1BCS305", False, True),
        (7, 595, 650, "Mathematics III", "1BCS301", False, True),
        (7, 665, 720, "Java", "1BCS302", False, True),
        (7, 720, 775, "Digital Design & Computer Organization", "1BCS303", False, True),
    ]
    return [
        {"id": f"vtu-{i}", "day": d, "start": st, "end": en, "title": t, "code": c, "lab": lab, "trackAttendance": trk}
        for i, (d, st, en, t, c, lab, trk) in enumerate(raw)
    ]


DEFAULT_WORKSPACE: dict[str, Any] = {
    "tasks_json": [],
    "cards_json": [],
    "alarms_json": [],
    "habits_json": [],
    "gpa_subjects_json": [],
    "gpa_prior_json": {"priorCredits": 0, "priorCgpa": 0, "targetCgpa": 8.5},
    "attendance_json": {},
    "results_json": {},
    "schedules_json": [],
    "holidays_json": [],
    "focus_stats_json": {
        "dailyMinutes": 0, "weeklyMinutes": 0, "totalMinutes": 0,
        "streakDays": 0, "longestStreakDays": 0, "completedSessions": 0,
        "dailyGoal": 180, "history": {}, "sessions": [],
    },
    "profile_prefs_json": {
        "college": "", "stream": "", "semester": 3, "section": "",
        "phone": "", "share_progress": True, "timetable": [],
        "sleep_active_start_ms": 0, "sleep_sessions": [],
        "routine_notes": {}, "alarm_history": [],
    },
    "_local_dirty": False,
    "_cloud_updated_at": "",
    "_last_sync_at": "",
}

STATE_LOCK = threading.RLock()
TOKEN_FILE = DATA_DIR / "local_token.txt"


def _load_or_create_token() -> str:
    try:
        DATA_DIR.mkdir(parents=True, exist_ok=True)
        if TOKEN_FILE.exists():
            tok = TOKEN_FILE.read_text(encoding="utf-8").strip()
            if len(tok) >= 20:
                return tok
        tok = secrets.token_urlsafe(24)
        TOKEN_FILE.write_text(tok, encoding="utf-8")
        return tok
    except Exception:
        return secrets.token_urlsafe(24)


CSRF_TOKEN = _load_or_create_token()
SYNC_TIMER: threading.Timer | None = None
LAST_WP_RESULT: dict[str, Any] = {}


def _read_json(path: Path, default: Any) -> Any:
    try:
        if path.exists():
            return json.loads(path.read_text(encoding="utf-8"))
    except Exception:
        pass
    return default


def _write_json(path: Path, data: Any) -> None:
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(path.suffix + ".tmp")
    tmp.write_text(json.dumps(data, indent=2, ensure_ascii=False), encoding="utf-8")
    tmp.replace(path)


def load_config() -> dict[str, Any]:
    cfg = json.loads(json.dumps(DEFAULT_CONFIG))
    saved = _read_json(CONFIG_FILE, {})
    if isinstance(saved, dict):
        for k, v in saved.items():
            if k == "wallpaper_sections" and isinstance(v, dict):
                cfg["wallpaper_sections"].update(v)
            else:
                cfg[k] = v
    return cfg


def load_session() -> dict[str, Any]:
    return _read_json(SESSION_FILE, {})


def load_profile() -> dict[str, Any]:
    return _read_json(PROFILE_FILE, {})


def load_workspace() -> dict[str, Any]:
    ws = json.loads(json.dumps(DEFAULT_WORKSPACE))
    saved = _read_json(WORKSPACE_FILE, {})
    if isinstance(saved, dict):
        for k, v in saved.items():
            if k in ("focus_stats_json", "profile_prefs_json", "gpa_prior_json") and isinstance(v, dict):
                base = dict(ws.get(k) or {})
                base.update(v)
                ws[k] = base
            else:
                ws[k] = v
    pp = ws.get("profile_prefs_json") or {}
    if not pp.get("timetable") and not pp.get("_timetable_cleared"):
        pp["timetable"] = _default_vtu_timetable()
        ws["profile_prefs_json"] = pp
    return ws


def supabase_request(method: str, path: str, token: str = "", body: Any = None,
                     prefer: str = "", timeout: int = 20) -> tuple[int, Any]:
    url = path if path.startswith("http") else f"{SUPABASE_URL}{path}"
    headers = {"apikey": SUPABASE_ANON_KEY, "Accept": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    if prefer:
        headers["Prefer"] = prefer
    data = None
    if body is not None:
        data = json.dumps(body).encode("utf-8")
        headers["Content-Type"] = "application/json"
    req = urllib.request.Request(url, data=data, headers=headers, method=method.upper())
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            if not raw:
                return resp.status, {}
            try:
                return resp.status, json.loads(raw)
            except Exception:
                return resp.status, {"raw": raw}
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", errors="replace")
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, {"message": raw or str(e)}
    except Exception as e:
        return 0, {"message": str(e)}


def ensure_fresh_token() -> str:
    with STATE_LOCK:
        sess = load_session()
        access = sess.get("access_token") or ""
        refresh = sess.get("refresh_token") or ""
        exp = float(sess.get("expires_at") or 0)
        if not access or time.time() < exp - 60 or not refresh:
            return access
        code, res = supabase_request("POST", "/auth/v1/token?grant_type=refresh_token", body={"refresh_token": refresh})
        if 200 <= code < 300 and isinstance(res, dict) and res.get("access_token"):
            sess["access_token"] = res["access_token"]
            sess["refresh_token"] = res.get("refresh_token") or refresh
            sess["expires_at"] = time.time() + float(res.get("expires_in") or 3600)
            if isinstance(res.get("user"), dict):
                sess["user"] = res["user"]
            _write_json(SESSION_FILE, sess)
            return sess["access_token"]
        return access


def _extract_error(data: Any, fallback: str = "Request failed") -> str:
    if isinstance(data, dict):
        for k in ("error_description", "msg", "message", "error", "hint"):
            v = data.get(k)
            if isinstance(v, str) and v.strip():
                return v.strip()
    return fallback


def compute_sgpa(subjects: list[dict[str, Any]]) -> float:
    pts_map = {"O": 10, "A+": 9, "A": 8, "B+": 7, "B": 6, "C": 5, "P": 4, "F": 0}
    tot_c, tot_p = 0.0, 0.0
    for s in subjects or []:
        if not isinstance(s, dict):
            continue
        cr = float(s.get("credits") or 0)
        gp = pts_map.get(str(s.get("grade") or "").strip().upper(), -1)
        if cr > 0 and gp >= 0:
            tot_c += cr
            tot_p += cr * gp
    return round(tot_p / tot_c, 2) if tot_c > 0 else 0.0


def build_snapshot_payload(ws: dict[str, Any], uid: str) -> dict[str, Any]:
    return {
        "user_id": uid,
        "tasks_json": ws.get("tasks_json") or [],
        "cards_json": ws.get("cards_json") or [],
        "alarms_json": ws.get("alarms_json") or [],
        "habits_json": ws.get("habits_json") or [],
        "gpa_subjects_json": ws.get("gpa_subjects_json") or [],
        "gpa_prior_json": ws.get("gpa_prior_json") or {},
        "attendance_json": ws.get("attendance_json") or {},
        "results_json": ws.get("results_json") or {},
        "schedules_json": ws.get("schedules_json") or [],
        "holidays_json": ws.get("holidays_json") or [],
        "focus_stats_json": ws.get("focus_stats_json") or {},
        "profile_prefs_json": ws.get("profile_prefs_json") or {},
    }


def apply_wallpaper_if_enabled(force: bool = False, apply_now: bool = True) -> dict[str, Any]:
    global LAST_WP_RESULT
    cfg = load_config()
    if not force and not cfg.get("auto_wallpaper", True):
        return {"ok": True, "skipped": True, "message": "Auto-wallpaper paused."}
    res = we.generate_and_apply(
        load_workspace(), profile=load_profile(),
        theme=cfg.get("wallpaper_theme", "slate"),
        icon_gutter=cfg.get("wallpaper_gutter", "left"),
        sections=cfg.get("wallpaper_sections"),
        text_scale=cfg.get("wallpaper_text_scale", "normal"),
        left_px=cfg.get("wallpaper_left_px", 230),
        right_px=cfg.get("wallpaper_right_px", 30),
        top_px=cfg.get("wallpaper_top_px", 26),
        bottom_px=cfg.get("wallpaper_bottom_px", 64),
        done_days=cfg.get("wallpaper_done_days", 3),
        apply_now=apply_now,
    )
    LAST_WP_RESULT = res
    return res


def _merge_by_id(local_list: list[Any], cloud_list: list[Any], tombstones: set[str] | None = None) -> list[Any]:
    out: dict[str, Any] = {}
    no_id: list[Any] = []
    dead = tombstones or set()
    for item in cloud_list or []:
        if isinstance(item, dict) and item.get("id"):
            iid = str(item["id"])
            if iid not in dead:
                out[iid] = item
        else:
            no_id.append(item)
    for item in local_list or []:
        if isinstance(item, dict) and item.get("id"):
            iid = str(item["id"])
            if iid not in dead:
                out[iid] = item
    return list(out.values()) + no_id


def _merge_tombstones(local_pp: dict[str, Any], cloud_pp: dict[str, Any]) -> list[str]:
    merged = list(dict.fromkeys([
        *(str(x) for x in (cloud_pp.get("deleted_ids") or []) if x),
        *(str(x) for x in (local_pp.get("deleted_ids") or []) if x),
    ]))
    return merged[-400:]


def _has_local_workspace_data(ws: dict[str, Any]) -> bool:
    for key in ("tasks_json", "cards_json", "alarms_json", "habits_json", "gpa_subjects_json", "schedules_json"):
        val = ws.get(key)
        if isinstance(val, list) and len(val) > 0:
            return True
    fs = ws.get("focus_stats_json")
    if isinstance(fs, dict) and (int(fs.get("totalMinutes") or 0) > 0 or int(fs.get("dailyMinutes") or 0) > 0):
        return True
    pp = ws.get("profile_prefs_json")
    if isinstance(pp, dict) and isinstance(pp.get("sleep_sessions"), list) and len(pp["sleep_sessions"]) > 0:
        return True
    return False


def _backup_workspace_before_pull(ws: dict[str, Any]) -> None:
    if _has_local_workspace_data(ws):
        try:
            _write_json(DATA_DIR / "workspace.pre_sync_backup.json", ws)
        except Exception:
            pass


def pull_from_cloud(merge_local: bool = False) -> dict[str, Any]:
    token = ensure_fresh_token()
    uid = (load_session().get("user") or {}).get("id") or ""
    if not token or not uid:
        return {"ok": False, "message": "Sign in to sync with Supabase cloud."}

    p_code, p_data = supabase_request("GET", f"/rest/v1/profiles?id=eq.{urllib.parse.quote(uid)}&select=*", token=token)
    prof = load_profile()
    if 200 <= p_code < 300 and isinstance(p_data, list) and p_data:
        prof = p_data[0]
        _write_json(PROFILE_FILE, prof)

    code, rows = supabase_request("GET", f"/rest/v1/workspace_snapshots?user_id=eq.{urllib.parse.quote(uid)}&select=*", token=token)
    if not (200 <= code < 300):
        return {"ok": False, "message": _extract_error(rows, "Failed to pull cloud workspace.")}
    if not isinstance(rows, list) or not rows:
        return {"ok": True, "empty": True, "message": "Connected! No cloud snapshot yet — click Push to create one."}

    snap = rows[0]
    with STATE_LOCK:
        ws = load_workspace()
        _backup_workspace_before_pull(ws)
        cp_all = snap.get("profile_prefs_json") if isinstance(snap.get("profile_prefs_json"), dict) else {}
        lp_all = ws.get("profile_prefs_json") if isinstance(ws.get("profile_prefs_json"), dict) else {}
        merged_dead = _merge_tombstones(lp_all, cp_all)
        dead_set = set(merged_dead)
        for key in (
            "tasks_json", "cards_json", "alarms_json", "habits_json",
            "gpa_subjects_json", "schedules_json",
        ):
            if isinstance(snap.get(key), list):
                ws[key] = _merge_by_id(ws.get(key) or [], snap[key], dead_set) if merge_local else [
                    x for x in snap[key] if not (isinstance(x, dict) and str(x.get("id") or "") in dead_set)
                ]
        lp_all["deleted_ids"] = merged_dead
        ws["profile_prefs_json"] = lp_all
        for key in ("gpa_prior_json", "attendance_json", "results_json", "holidays_json"):
            if snap.get(key) is not None and not merge_local:
                ws[key] = snap[key]
            elif snap.get(key) and not ws.get(key):
                ws[key] = snap[key]
        if isinstance(snap.get("focus_stats_json"), dict):
            cf = snap["focus_stats_json"]
            lf = ws["focus_stats_json"]
            # Normalize history to a date->minutes dict so Android's JSONArray never clobbers PC history
            ch = cf.get("history")
            cf_hist: dict[str, int] = {}
            if isinstance(ch, dict):
                cf_hist = {str(k): int(v or 0) for k, v in ch.items() if isinstance(k, str) and len(k) == 10 and str(v or "0").isdigit()}
            elif isinstance(ch, list):
                for entry in ch:
                    if isinstance(entry, dict) and entry.get("date"):
                        dk = str(entry["date"])[:10]
                        cf_hist[dk] = max(cf_hist.get(dk, 0), int(entry.get("minutes") or 0))
            if merge_local:
                lf["dailyMinutes"] = max(int(lf.get("dailyMinutes") or 0), int(cf.get("dailyMinutes") or 0))
                lf["weeklyMinutes"] = max(int(lf.get("weeklyMinutes") or 0), int(cf.get("weeklyMinutes") or 0))
                lf["totalMinutes"] = max(int(lf.get("totalMinutes") or 0), int(cf.get("totalMinutes") or 0))
                lf["streakDays"] = max(int(lf.get("streakDays") or 0), int(cf.get("streakDays") or 0))
                lf["completedSessions"] = max(int(lf.get("completedSessions") or 0), int(cf.get("completedSessions") or 0))
                if cf_hist:
                    lh = lf.get("history") if isinstance(lf.get("history"), dict) else {}
                    merged_h = dict(cf_hist)
                    for hk, hv in lh.items():
                        try:
                            merged_h[hk] = max(int(merged_h.get(hk) or 0), int(hv or 0))
                        except Exception:
                            merged_h[hk] = hv
                    lf["history"] = merged_h
                if isinstance(cf.get("parkingLot"), list):
                    lf["parkingLot"] = list(dict.fromkeys([*(lf.get("parkingLot") or []), *cf["parkingLot"]]))[-50:]
            else:
                prev_hist = lf.get("history") if isinstance(lf.get("history"), dict) else {}
                lf.update({k: v for k, v in cf.items() if k != "history"})
                lf["history"] = cf_hist if cf_hist else prev_hist
        if isinstance(snap.get("profile_prefs_json"), dict):
            if merge_local:
                cp = snap["profile_prefs_json"]
                lp = ws["profile_prefs_json"]
                if isinstance(cp.get("timetable"), list):
                    lp["timetable"] = _merge_by_id(lp.get("timetable") or [], cp["timetable"], dead_set)
                if isinstance(cp.get("sleep_sessions"), list) and not lp.get("sleep_sessions"):
                    lp["sleep_sessions"] = cp["sleep_sessions"]
                if isinstance(cp.get("alarm_history"), list) and cp["alarm_history"] and not lp.get("alarm_history"):
                    lp["alarm_history"] = cp["alarm_history"]
                lp["deleted_ids"] = merged_dead
            else:
                ws["profile_prefs_json"].update(snap["profile_prefs_json"])
                ws["profile_prefs_json"]["deleted_ids"] = merged_dead
        ws["_cloud_updated_at"] = snap.get("updated_at") or ""
        ws["_last_sync_at"] = dt.datetime.now().isoformat()
        ws["_local_dirty"] = bool(merge_local)
        _write_json(WORKSPACE_FILE, ws)

    wp = apply_wallpaper_if_enabled(force=False, apply_now=True)
    return {"ok": True, "message": "Merged cloud & local changes!" if merge_local else "Synced latest data from cloud!", "workspace": load_workspace(), "profile": prof, "wallpaper": wp}


def push_to_cloud() -> dict[str, Any]:
    token = ensure_fresh_token()
    sess = load_session()
    uid = (sess.get("user") or {}).get("id") or ""
    if not token or not uid:
        return {"ok": False, "message": "Sign in to push changes to Supabase cloud."}

    with STATE_LOCK:
        ws = load_workspace()
        prof = load_profile()
        payload = build_snapshot_payload(ws, uid)

    code, res = supabase_request(
        "POST", "/rest/v1/workspace_snapshots?on_conflict=user_id",
        token=token, body=payload, prefer="resolution=merge-duplicates,return=representation",
    )
    if not (200 <= code < 300):
        return {"ok": False, "message": _extract_error(res, "Failed to push to cloud.")}

    updated_at = res[0].get("updated_at") or "" if isinstance(res, list) and res else ""
    with STATE_LOCK:
        ws = load_workspace()
        ws["_local_dirty"] = False
        ws["_cloud_updated_at"] = updated_at or dt.datetime.now(dt.timezone.utc).isoformat()
        ws["_last_sync_at"] = dt.datetime.now().isoformat()
        _write_json(WORKSPACE_FILE, ws)

    try:
        fs, pp, att = ws.get("focus_stats_json") or {}, ws.get("profile_prefs_json") or {}, ws.get("attendance_json") or {}
        lb = {
            "user_id": uid,
            "display_name": prof.get("full_name") or (sess.get("user") or {}).get("email", "Student").split("@")[0],
            "college": prof.get("college") or pp.get("college") or "",
            "stream": prof.get("stream") or pp.get("stream") or "",
            "semester": int(prof.get("semester") or pp.get("semester") or 3),
            "section": prof.get("section") or pp.get("section") or "",
            "focus_today": int(fs.get("dailyMinutes") or 0),
            "focus_week": int(fs.get("weeklyMinutes") or 0),
            "streak_days": int(fs.get("streakDays") or 0),
            "readiness_score": min(100, int(fs.get("streakDays") or 0) * 6 + min(50, int(fs.get("dailyMinutes") or 0) // 3)),
            "attendance_pct": int(att.get("overallPercent") or 0) if isinstance(att, dict) else 0,
            "sgpa": compute_sgpa(ws.get("gpa_subjects_json") or []),
            "share_enabled": bool(prof.get("share_progress", True)),
        }
        supabase_request("POST", "/rest/v1/study_leaderboard?on_conflict=user_id", token=token, body=lb, prefer="resolution=merge-duplicates,return=minimal")
    except Exception:
        pass
    return {"ok": True, "message": "Synced to Supabase cloud!", "workspace": load_workspace()}


def _sync_after_login() -> dict[str, Any]:
    """Preserve any tasks/plans created before login by merging with cloud instead of wiping."""
    ws = load_workspace()
    if _has_local_workspace_data(ws) or ws.get("_local_dirty"):
        res = pull_from_cloud(merge_local=True)
        if res.get("ok"):
            pushed = push_to_cloud()
            if pushed.get("ok"):
                return pushed
        return res
    return pull_from_cloud(merge_local=False)


def smart_sync() -> dict[str, Any]:
    """Conflict-safe bidirectional sync: merges if BOTH phone and laptop changed."""
    token = ensure_fresh_token()
    uid = (load_session().get("user") or {}).get("id") or ""
    if not token or not uid:
        return {"ok": False, "message": "Offline mode — sign in to sync with cloud."}

    ws = load_workspace()
    local_dirty = bool(ws.get("_local_dirty"))
    local_ts = str(ws.get("_cloud_updated_at") or "")
    code, rows = supabase_request("GET", f"/rest/v1/workspace_snapshots?user_id=eq.{urllib.parse.quote(uid)}&select=updated_at", token=token)
    cloud_ts = rows[0].get("updated_at") or "" if (200 <= code < 300 and isinstance(rows, list) and rows) else ""

    if (local_dirty and cloud_ts and cloud_ts != local_ts) or (not local_ts and _has_local_workspace_data(ws)):
        pull_from_cloud(merge_local=True)
        return push_to_cloud()
    if local_dirty:
        return push_to_cloud()
    return pull_from_cloud(merge_local=False)


def schedule_debounced_push_and_wallpaper() -> None:
    global SYNC_TIMER
    with STATE_LOCK:
        if SYNC_TIMER is not None:
            SYNC_TIMER.cancel()
        def _run() -> None:
            try:
                apply_wallpaper_if_enabled(force=False, apply_now=True)
            except Exception:
                pass
            try:
                if load_session().get("access_token"):
                    smart_sync()
            except Exception:
                pass
        SYNC_TIMER = threading.Timer(0.5, _run)
        SYNC_TIMER.daemon = True
        SYNC_TIMER.start()


def local_ai_answer(prompt: str) -> str:
    q = (prompt or "").strip().lower()
    ws, prof = load_workspace(), load_profile()
    today = dt.date.today()
    open_tasks = sorted(
        [t for t in (ws.get("tasks_json") or []) if isinstance(t, dict) and not t.get("done")],
        key=lambda t: str(t.get("due") or "9999"),
    )
    exams = [t for t in open_tasks if str(t.get("kind") or "").lower() == "exam"]
    overdue = [t for t in open_tasks if (we._parse_date(t.get("due")) or today) < today]
    classes = we._classes_for_date(ws, today)
    fs = ws.get("focus_stats_json") or {}
    sgpa = compute_sgpa(ws.get("gpa_subjects_json") or [])
    sleep_min, sleeping, _ = we._compute_sleep_today(ws, today)

    if "viva" in q or "quiz" in q or "mcq" in q:
        topic = "Java OOP" if "java" in q else ("Operating Systems" if "os" in q else ("Data Structures" if "dsa" in q else ("DD&CO" if "dd" in q else "Core CS")))
        banks = {
            "Java OOP": [
                "**1.** Difference between `abstract class` and `interface` in Java 8+?",
                "**2.** Explain dynamic method dispatch with a short example.",
                "**3.** What is the difference between `throw` and `throws`?",
                "**MCQ:** Which keyword prevents method overriding? **A)** `static`  **B)** `final` ✓  **C)** `const`  **D)** `private`",
            ],
            "Operating Systems": [
                "**1.** State the 4 Coffman conditions required for a deadlock.",
                "**2.** Compare paging vs segmentation and explain TLB hit ratio.",
                "**3.** Explain Banker's Algorithm safety check steps.",
                "**MCQ:** Which scheduling algorithm suffers from starvation? **A)** Round Robin  **B)** FCFS  **C)** Priority ✓  **D)** FIFO",
            ],
            "Data Structures": [
                "**1.** Time complexity of BST search (average vs worst case)?",
                "**2.** Convert infix `A+(B*C)` to postfix using a stack.",
                "**3.** Difference between BFS and DFS with real applications.",
                "**MCQ:** Which traversal of a BST gives sorted order? **A)** Preorder  **B)** Postorder  **C)** Inorder ✓  **D)** Level-order",
            ],
            "DD&CO": [
                "**1.** Simplify using K-Map: don't-care conditions and prime implicants.",
                "**2.** Difference between Moore and Mealy finite state machines.",
                "**3.** Explain RISC vs CISC and pipelining hazards.",
                "**MCQ:** A 4:1 MUX needs how many select lines? **A)** 1  **B)** 2 ✓  **C)** 3  **D)** 4",
            ],
            "Core CS": [
                "**1.** Write a 2-minute summary of the topic you studied most recently.",
                "**2.** What is one edge case your lab program must handle?",
                "**3.** Convert the top 3 definitions into Flashcards for active recall.",
            ],
        }
        return f"### Quick Viva & MCQ Prep — {topic}\n\n" + "\n\n".join(banks[topic])

    if "formula" in q or "cheat" in q:
        return (
            "### Engineering Formula & Exam Cheat-Sheet\n\n"
            "- **VTU SGPA:** `Σ(Credit × GradePoint) / Σ(Credit)` (O=10, A+=9, A=8, B+=7, B=6, C=5, P=4)\n"
            "- **VTU SEE Needed (out of 100):** `max(35, (GradeCutoff - CIE) × 2)`\n"
            "- **OS Effective Access Time (TLB):** `α(t + m) + (1 - α)(t + 2m)`\n"
            "- **Attendance Safe Bunks (75%):** `floor((attended / 0.75) - total)`\n"
            "- **Big-O Quick Order:** `O(1) < O(log n) < O(n) < O(n log n) < O(n²) < O(2ⁿ)`"
        )

    if any(w in q for w in ("plan", "today", "schedule", "routine", "do next")):
        lines = [f"### Live Study Plan · {today.strftime('%A, %d %b')}"]
        if overdue:
            lines.append(f"**Clear {len(overdue)} overdue item(s) first:**")
            for t in overdue[:3]:
                lines.append(f"- {t.get('title')} *(due {t.get('due')})*")
        if classes:
            lines.append(f"**Today's classes ({len(classes)}):**")
            for c in classes[:5]:
                lines.append(f"- `{we._fmt_clock_min(int(c.get('start') or 0))}` {c.get('title')}{' **(Lab)**' if c.get('lab') else ''}")
        if open_tasks:
            lines.append(f"**Top Focus Block:** 50 min deep work on **{open_tasks[0].get('title')}** + 10 min break.")
        if sleep_min < 360 and not sleeping:
            lines.append(f"**Recovery Note:** Sleep logged today is **{we._fmt_duration(sleep_min)}** — add a 20m power nap or earlier sleep tonight.")
        return "\n\n".join(lines)

    if any(w in q for w in ("exam", "see", "test", "countdown", "prepare")):
        if not exams:
            return "No upcoming exams found. Add one in **Planner → + Add Task** with Kind = `Exam` to get countdown sprints!"
        lines = ["### Exam Countdown & Sprint Plan"]
        for ex in exams[:5]:
            d = we._parse_date(ex.get("due"))
            lines.append(f"- **{ex.get('title')}** — in **{(d - today).days if d else 0} days** (`{ex.get('due')}`)")
        lines.append(f"\n**3-Step Sprint for {exams[0].get('title')}:**\n1. Review Module 1–3 notes & past question papers in **Cloud PDFs**.\n2. Solve 2 high-weightage problems per module without notes.\n3. Turn weak formulas into **Flashcards**.")
        return "\n".join(lines)

    if any(w in q for w in ("gpa", "sgpa", "cgpa", "grade", "cie")):
        return (
            f"### Academic Snapshot\n- Current SGPA: **{sgpa:.2f}**\n"
            f"- Subjects tracked: **{len(ws.get('gpa_subjects_json') or [])}**\n\n"
            "Open **GPA & CIE** to enter CIE marks (/50) and view exact SEE marks needed per grade."
        )

    if any(w in q for w in ("sleep", "tired", "rest", "nap")):
        return (
            f"### Sleep & Energy Check\n- Sleep today: **{we._fmt_duration(sleep_min)}**{' *(sleeping now)*' if sleeping else ''}\n"
            f"- Focus today: **{int(fs.get('dailyMinutes') or 0)} min** · Streak: **{int(fs.get('streakDays') or 0)}d**\n\n"
            "Pair 7–8h sleep with a strict puzzle wake-up alarm for consistent morning focus."
        )

    # Live Cloud PDF search when signed in and prompt references notes/PDFs/subjects
    tok = ensure_fresh_token()
    if tok and any(w in q for w in ("pdf", "note", "paper", "mqp", "module", "syllabus", "book", "material", "find", "search", "java", "dsa", "os", "ddco", "math")):
        stop = {"find", "search", "pdf", "pdfs", "notes", "note", "for", "me", "the", "my", "in", "on", "of", "give", "show", "about", "book", "books", "material", "materials"}
        terms = [re.sub(r"[^a-zA-Z0-9 _-]", "", t).strip() for t in q.split() if t.strip("?!.,") not in stop]
        terms = [t for t in terms if len(t) >= 2]
        if terms:
            kw = urllib.parse.quote(f"*{terms[0]}*")
            c_doc, docs = supabase_request(
                "GET",
                f"/rest/v1/documents?or=(title.ilike.{kw},subject.ilike.{kw})&select=title,subject,status&order=created_at.desc&limit=6",
                token=tok, timeout=6,
            )
            if 200 <= c_doc < 300 and isinstance(docs, list) and docs:
                lines = [f"### Matching Cloud PDFs for `{terms[0]}`"]
                for doc in docs:
                    lines.append(f"- **{doc.get('title')}** — {doc.get('subject') or 'General'}")
                lines.append("\nOpen **Academics → Cloud PDFs** to download and view them directly.")
                return "\n".join(lines)

    return (
        f"Hi **{prof.get('full_name') or 'Student'}**! Built-in **Semestra AI** is ready (zero API key needed).\n\n"
        f"- **Open tasks:** {len(open_tasks)} ({len(overdue)} overdue)\n"
        f"- **Upcoming exams:** {len(exams)}\n"
        f"- **Focus today:** {int(fs.get('dailyMinutes') or 0)}m · **Streak:** {int(fs.get('streakDays') or 0)}d · **SGPA:** {sgpa:.2f}\n\n"
        "Try: **Find Java PDFs**, **Plan my day**, **Exam strategy**, **Java viva quiz**, **OS viva quiz**, or **Formula cheat-sheet**."
    )


def wallpaper_status_payload() -> dict[str, Any]:
    cfg = load_config()
    diag = we.diagnostics()
    return {
        "enabled": bool(cfg.get("auto_wallpaper", True)),
        "theme": cfg.get("wallpaper_theme", "slate"),
        "gutter": cfg.get("wallpaper_gutter", "left"),
        "left_px": int(cfg.get("wallpaper_left_px", 230)),
        "right_px": int(cfg.get("wallpaper_right_px", 30)),
        "top_px": int(cfg.get("wallpaper_top_px", 26)),
        "bottom_px": int(cfg.get("wallpaper_bottom_px", 64)),
        "done_days": int(cfg.get("wallpaper_done_days", 3)),
        "text_scale": cfg.get("wallpaper_text_scale", "normal"),
        "sections": cfg.get("wallpaper_sections") or we.DEFAULT_SECTIONS,
        "interval_min": int(cfg.get("wallpaper_interval_min", 15)),
        "path": str(we.WALLPAPER_PNG),
        "phone_path": str(we.PHONE_WALLPAPER_PNG),
        "exists": we.WALLPAPER_PNG.exists(),
        "themes": we.THEME_META,
        "last_result": LAST_WP_RESULT,
        **diag,
    }


def _find_edge_exe() -> str:
    for c in (
        r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
        r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
        r"C:\Program Files\Google\Chrome\Application\chrome.exe",
    ):
        if Path(c).exists():
            return c
    return ""


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt: str, *args: Any) -> None:
        return

    def _send_json(self, code: int, data: Any) -> None:
        raw = json.dumps(data, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(raw)

    def _read_body(self) -> dict[str, Any]:
        length = int(self.headers.get("Content-Length") or 0)
        if length <= 0:
            return {}
        try:
            return json.loads(self.rfile.read(min(length, 20 * 1024 * 1024)).decode("utf-8", errors="replace"))
        except Exception:
            return {}

    def _check_csrf(self) -> bool:
        if (self.headers.get("X-Semestra-Token") or "") != CSRF_TOKEN:
            self._send_json(403, {"ok": False, "message": "Forbidden: invalid local session token."})
            return False
        return True

    def do_GET(self) -> None:
        path = urllib.parse.urlparse(self.path).path
        if path in ("/", "/index.html"):
            html = (WEB_DIR / "index.html").read_text(encoding="utf-8").replace("__SEMESTRA_TOKEN_VALUE__", CSRF_TOKEN)
            raw = html.encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(raw)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(raw)
            return

        if path == "/auth/callback":
            cb_html = f"""<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><title>Semestra Sign-in</title>
<style>body{{margin:0;background:#0b1220;color:#f8fafc;font-family:'Segoe UI',sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh}}.card{{background:#111a2e;border:1px solid #263554;border-radius:16px;padding:28px 32px;max-width:420px;text-align:center}}h2{{margin:0 0 8px}}p{{color:#94a3b8;font-size:14px}}.ok{{color:#bceb78}}.err{{color:#ff7b7b}}</style>
</head><body><div class="card"><h2 id="st">Signing you in…</h2><p id="msg">Completing Semestra Desktop login.</p></div>
<script>
(async () => {{
  const hash = new URLSearchParams((location.hash || '').replace(/^#/, ''));
  const qs = new URLSearchParams(location.search || '');
  const err = hash.get('error_description') || qs.get('error_description') || hash.get('error') || qs.get('error');
  const set = (t, m, cls) => {{ const s = document.getElementById('st'); s.textContent = t; s.className = cls || ''; document.getElementById('msg').textContent = m; }};
  if (err) {{ set('Sign-in link error', err, 'err'); return; }}
  const access_token = hash.get('access_token') || qs.get('access_token') || '';
  const refresh_token = hash.get('refresh_token') || qs.get('refresh_token') || '';
  const expires_in = Number(hash.get('expires_in') || qs.get('expires_in') || 3600);
  const token_hash = qs.get('token_hash') || qs.get('token') || '';
  const type = qs.get('type') || 'magiclink';
  if (!access_token && !token_hash) {{ set('No sign-in token found', 'Return to Semestra Desktop and request a fresh link or paste the email link.', 'err'); return; }}
  const url = access_token ? '/api/auth/session' : '/api/auth/otp-verify';
  const body = access_token ? {{access_token, refresh_token, expires_in}} : {{token: location.href}};
  const r = await fetch(url, {{method:'POST', headers:{{'Content-Type':'application/json','X-Semestra-Token':'{CSRF_TOKEN}'}}, body: JSON.stringify(body)}});
  const d = await r.json();
  if (d.ok) {{ set('Signed in ✓', 'Redirecting to Semestra Desktop…', 'ok'); setTimeout(() => location.replace('/'), 600); }}
  else set('Sign-in failed', d.message || 'Link expired or invalid.', 'err');
}})();
</script></body></html>"""
            raw = cb_html.encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(raw)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(raw)
            return

        if path == "/api/wallpaper/image":
            if not we.WALLPAPER_PNG.exists():
                apply_wallpaper_if_enabled(force=True, apply_now=False)
            if not we.WALLPAPER_PNG.exists():
                self._send_json(404, {"ok": False}); return
            raw = we.WALLPAPER_PNG.read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "image/png")
            self.send_header("Content-Length", str(len(raw)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(raw)
            return

        if path == "/api/wallpaper/phone-image":
            we.export_phone_wallpaper(load_workspace(), profile=load_profile(), theme=load_config().get("wallpaper_theme", "slate"))
            raw = we.PHONE_WALLPAPER_PNG.read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "image/png")
            self.send_header("Content-Length", str(len(raw)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(raw)
            return

        if path == "/api/bootstrap":
            if not self._check_csrf(): return
            sess = load_session()
            user = sess.get("user") or {}
            self._send_json(200, {
                "ok": True,
                "signed_in": bool(sess.get("access_token") and user.get("id")),
                "user": {"id": user.get("id", ""), "email": user.get("email", "")},
                "profile": load_profile(),
                "workspace": load_workspace(),
                "config": load_config(),
                "wallpaper": wallpaper_status_payload(),
                "supabase_url": SUPABASE_URL,
                "edge_available": bool(_find_edge_exe()),
            })
            return

        if path == "/api/sync/version":
            if not self._check_csrf(): return
            ws = load_workspace()
            sess = load_session()
            local_mtime = WORKSPACE_FILE.stat().st_mtime if WORKSPACE_FILE.exists() else 0.0
            self._send_json(200, {
                "ok": True,
                "signed_in": bool(sess.get("access_token")),
                "cloud_updated_at": ws.get("_cloud_updated_at", ""),
                "last_sync_at": ws.get("_last_sync_at", ""),
                "local_dirty": bool(ws.get("_local_dirty")),
                "local_mtime": local_mtime,
            })
            return

        if path == "/api/diagnostics":
            if not self._check_csrf(): return
            code, _ = supabase_request("GET", "/auth/v1/settings", timeout=8)
            self._send_json(200, {
                "ok": True,
                "supabase_reachable": code == 200,
                "supabase_http": code,
                "edge_exe": _find_edge_exe(),
                "python_version": sys.version.split()[0],
                "wallpaper": wallpaper_status_payload(),
                "last_sync_at": load_workspace().get("_last_sync_at", ""),
                "local_dirty": bool(load_workspace().get("_local_dirty")),
            })
            return

        rel = path.lstrip("/")
        if ".." in rel or rel.startswith("/"):
            self._send_json(403, {"error": "forbidden"}); return
        fp = (WEB_DIR / rel).resolve()
        if str(fp).startswith(str(WEB_DIR.resolve())) and fp.is_file():
            ctype = mimetypes.guess_type(str(fp))[0] or "application/octet-stream"
            raw = fp.read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(raw)))
            self.send_header("Cache-Control", "no-store, no-cache, must-revalidate")
            self.send_header("Pragma", "no-cache")
            self.end_headers()
            self.wfile.write(raw)
            return
        self._send_json(404, {"error": "not found"})

    def do_POST(self) -> None:
        if not self._check_csrf(): return
        path = urllib.parse.urlparse(self.path).path
        body = self._read_body()

        if path == "/api/auth/login":
            code, res = supabase_request("POST", "/auth/v1/token?grant_type=password",
                                         body={"email": str(body.get("email") or "").strip(), "password": str(body.get("password") or "")})
            if 200 <= code < 300 and isinstance(res, dict) and res.get("access_token"):
                sess = {"access_token": res["access_token"], "refresh_token": res.get("refresh_token") or "",
                        "expires_at": time.time() + float(res.get("expires_in") or 3600), "user": res.get("user") or {}}
                _write_json(SESSION_FILE, sess)
                sync_res = _sync_after_login()
                self._send_json(200, {"ok": True, "message": "Signed in & synced from cloud!", "user": sess["user"],
                                      "profile": load_profile(), "workspace": load_workspace(), "sync": sync_res, "wallpaper": wallpaper_status_payload()})
            else:
                self._send_json(400, {"ok": False, "message": _extract_error(res, "Invalid email or password.")})
            return

        if path == "/api/auth/register":
            email, password = str(body.get("email") or "").strip(), str(body.get("password") or "")
            meta = {k: str(body.get(k) or "").strip() for k in ("full_name", "phone", "college", "usn", "section")}
            code, res = supabase_request("POST", "/auth/v1/signup", body={"email": email, "password": password, "data": meta})
            if 200 <= code < 300 and isinstance(res, dict):
                if res.get("access_token"):
                    sess = {"access_token": res["access_token"], "refresh_token": res.get("refresh_token") or "",
                            "expires_at": time.time() + float(res.get("expires_in") or 3600), "user": res.get("user") or {}}
                    _write_json(SESSION_FILE, sess)
                    uid = (sess["user"] or {}).get("id") or ""
                    if uid:
                        supabase_request("POST", "/rest/v1/profiles?on_conflict=id", token=sess["access_token"],
                                         body={"id": uid, "email": email, **meta}, prefer="resolution=merge-duplicates,return=minimal")
                    sync_res = _sync_after_login()
                    self._send_json(200, {"ok": True, "signed_in": True, "message": "Account created & signed in!", "user": sess["user"],
                                          "profile": load_profile(), "workspace": load_workspace(), "sync": sync_res, "wallpaper": wallpaper_status_payload()})
                else:
                    self._send_json(200, {"ok": True, "signed_in": False, "message": "Check your email to verify, then sign in."})
            else:
                self._send_json(400, {"ok": False, "message": _extract_error(res, "Registration failed.")})
            return

        if path == "/api/auth/logout":
            if SESSION_FILE.exists():
                SESSION_FILE.unlink()
            self._send_json(200, {"ok": True, "message": "Signed out."})
            return

        if path == "/api/auth/session":
            access_tok = str(body.get("access_token") or "").strip()
            refresh_tok = str(body.get("refresh_token") or "").strip()
            expires_in = float(body.get("expires_in") or 3600)
            if not access_tok:
                self._send_json(400, {"ok": False, "message": "Missing access token."}); return
            ucode, ures = supabase_request("GET", "/auth/v1/user", token=access_tok)
            if not (200 <= ucode < 300 and isinstance(ures, dict) and ures.get("id")):
                self._send_json(400, {"ok": False, "message": _extract_error(ures, "Session token expired or invalid.")}); return
            sess = {"access_token": access_tok, "refresh_token": refresh_tok,
                    "expires_at": time.time() + expires_in, "user": ures}
            _write_json(SESSION_FILE, sess)
            sync_res = _sync_after_login()
            self._send_json(200, {"ok": True, "message": "Signed in & synced!", "user": ures,
                                  "profile": load_profile(), "workspace": load_workspace(), "sync": sync_res, "wallpaper": wallpaper_status_payload()})
            return

        if path == "/api/auth/otp-send":
            email = str(body.get("email") or "").strip()
            redirect = urllib.parse.quote("http://127.0.0.1:47821/auth/callback", safe="")
            code, res = supabase_request("POST", f"/auth/v1/otp?redirect_to={redirect}", body={"email": email, "create_user": True})
            if 200 <= code < 300:
                self._send_json(200, {"ok": True, "message": f"Email sent to {email}! Enter the 6-digit OTP or paste the Gmail/redirect link."})
            else:
                self._send_json(400, {"ok": False, "message": _extract_error(res, "Could not send sign-in email.")})
            return

        if path == "/api/auth/otp-verify":
            email = str(body.get("email") or "").strip()
            raw_val = str(body.get("token") or "").strip()
            if not raw_val:
                self._send_json(400, {"ok": False, "message": "Enter the 6-digit OTP or paste the sign-in link from Gmail."}); return
            # Case 1: User pasted a URL (Gmail magic link OR redirected #access_token URL)
            if "access_token=" in raw_val or "token=" in raw_val or "token_hash=" in raw_val:
                parsed = urllib.parse.urlparse(raw_val)
                q = urllib.parse.parse_qs(parsed.query)
                h = urllib.parse.parse_qs(parsed.fragment)
                acc = (h.get("access_token") or q.get("access_token") or [""])[0]
                ref = (h.get("refresh_token") or q.get("refresh_token") or [""])[0]
                exp = float((h.get("expires_in") or q.get("expires_in") or [3600])[0])
                if acc:
                    ucode, ures = supabase_request("GET", "/auth/v1/user", token=acc)
                    if 200 <= ucode < 300 and isinstance(ures, dict) and ures.get("id"):
                        sess = {"access_token": acc, "refresh_token": ref, "expires_at": time.time() + exp, "user": ures}
                        _write_json(SESSION_FILE, sess)
                        sync_res = _sync_after_login()
                        self._send_json(200, {"ok": True, "message": "Signed in via link & synced!", "user": ures,
                                              "profile": load_profile(), "workspace": load_workspace(), "sync": sync_res, "wallpaper": wallpaper_status_payload()})
                        return
                    self._send_json(400, {"ok": False, "message": _extract_error(ures, "Link token expired or invalid. Request a fresh email.")}); return
                tok_hash = (q.get("token_hash") or q.get("token") or [""])[0]
                vtype = (q.get("type") or ["magiclink"])[0]
                if tok_hash:
                    vbody: dict[str, Any] = {"token_hash": tok_hash, "type": vtype}
                    code, res = supabase_request("POST", "/auth/v1/verify", body=vbody)
                    if not (200 <= code < 300 and isinstance(res, dict) and res.get("access_token")) and email:
                        code, res = supabase_request("POST", "/auth/v1/verify", body={"email": email, "token": tok_hash, "type": vtype})
                else:
                    code, res = 400, {"message": "Could not find a token in that link."}
            else:
                # Case 2: 6-8 digit numeric OTP code
                code, res = supabase_request("POST", "/auth/v1/verify", body={"email": email, "token": raw_val, "type": "email"})
                if not (200 <= code < 300 and isinstance(res, dict) and res.get("access_token")):
                    code, res = supabase_request("POST", "/auth/v1/verify", body={"email": email, "token": raw_val, "type": "magiclink"})
            if 200 <= code < 300 and isinstance(res, dict) and res.get("access_token"):
                sess = {"access_token": res["access_token"], "refresh_token": res.get("refresh_token") or "",
                        "expires_at": time.time() + float(res.get("expires_in") or 3600), "user": res.get("user") or {}}
                _write_json(SESSION_FILE, sess)
                sync_res = _sync_after_login()
                self._send_json(200, {"ok": True, "message": "Signed in & synced!", "user": sess["user"],
                                      "profile": load_profile(), "workspace": load_workspace(), "sync": sync_res, "wallpaper": wallpaper_status_payload()})
            else:
                self._send_json(400, {"ok": False, "message": _extract_error(res, "Invalid or expired OTP / link.")})
            return

        if path == "/api/sync/smart":
            self._send_json(200, smart_sync()); return
        if path == "/api/sync/pull":
            self._send_json(200, pull_from_cloud(merge_local=False)); return
        if path == "/api/sync/push":
            self._send_json(200, push_to_cloud()); return

        if path == "/api/workspace/save":
            incoming = body.get("workspace")
            if not isinstance(incoming, dict):
                self._send_json(400, {"ok": False, "message": "Invalid workspace payload."}); return
            with STATE_LOCK:
                ws = load_workspace()
                prev_pp = ws.get("profile_prefs_json") if isinstance(ws.get("profile_prefs_json"), dict) else {}
                prev_dead = [str(x) for x in (prev_pp.get("deleted_ids") or []) if x]
                prev_ids = {
                    str(x.get("id")) for list_k in ("tasks_json", "cards_json", "alarms_json", "habits_json", "schedules_json")
                    for x in (ws.get(list_k) or []) if isinstance(x, dict) and x.get("id")
                }
                for k, v in incoming.items():
                    if not k.startswith("_"):
                        ws[k] = v
                new_ids = {
                    str(x.get("id")) for list_k in ("tasks_json", "cards_json", "alarms_json", "habits_json", "schedules_json")
                    for x in (ws.get(list_k) or []) if isinstance(x, dict) and x.get("id")
                }
                removed = [rid for rid in (prev_ids - new_ids) if rid]
                pp = ws.get("profile_prefs_json") if isinstance(ws.get("profile_prefs_json"), dict) else {}
                in_dead = [str(x) for x in (pp.get("deleted_ids") or []) if x]
                if prev_dead or in_dead or removed:
                    dead = list(dict.fromkeys([*prev_dead, *in_dead, *removed]))[-400:]
                    pp["deleted_ids"] = dead
                    ws["profile_prefs_json"] = pp
                ws["_local_dirty"] = True
                _write_json(WORKSPACE_FILE, ws)
            schedule_debounced_push_and_wallpaper()
            self._send_json(200, {"ok": True, "workspace": load_workspace()})
            return

        if path == "/api/profile/save":
            prof = body.get("profile") or {}
            token = ensure_fresh_token()
            uid = (load_session().get("user") or {}).get("id") or ""
            if token and uid:
                row = dict(prof); row["id"] = uid
                code, res = supabase_request("POST", "/rest/v1/profiles?on_conflict=id", token=token, body=row, prefer="resolution=merge-duplicates,return=representation")
                if not (200 <= code < 300):
                    self._send_json(400, {"ok": False, "message": _extract_error(res, "Profile update failed.")}); return
                if isinstance(res, list) and res:
                    prof = res[0]
            _write_json(PROFILE_FILE, prof)
            schedule_debounced_push_and_wallpaper()
            self._send_json(200, {"ok": True, "profile": prof, "message": "Profile saved!"})
            return

        if path == "/api/documents/download":
            doc_id = str(body.get("document_id") or "")
            title = str(body.get("title") or "document").strip()
            token = ensure_fresh_token()
            code, res = supabase_request("POST", "/functions/v1/download-document", token=token, body={"document_id": doc_id})
            url = (res.get("url") or res.get("downloadUrl")) if isinstance(res, dict) else ""
            if not (200 <= code < 300 and url):
                self._send_json(200, {"ok": False, "message": _extract_error(res, "Could not obtain signed download URL.")}); return
            try:
                DOWNLOADS_DIR.mkdir(parents=True, exist_ok=True)
                safe = "".join(ch if ch.isalnum() or ch in "._- " else "_" for ch in title)[:80].strip() or "document"
                if not safe.lower().endswith(".pdf"):
                    safe += ".pdf"
                dest = DOWNLOADS_DIR / safe
                urllib.request.urlretrieve(url, dest)
                try: os.startfile(str(dest))
                except Exception: pass
                self._send_json(200, {"ok": True, "path": str(dest), "url": url, "message": f"Saved & opened: {dest.name}"})
            except Exception as e:
                self._send_json(200, {"ok": True, "url": url, "message": f"Opening in browser (save failed: {e})"})
            return

        if path == "/api/documents/upload":
            token = ensure_fresh_token()
            if not token:
                self._send_json(200, {"ok": False, "message": "Sign in first to upload PDFs."}); return
            try:
                raw_bytes = base64.b64decode(str(body.get("base64") or ""))
            except Exception:
                self._send_json(200, {"ok": False, "message": "Invalid file encoding."}); return
            if not raw_bytes or len(raw_bytes) > 10 * 1024 * 1024:
                self._send_json(200, {"ok": False, "message": "PDF must be between 1 byte and 10 MB."}); return
            if not raw_bytes.startswith(b"%PDF-"):
                self._send_json(200, {"ok": False, "message": "Selected file is not a valid PDF."}); return
            fname = str(body.get("file_name") or "material.pdf").strip()
            title = str(body.get("title") or fname).strip()
            subject = str(body.get("subject") or "").strip()
            desc = str(body.get("description") or "").strip()
            contribute = bool(body.get("contribute"))
            c1, r1 = supabase_request("POST", "/functions/v1/create-upload", token=token, body={
                "file_name": fname, "content_type": "application/pdf",
                "file_size": len(raw_bytes), "visibility": "private",
            })
            if not (200 <= c1 < 300 and isinstance(r1, dict) and r1.get("upload_url")):
                self._send_json(200, {"ok": False, "message": _extract_error(r1, "Failed to get upload URL.")}); return
            try:
                put_req = urllib.request.Request(r1["upload_url"], data=raw_bytes, headers={"Content-Type": "application/pdf"}, method="PUT")
                with urllib.request.urlopen(put_req, timeout=60) as put_resp:
                    if not (200 <= put_resp.status < 300):
                        self._send_json(200, {"ok": False, "message": f"Storage upload failed ({put_resp.status})."}); return
            except Exception as e:
                self._send_json(200, {"ok": False, "message": f"Storage upload error: {e}"}); return
            c2, r2 = supabase_request("POST", "/functions/v1/complete-upload", token=token, body={
                "file_key": r1["file_key"], "title": title, "description": desc,
                "subject": subject, "visibility": "private", "contribute": contribute,
            })
            if 200 <= c2 < 300:
                self._send_json(200, {"ok": True, "data": r2, "message": "Submitted for review!" if contribute else "Uploaded to your Cloud PDFs!"})
            else:
                self._send_json(200, {"ok": False, "message": _extract_error(r2, "Metadata registration failed.")})
            return

        if path == "/api/supabase/proxy":
            token = ensure_fresh_token()
            method = str(body.get("method") or "GET").upper()
            sp = str(body.get("path") or "")
            if not sp.startswith(("/rest/v1/", "/functions/v1/")):
                self._send_json(400, {"ok": False, "message": "Disallowed proxy path."}); return
            code, res = supabase_request(method, sp, token=token, body=body.get("body"), prefer=str(body.get("prefer") or ""))
            self._send_json(200, {"ok": 200 <= code < 300, "status": code, "data": res, "message": "" if 200 <= code < 300 else _extract_error(res)})
            return

        if path == "/api/config/save":
            cfg = load_config()
            for k in ("auto_sync_on_open", "auto_wallpaper", "wallpaper_theme", "wallpaper_gutter",
                      "wallpaper_left_px", "wallpaper_right_px", "wallpaper_top_px", "wallpaper_bottom_px",
                      "wallpaper_done_days", "wallpaper_text_scale", "wallpaper_sections", "wallpaper_interval_min", "ui_theme"):
                if k in body:
                    cfg[k] = body[k]
            _write_json(CONFIG_FILE, cfg)
            self._send_json(200, {"ok": True, "config": cfg, "wallpaper": wallpaper_status_payload()})
            return

        if path == "/api/wallpaper/apply":
            res = apply_wallpaper_if_enabled(force=True, apply_now=True)
            self._send_json(200, {**res, "status": wallpaper_status_payload()}); return

        if path == "/api/wallpaper/preview":
            res = apply_wallpaper_if_enabled(force=True, apply_now=False)
            self._send_json(200, {**res, "status": wallpaper_status_payload()}); return

        if path == "/api/wallpaper/phone-export":
            res = we.export_phone_wallpaper(load_workspace(), profile=load_profile(), theme=load_config().get("wallpaper_theme", "slate"))
            self._send_json(200, {**res, "status": wallpaper_status_payload()}); return

        if path == "/api/wallpaper/restore":
            res = we.restore_original_wallpaper()
            self._send_json(200, {**res, "status": wallpaper_status_payload()}); return

        if path == "/api/wallpaper/startup":
            res = we.set_startup_enabled(bool(body.get("enabled")))
            self._send_json(200, {**res, "status": wallpaper_status_payload()}); return

        if path == "/api/wallpaper/open-folder":
            we.ensure_data_dir()
            try:
                os.startfile(str(we.DATA_DIR))
                self._send_json(200, {"ok": True})
            except Exception as e:
                self._send_json(400, {"ok": False, "message": str(e)})
            return

        if path == "/api/widget/open":
            try:
                runner = we.find_pythonw()
                subprocess.Popen([runner, str(APP_DIR / "task_widget.py")], cwd=str(APP_DIR))
                self._send_json(200, {"ok": True, "message": "Desktop Task Widget opened!"})
            except Exception as e:
                self._send_json(400, {"ok": False, "message": str(e)})
            return

        if path == "/api/ai/ask":
            self._send_json(200, {"ok": True, "answer": local_ai_answer(str(body.get("prompt") or ""))}); return

        self._send_json(404, {"ok": False, "message": "Unknown endpoint."})


def _background_loop() -> None:
    last_wp, last_sync = time.time(), time.time()
    last_date = dt.date.today()
    last_overdue_sig: tuple[tuple[str, bool], ...] = ()
    while True:
        time.sleep(4)
        cfg = load_config()
        now_dt = dt.datetime.now()
        now = time.time()
        ws_now = load_workspace()
        cur_sig = tuple(
            (str(t.get("id") or ""), we._is_task_overdue(t, now_dt)[0])
            for t in (ws_now.get("tasks_json") or []) if isinstance(t, dict) and not t.get("done")
        )
        day_rolled = now_dt.date() != last_date
        overdue_flipped = bool(last_overdue_sig) and cur_sig != last_overdue_sig
        last_date = now_dt.date()
        last_overdue_sig = cur_sig
        if cfg.get("auto_wallpaper", True) and (day_rolled or overdue_flipped or (now - last_wp >= max(5, int(cfg.get("wallpaper_interval_min", 15))) * 60)):
            last_wp = now
            try: apply_wallpaper_if_enabled(force=False, apply_now=True)
            except Exception: pass
        if load_session().get("access_token") and (now - last_sync >= 4):
            last_sync = now
            try:
                token = ensure_fresh_token()
                uid = (load_session().get("user") or {}).get("id") or ""
                if token and uid:
                    ws = load_workspace()
                    if ws.get("_local_dirty"):
                        push_to_cloud()
                    else:
                        code, rows = supabase_request(
                            "GET",
                            f"/rest/v1/workspace_snapshots?user_id=eq.{urllib.parse.quote(uid)}&select=updated_at",
                            token=token,
                            timeout=8,
                        )
                        if 200 <= code < 300 and isinstance(rows, list) and rows:
                            cloud_ts = rows[0].get("updated_at") or ""
                            if cloud_ts and cloud_ts != (ws.get("_cloud_updated_at") or ""):
                                pull_from_cloud(merge_local=False)
            except Exception:
                pass


def _pick_port() -> int:
    for p in (47821, 47822, 47823, 0):
        try:
            with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
                s.bind(("127.0.0.1", p))
                return s.getsockname()[1]
        except OSError:
            continue
    return 0


def _launch_app_window(url: str) -> None:
    edge = _find_edge_exe()
    if edge:
        try:
            subprocess.Popen([
                edge, f"--app={url}", "--start-maximized", "--window-size=1280,760",
                f"--user-data-dir={DATA_DIR / 'edge_app'}",
                "--no-first-run", "--disable-features=TranslateUI",
            ])
            return
        except Exception:
            pass
    webbrowser.open(url)


def _is_already_running(port: int) -> bool:
    try:
        req = urllib.request.Request(f"http://127.0.0.1:{port}/api/bootstrap", headers={"X-Semestra-Token": CSRF_TOKEN})
        with urllib.request.urlopen(req, timeout=1.5) as resp:
            return resp.status == 200
    except Exception:
        return False


def main() -> None:
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    we.ensure_brand_ico()

    # Reuse existing running backend so reopening shortcut never mismatches tokens
    if _is_already_running(47821):
        if "--no-browser" not in sys.argv:
            _launch_app_window("http://127.0.0.1:47821/")
        return

    def _startup_sync() -> None:
        cfg = load_config()
        if cfg.get("auto_sync_on_open", True) and load_session().get("access_token"):
            try: smart_sync()
            except Exception: pass
        if cfg.get("auto_wallpaper", True):
            try: apply_wallpaper_if_enabled(force=False, apply_now=True)
            except Exception: pass

    threading.Thread(target=_startup_sync, daemon=True).start()
    threading.Thread(target=_background_loop, daemon=True).start()

    port = _pick_port()
    server = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    url = f"http://127.0.0.1:{port}/"
    print(f"Semestra Desktop running at {url}")

    if "--no-browser" not in sys.argv:
        _launch_app_window(url)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
