"""
Semestra PC Desktop & Phone Wallpaper Engine (Pro Edition)
- Fixes Windows 11 Spotlight (`IrisService`) auto-overwrite by switching BackgroundType=0 (Picture)
  and backing up/restoring the exact original wallpaper & mode.
- Supports 4 themes (Slate, Indigo, AMOLED, Light), icon-safe gutter, section toggles,
  text scale (compact/normal/large), and direct 1080x2400 Phone Wallpaper PNG export.
"""
from __future__ import annotations

import ctypes
import datetime as dt
import json
import os
import shutil
import sys
import winreg
from pathlib import Path
from typing import Any

from PIL import Image, ImageDraw, ImageFilter, ImageFont

APP_DIR = Path(__file__).resolve().parent
DATA_DIR = Path(os.environ.get("LOCALAPPDATA", str(Path.home()))) / "Semestra"
WALLPAPER_PNG = DATA_DIR / "semestra_wallpaper.png"
PHONE_WALLPAPER_PNG = DATA_DIR / "semestra_phone_wallpaper.png"
BACKUP_META = DATA_DIR / "original_wallpaper.json"
WORKSPACE_FILE = DATA_DIR / "workspace.json"
CONFIG_FILE = DATA_DIR / "desktop_config.json"
BRAND_ICON = APP_DIR / "web" / "brand.png"
BRAND_ICO = APP_DIR / "web" / "brand.ico"
STARTUP_DIR = Path(os.environ.get("APPDATA", "")) / "Microsoft" / "Windows" / "Start Menu" / "Programs" / "Startup"
STARTUP_VBS = STARTUP_DIR / "SemestraWallpaperAutoRefresh.vbs"
FONTS_DIR = Path(os.environ.get("WINDIR", r"C:\Windows")) / "Fonts"

THEMES: dict[str, dict[str, tuple[int, ...]]] = {
    "slate": {
        "bg_top": (11, 18, 32), "bg_bot": (20, 30, 48),
        "card": (26, 36, 56, 232), "card_alt": (32, 44, 68, 235),
        "border": (56, 72, 102, 175), "ink": (248, 250, 252), "muted": (148, 163, 184),
        "accent": (99, 102, 241), "lime": (188, 235, 120), "coral": (251, 113, 133),
        "amber": (251, 191, 36), "glow1": (79, 70, 229, 52), "glow2": (163, 230, 53, 30),
        "bar_bg": (42, 54, 78),
    },
    "indigo": {
        "bg_top": (15, 16, 53), "bg_bot": (30, 27, 75),
        "card": (41, 38, 98, 222), "card_alt": (50, 46, 116, 228),
        "border": (129, 140, 248, 128), "ink": (255, 255, 255), "muted": (199, 210, 254),
        "accent": (129, 140, 248), "lime": (190, 242, 100), "coral": (252, 165, 165),
        "amber": (253, 224, 71), "glow1": (129, 140, 248, 60), "glow2": (190, 242, 100, 32),
        "bar_bg": (67, 56, 202),
    },
    "amoled": {
        "bg_top": (0, 0, 0), "bg_bot": (10, 10, 12),
        "card": (17, 17, 21, 244), "card_alt": (24, 24, 28, 246),
        "border": (46, 46, 54, 200), "ink": (250, 250, 250), "muted": (161, 161, 170),
        "accent": (163, 230, 53), "lime": (188, 235, 120), "coral": (248, 113, 113),
        "amber": (250, 204, 21), "glow1": (163, 230, 53, 28), "glow2": (99, 102, 241, 26),
        "bar_bg": (39, 39, 42),
    },
    "light": {
        "bg_top": (244, 247, 254), "bg_bot": (229, 235, 250),
        "card": (255, 255, 255, 246), "card_alt": (241, 245, 255, 248),
        "border": (203, 213, 225, 225), "ink": (15, 23, 42), "muted": (71, 85, 105),
        "accent": (79, 70, 229), "lime": (22, 163, 74), "coral": (220, 38, 38),
        "amber": (217, 119, 6), "glow1": (99, 102, 241, 26), "glow2": (16, 185, 129, 22),
        "bar_bg": (226, 232, 240),
    },
    "aurora": {
        "bg_top": (6, 24, 30), "bg_bot": (10, 42, 46),
        "card": (14, 42, 50, 230), "card_alt": (20, 56, 65, 234),
        "border": (45, 212, 191, 95), "ink": (240, 253, 250), "muted": (153, 246, 228),
        "accent": (45, 212, 191), "lime": (134, 239, 172), "coral": (253, 164, 175),
        "amber": (253, 224, 71), "glow1": (20, 184, 166, 64), "glow2": (56, 189, 248, 42),
        "bar_bg": (19, 78, 74),
    },
    "sunset": {
        "bg_top": (32, 14, 24), "bg_bot": (54, 22, 32),
        "card": (50, 26, 38, 232), "card_alt": (64, 33, 47, 235),
        "border": (251, 146, 60, 105), "ink": (255, 247, 237), "muted": (253, 186, 116),
        "accent": (251, 146, 60), "lime": (253, 224, 71), "coral": (251, 113, 133),
        "amber": (251, 191, 36), "glow1": (249, 115, 22, 62), "glow2": (244, 63, 94, 44),
        "bar_bg": (87, 36, 48),
    },
    "cyber": {
        "bg_top": (12, 7, 28), "bg_bot": (26, 11, 46),
        "card": (24, 14, 48, 236), "card_alt": (34, 20, 64, 238),
        "border": (232, 121, 249, 110), "ink": (250, 245, 255), "muted": (216, 180, 254),
        "accent": (34, 211, 238), "lime": (56, 255, 196), "coral": (244, 114, 182),
        "amber": (250, 204, 21), "glow1": (217, 70, 239, 58), "glow2": (34, 211, 238, 46),
        "bar_bg": (59, 24, 96),
    },
    "forest": {
        "bg_top": (12, 26, 18), "bg_bot": (20, 42, 29),
        "card": (24, 46, 33, 232), "card_alt": (31, 58, 42, 235),
        "border": (110, 168, 128, 115), "ink": (240, 253, 244), "muted": (187, 217, 197),
        "accent": (74, 222, 128), "lime": (217, 249, 157), "coral": (252, 165, 165),
        "amber": (253, 224, 71), "glow1": (34, 197, 94, 46), "glow2": (190, 242, 100, 28),
        "bar_bg": (40, 72, 52),
    },
    "ocean": {
        "bg_top": (7, 20, 42), "bg_bot": (12, 38, 72),
        "card": (16, 40, 74, 232), "card_alt": (22, 52, 92, 235),
        "border": (56, 189, 248, 105), "ink": (240, 249, 255), "muted": (147, 197, 253),
        "accent": (56, 189, 248), "lime": (103, 232, 249), "coral": (251, 113, 133),
        "amber": (251, 191, 36), "glow1": (14, 165, 233, 62), "glow2": (59, 130, 246, 44),
        "bar_bg": (30, 64, 112),
    },
    "rose": {
        "bg_top": (28, 14, 26), "bg_bot": (48, 22, 42),
        "card": (44, 24, 40, 232), "card_alt": (58, 32, 52, 235),
        "border": (244, 114, 182, 105), "ink": (255, 241, 242), "muted": (251, 207, 232),
        "accent": (244, 114, 182), "lime": (254, 215, 170), "coral": (251, 113, 133),
        "amber": (253, 224, 71), "glow1": (236, 72, 153, 52), "glow2": (251, 146, 60, 32),
        "bar_bg": (80, 38, 66),
    },
}

THEME_META: list[dict[str, str]] = [
    {"id": "slate", "name": "Midnight Slate", "swatch": "linear-gradient(135deg,#0b1220,#334155,#bceb78)"},
    {"id": "indigo", "name": "Deep Indigo", "swatch": "linear-gradient(135deg,#0f1035,#4338ca,#bef264)"},
    {"id": "amoled", "name": "Obsidian Lime", "swatch": "linear-gradient(135deg,#000000,#18181b,#a3e635)"},
    {"id": "light", "name": "Minimal Light", "swatch": "linear-gradient(135deg,#f8fafc,#e0e7ff,#4f46e5)"},
    {"id": "aurora", "name": "Aurora Teal", "swatch": "linear-gradient(135deg,#06181e,#0f766e,#2dd4bf)"},
    {"id": "sunset", "name": "Sunset Amber", "swatch": "linear-gradient(135deg,#200e18,#9a3412,#fb923c)"},
    {"id": "cyber", "name": "Cyber Neon", "swatch": "linear-gradient(135deg,#0c071c,#7e22ce,#22d3ee)"},
    {"id": "forest", "name": "Forest Sage", "swatch": "linear-gradient(135deg,#0c1a12,#166534,#d9f99d)"},
    {"id": "ocean", "name": "Oceanic Blue", "swatch": "linear-gradient(135deg,#07142a,#0369a1,#38bdf8)"},
    {"id": "rose", "name": "Rose Quartz", "swatch": "linear-gradient(135deg,#1c0e1a,#9d174d,#f472b6)"},
]

DEFAULT_SECTIONS = {"pending": True, "future": True, "schedule": True, "pulse": True}


def ensure_data_dir() -> None:
    DATA_DIR.mkdir(parents=True, exist_ok=True)


def find_pythonw() -> str:
    py = Path(sys.executable)
    pyw = py.with_name("pythonw.exe")
    if pyw.exists():
        return str(pyw)
    found = shutil.which("pythonw")
    if found:
        return found
    return str(py)


def get_screen_size() -> tuple[int, int]:
    try:
        user32 = ctypes.windll.user32
        try:
            user32.SetProcessDPIAware()
        except Exception:
            pass
        w = int(user32.GetSystemMetrics(0))
        h = int(user32.GetSystemMetrics(1))
        if w >= 800 and h >= 600:
            return w, h
    except Exception:
        pass
    return 1920, 1080


def load_font(candidates: list[str], size: float) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    for name in candidates:
        fp = FONTS_DIR / name
        if fp.exists():
            try:
                return ImageFont.truetype(str(fp), max(8, int(round(size))))
            except Exception:
                continue
    return ImageFont.load_default()


def _truncate(draw: ImageDraw.ImageDraw, text: str, font: Any, max_w: float) -> str:
    s = str(text or "").strip()
    if not s or draw.textlength(s, font=font) <= max_w:
        return s
    while len(s) > 1 and draw.textlength(s + "…", font=font) > max_w:
        s = s[:-1]
    return s.rstrip() + "…"


def _parse_date(raw: Any) -> dt.date | None:
    if not raw:
        return None
    try:
        return dt.date.fromisoformat(str(raw).strip()[:10])
    except Exception:
        return None


def _fmt_clock_min(minutes: int) -> str:
    m = max(0, int(minutes))
    h = (m // 60) % 24
    mm = m % 60
    return f"{h % 12 or 12:02d}:{mm:02d} {'AM' if h < 12 else 'PM'}"


def _fmt_duration(minutes: float) -> str:
    m = max(0, int(minutes))
    if m <= 0:
        return "0m"
    if m < 60:
        return f"{m}m"
    return f"{m // 60}h {m % 60}m"


def _compute_sleep_today(ws: dict[str, Any], today: dt.date) -> tuple[int, bool, str]:
    prefs = ws.get("profile_prefs_json") or {}
    sessions = prefs.get("sleep_sessions") or []
    active_ms = int(prefs.get("sleep_active_start_ms") or 0)
    today_str = today.isoformat()
    total_ms = sum(max(0, int(s.get("dur_ms") or 0)) for s in sessions if isinstance(s, dict) and s.get("date") == today_str)
    now_ms = int(dt.datetime.now().timestamp() * 1000)
    sleeping = active_ms > 0 and now_ms >= active_ms
    since = ""
    if sleeping:
        total_ms += now_ms - active_ms
        since = dt.datetime.fromtimestamp(active_ms / 1000).strftime("%I:%M %p")
    return total_ms // 60000, sleeping, since


def _is_holiday(ws: dict[str, Any], d: dt.date) -> bool:
    for h in (ws.get("holidays_json") or []):
        if not isinstance(h, dict):
            continue
        st, en = _parse_date(h.get("start")), _parse_date(h.get("end"))
        if st and en and st <= d <= en:
            return True
    return False


def _parse_time_hhmm(raw: Any) -> str:
    s = str(raw or "").strip()
    if len(s) >= 5 and s[2] == ":" and s[:2].isdigit() and s[3:5].isdigit():
        hh, mm = int(s[:2]), int(s[3:5])
        if 0 <= hh <= 23 and 0 <= mm <= 59:
            return f"{hh:02d}:{mm:02d}"
    return ""


def _is_task_overdue(t: dict[str, Any], now: dt.datetime) -> tuple[bool, str]:
    if t.get("done"):
        return False, ""
    due = _parse_date(t.get("due"))
    if due is None:
        return False, ""
    today = now.date()
    if due < today:
        return True, f"{(today - due).days}D LATE"
    if due == today:
        dt_str = _parse_time_hhmm(t.get("dueTime"))
        if dt_str and now.strftime("%H:%M") >= dt_str:
            return True, "TIME UP"
    return False, ""


def _classes_for_date(ws: dict[str, Any], d: dt.date) -> list[dict[str, Any]]:
    if _is_holiday(ws, d):
        return []
    tt = (ws.get("profile_prefs_json") or {}).get("timetable") or []
    day_idx = d.isoweekday()
    out = [slot for slot in tt if isinstance(slot, dict) and int(slot.get("day") or 0) == day_idx]
    out.sort(key=lambda o: int(o.get("start") or 0))
    return out


def _active_schedules(ws: dict[str, Any], now: dt.datetime) -> list[str]:
    out: list[str] = []
    day_bit = 1 << now.weekday()
    cur_min = now.hour * 60 + now.minute
    for s in (ws.get("schedules_json") or []):
        if not isinstance(s, dict) or not s.get("enabled"):
            continue
        days, start, end = int(s.get("days") or 0), int(s.get("start") or 0), int(s.get("end") or 0)
        if not (days & day_bit):
            continue
        if (start <= end and start <= cur_min < end) or (start > end and (cur_min >= start or cur_min < end)):
            out.append(str(s.get("name") or "Study"))
    return out


def _next_alarm_text(ws: dict[str, Any]) -> str:
    alarms = [a for a in (ws.get("alarms_json") or []) if isinstance(a, dict) and a.get("enabled")]
    if not alarms:
        return "None set"
    now = dt.datetime.now()
    best: tuple[dt.datetime, dict[str, Any]] | None = None
    for a in alarms:
        h, m, days = int(a.get("hour") or 0) % 24, int(a.get("minute") or 0) % 60, int(a.get("daysMask") or 0)
        for delta in range(0, 8):
            cand = (now + dt.timedelta(days=delta)).replace(hour=h, minute=m, second=0, microsecond=0)
            if cand <= now:
                continue
            if days == 0 or (days & (1 << cand.weekday())):
                if best is None or cand < best[0]:
                    best = (cand, a)
                break
    if not best:
        return "None upcoming"
    when, a = best
    day_lbl = "Today" if when.date() == now.date() else ("Tomorrow" if when.date() == now.date() + dt.timedelta(days=1) else when.strftime("%a"))
    return f"{day_lbl} {when.strftime('%I:%M %p')}{' · STRICT' if a.get('strict') else ''}"


def _draw_rounded(draw: ImageDraw.ImageDraw, box: tuple[float, float, float, float], r: float,
                  fill: tuple[int, ...], outline: tuple[int, ...] | None = None, width: int = 1) -> None:
    draw.rounded_rectangle(box, radius=r, fill=fill, outline=outline, width=width)


def _draw_badge(draw: ImageDraw.ImageDraw, right_x: float, y: float, text: str,
                color: tuple[int, ...], font: Any, scale: float) -> float:
    tw = draw.textlength(text, font=font)
    pad_x = 10 * scale
    bh = 22 * scale
    bw = tw + pad_x * 2
    _draw_rounded(draw, (right_x - bw, y, right_x, y + bh), 7 * scale,
                  (color[0], color[1], color[2], 48), outline=(color[0], color[1], color[2], 130), width=1)
    draw.text((right_x - bw + pad_x, y + 3.5 * scale), text, font=font, fill=color[:3])
    return bw


def _scale_factor(text_scale: str) -> float:
    return {"compact": 0.90, "large": 1.12}.get(str(text_scale or "normal").lower(), 1.0)


def render_wallpaper(ws: dict[str, Any], profile: dict[str, Any] | None = None,
                     theme: str = "slate", icon_gutter: str = "left",
                     sections: dict[str, bool] | None = None, text_scale: str = "normal",
                     left_px: int | None = None, right_px: int | None = None,
                     top_px: int | None = None, bottom_px: int | None = None,
                     done_days: int = 3,
                     width: int | None = None, height: int | None = None) -> Image.Image:
    ensure_data_dir()
    if not width or not height:
        width, height = get_screen_size()
    pal = THEMES.get(theme, THEMES["slate"])
    sec = dict(DEFAULT_SECTIONS)
    if isinstance(sections, dict):
        sec.update(sections)
    s = min(width / 1366.0, height / 768.0)
    ts = _scale_factor(text_scale)

    img = Image.new("RGBA", (width, height), pal["bg_top"] + (255,))
    grad = ImageDraw.Draw(img)
    r1, g1, b1 = pal["bg_top"]
    r2, g2, b2 = pal["bg_bot"]
    for y in range(height):
        t = y / max(1, height - 1)
        grad.line([(0, y), (width, y)], fill=(int(r1 + (r2 - r1) * t), int(g1 + (g2 - g1) * t), int(b1 + (b2 - b1) * t), 255))

    glow_layer = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow_layer)
    gd.ellipse((width * 0.65, -height * 0.28, width * 1.18, height * 0.52), fill=pal["glow1"])
    gd.ellipse((-width * 0.14, height * 0.50, width * 0.36, height * 1.25), fill=pal["glow2"])
    glow_layer = glow_layer.filter(ImageFilter.GaussianBlur(radius=max(20, int(90 * s))))
    img = Image.alpha_composite(img, glow_layer)

    overlay = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    d = ImageDraw.Draw(overlay)

    f_eyebrow = load_font(["segoeuib.ttf", "arialbd.ttf"], 11 * s * ts)
    f_title = load_font(["segoeuib.ttf", "arialbd.ttf"], 25 * s * ts)
    f_sub = load_font(["segoeui.ttf", "arial.ttf"], 12 * s * ts)
    f_kpi_val = load_font(["segoeuib.ttf", "arialbd.ttf"], 20 * s)
    f_kpi_lbl = load_font(["segoeuib.ttf", "arialbd.ttf"], 9 * s)
    f_sec = load_font(["segoeuib.ttf", "arialbd.ttf"], 11 * s * ts)
    f_item = load_font(["segoeuib.ttf", "arialbd.ttf"], 13 * s * ts)
    f_meta = load_font(["segoeui.ttf", "arial.ttf"], 11 * s * ts)
    f_mono = load_font(["consolab.ttf", "segoeuib.ttf"], 11 * s * ts)
    f_badge = load_font(["segoeuib.ttf", "arialbd.ttf"], 9.5 * s)

    base_pad = 30 * s
    if left_px is not None or right_px is not None:
        left_pad = max(16, int(left_px if left_px is not None else 30)) * s
        right_pad = max(16, int(right_px if right_px is not None else 30)) * s
    else:
        left_pad = (230 * s) if icon_gutter == "left" else base_pad
        right_pad = (230 * s) if icon_gutter == "right" else base_pad
    top_pad = max(14, int(top_px if top_px is not None else 26)) * s
    bot_pad = max(44, int(bottom_px if bottom_px is not None else 64)) * s

    now = dt.datetime.now()
    today = now.date()
    prefs = ws.get("profile_prefs_json") or {}
    prof = profile or {}
    college = prof.get("college") or prefs.get("college") or "Engineering Workspace"
    stream = prof.get("stream") or prefs.get("stream") or ""
    sem = prof.get("semester") or prefs.get("semester") or 3
    student_name = prof.get("full_name") or ""

    brand_x = left_pad
    if BRAND_ICON.exists():
        try:
            bi = Image.open(BRAND_ICON).convert("RGBA")
            sz = int(46 * s)
            bi = bi.resize((sz, sz), Image.Resampling.LANCZOS)
            mask = Image.new("L", (sz, sz), 0)
            ImageDraw.Draw(mask).rounded_rectangle((0, 0, sz, sz), radius=int(12 * s), fill=255)
            img.paste(bi, (int(brand_x), int(top_pad)), mask)
            brand_x += sz + 14 * s
        except Exception:
            pass

    d.text((brand_x, top_pad - 2 * s), f"SEMESTRA LIVE WALLPAPER  ·  UPDATED {now.strftime('%I:%M %p')}", font=f_eyebrow, fill=pal["lime"])
    d.text((brand_x, top_pad + 13 * s), now.strftime("%A, %d %B %Y"), font=f_title, fill=pal["ink"])
    subtitle = " · ".join([x for x in [student_name, college, stream, f"Sem {sem}" if sem else ""] if x])
    d.text((brand_x, top_pad + 44 * s), _truncate(d, subtitle, f_sub, (width - left_pad - right_pad) * 0.50), font=f_sub, fill=pal["muted"])

    all_tasks = [t for t in (ws.get("tasks_json") or []) if isinstance(t, dict) and not t.get("done")]
    all_tasks.sort(key=lambda t: (0 if _is_task_overdue(t, now)[0] else 1, str(t.get("due") or "9999-99-99"), str(t.get("dueTime") or "99:99"), 0 if t.get("priority") == "High" else 1))
    now_ms = int(now.timestamp() * 1000)
    keep_ms = max(0, int(done_days)) * 24 * 60 * 60 * 1000
    recent_done_college, recent_done_personal = [], []
    is_personal = lambda t: str(t.get("kind") or "").strip().lower() in ("personal", "life", "errand", "general")
    if keep_ms > 0:
        for t in (ws.get("tasks_json") or []):
            if isinstance(t, dict) and t.get("done"):
                dat = int(t.get("doneAt") or 0)
                if dat > 0 and (now_ms - dat) <= keep_ms:
                    (recent_done_personal if is_personal(t) else recent_done_college).append(t)
    personal_tasks, pending, future = [], [], []
    overdue_count = 0
    for t in all_tasks:
        due = _parse_date(t.get("due"))
        is_late, _ = _is_task_overdue(t, now)
        if is_late:
            overdue_count += 1
        if is_personal(t):
            personal_tasks.append(t)
        elif due is None or due <= today:
            pending.append(t)
        else:
            future.append(t)
    personal_tasks.extend(recent_done_personal)
    pending.extend(recent_done_college)

    fstats = ws.get("focus_stats_json") or {}
    focus_today = int(fstats.get("dailyMinutes") or 0)
    focus_goal = max(30, int(fstats.get("dailyGoal") or prof.get("daily_focus_goal") or 180))
    streak = int(fstats.get("streakDays") or 0)
    sleep_min, is_sleeping, sleep_since = _compute_sleep_today(ws, today)

    kpis = [
        (str(len(all_tasks)), "OPEN", pal["ink"]),
        (str(overdue_count), "OVERDUE", pal["coral"] if overdue_count > 0 else pal["lime"]),
        (f"{focus_today}m", f"FOCUS/{focus_goal}m", pal["lime"]),
        (f"{streak}d", "STREAK", pal["accent"]),
        (_fmt_duration(sleep_min), "SLEEPING" if is_sleeping else "SLEEP TODAY", pal["amber"] if is_sleeping else pal["ink"]),
    ]
    kw, kgap, kh = 104 * s, 8 * s, 58 * s
    kx = width - right_pad - (len(kpis) * kw + (len(kpis) - 1) * kgap)
    for val, lbl, col in kpis:
        _draw_rounded(d, (kx, top_pad, kx + kw, top_pad + kh), 12 * s, pal["card"], outline=pal["border"], width=1)
        f_val = f_kpi_val if len(val) <= 4 else load_font(["segoeuib.ttf", "arialbd.ttf"], 17 * s)
        d.text((kx + (kw - d.textlength(val, font=f_val)) / 2, top_pad + (8 if len(val) <= 4 else 11) * s), val, font=f_val, fill=col)
        d.text((kx + (kw - d.textlength(lbl, font=f_kpi_lbl)) / 2, top_pad + 36 * s), lbl, font=f_kpi_lbl, fill=pal["muted"])
        kx += kw + kgap

    grid_top = top_pad + 76 * s
    grid_h = height - grid_top - bot_pad
    total_w = width - left_pad - right_pad
    active_cols = [k for k in ("pending", "future", "right") if (k == "right" and (sec["schedule"] or sec["pulse"])) or (k != "right" and sec[k])]
    if not active_cols:
        active_cols = ["pending"]
    col_gap = 16 * s
    col_w = (total_w - col_gap * (len(active_cols) - 1)) / float(len(active_cols))
    col_x = {name: left_pad + idx * (col_w + col_gap) for idx, name in enumerate(active_cols)}
    row_step = 60 * s * min(1.08, ts)

    def _draw_task_row(x_left: float, ry_pos: float, w_col: float, t: dict[str, Any], badge_mode: str = "due") -> None:
        is_done = bool(t.get("done"))
        due = _parse_date(t.get("due"))
        due_time = _parse_time_hhmm(t.get("dueTime"))
        late, late_badge = _is_task_overdue(t, now)
        is_exam = str(t.get("kind") or "").lower() == "exam"
        red_solid = (239, 68, 68)
        red_title = (255, 118, 118)
        red_sub = (248, 160, 160)
        dot_col = pal["lime"] if is_done else (red_solid if late else (pal["coral"] if is_exam else (pal["lime"] if str(t.get("priority") or "").lower() == "high" else pal["accent"])))
        row_bg = (220, 38, 38, 38) if late else pal["card_alt"]
        row_out = (239, 68, 68, 200) if late else None
        _draw_rounded(d, (x_left + 12 * s, ry_pos, x_left + w_col - 12 * s, ry_pos + 52 * s), 11 * s, row_bg, outline=row_out, width=max(1, int(1.5 * s)) if late else 1)
        d.ellipse((x_left + 22 * s, ry_pos + 21 * s, x_left + 31 * s, ry_pos + 30 * s), fill=dot_col)
        if is_done:
            badge, bcol = "DONE", pal["lime"]
        elif late:
            badge, bcol = late_badge, red_solid
        elif due == today:
            badge, bcol = ("BY " + due_time if due_time else "TODAY"), pal["accent"]
        elif due is not None and due > today:
            days = (due - today).days
            badge = "TOMORROW" if days == 1 else f"IN {days}D"
            bcol = pal["coral"] if is_exam else pal["lime"]
        else:
            badge, bcol = "NO LIMIT", pal["accent"]
        bw = _draw_badge(d, x_left + w_col - 20 * s, ry_pos + 15 * s, badge, bcol, f_badge, s)
        tmax = w_col - bw - 68 * s
        shown_title = _truncate(d, t.get("title", "Task"), f_item, tmax)
        title_col = pal["muted"] if is_done else (red_title if late else pal["ink"])
        d.text((x_left + 40 * s, ry_pos + 10 * s), shown_title, font=f_item, fill=title_col)
        if is_done:
            tw = d.textlength(shown_title, font=f_item)
            ly = ry_pos + 18 * s
            d.line([(x_left + 40 * s, ly), (x_left + 40 * s + tw, ly)], fill=pal["muted"], width=max(1, int(2 * s)))
        parts = [str(t.get("kind") or "Task"), str(t.get("subjectCode") or "")]
        if late and due_time and due == today:
            parts.append(f"Ended {due_time} · Mark done")
        elif late:
            parts.append("Overdue · Mark done")
        elif due and due > today:
            parts.append(due.strftime("%a %d %b") + (f" {due_time}" if due_time else ""))
        else:
            if due_time:
                parts.append(f"Ends {due_time}")
            else:
                parts.append(str(t.get("priority") or ""))
        sub = ("Finished · " if is_done else "") + " · ".join([z for z in parts if z])
        d.text((x_left + 40 * s, ry_pos + 30 * s), _truncate(d, sub, f_meta, tmax), font=f_meta, fill=red_sub if late else pal["muted"])

    if "pending" in col_x:
        x = col_x["pending"]
        _draw_rounded(d, (x, grid_top, x + col_w, grid_top + grid_h), 18 * s, pal["card"], outline=pal["border"], width=1)
        d.text((x + 18 * s, grid_top + 16 * s), f"PERSONAL TASKS  ({len(personal_tasks)})", font=f_sec, fill=pal["lime"])
        ry = grid_top + 46 * s
        max_rows = max(3, int((grid_h - 68 * s) / row_step))
        if not personal_tasks:
            d.text((x + 18 * s, ry + 10 * s), "No personal tasks yet.", font=f_item, fill=pal["lime"])
            d.text((x + 18 * s, ry + 34 * s), "Add non-college tasks from Widget/App.", font=f_meta, fill=pal["muted"])
        else:
            for t in personal_tasks[:max_rows]:
                _draw_task_row(x, ry, col_w, t)
                ry += row_step
            if len(personal_tasks) > max_rows:
                d.text((x + 18 * s, grid_top + grid_h - 24 * s), f"+{len(personal_tasks) - max_rows} more personal", font=f_meta, fill=pal["muted"])

    if "future" in col_x:
        x = col_x["future"]
        _draw_rounded(d, (x, grid_top, x + col_w, grid_top + grid_h), 18 * s, pal["card"], outline=pal["border"], width=1)
        d.text((x + 18 * s, grid_top + 16 * s), f"FUTURE TASKS & EXAMS  ({len(future)})", font=f_sec, fill=pal["accent"])
        ry = grid_top + 46 * s
        next_exam = next((t for t in future if str(t.get("kind") or "").lower() == "exam"), None)
        if next_exam:
            ex_due = _parse_date(next_exam.get("due"))
            days_left = (ex_due - today).days if ex_due else 0
            _draw_rounded(d, (x + 12 * s, ry, x + col_w - 12 * s, ry + 68 * s), 12 * s,
                          (pal["accent"][0], pal["accent"][1], pal["accent"][2], 42),
                          outline=(pal["accent"][0], pal["accent"][1], pal["accent"][2], 140), width=1)
            d.text((x + 22 * s, ry + 8 * s), "NEXT EXAM COUNTDOWN", font=f_badge, fill=pal["lime"])
            bw = _draw_badge(d, x + col_w - 22 * s, ry + 22 * s, f"{days_left} DAYS", pal["lime"], f_badge, s)
            d.text((x + 22 * s, ry + 25 * s), _truncate(d, next_exam.get("title", "Exam"), f_item, col_w - bw - 54 * s), font=f_item, fill=pal["ink"])
            d.text((x + 22 * s, ry + 45 * s), ex_due.strftime("%a, %d %b %Y") if ex_due else "", font=f_meta, fill=pal["muted"])
            ry += 78 * s
        shown = [t for t in future if t is not next_exam]
        rem_rows = max(3, int((grid_top + grid_h - ry - 24 * s) / row_step))
        if not future:
            d.text((x + 18 * s, ry + 10 * s), "No future deadlines yet.", font=f_item, fill=pal["muted"])
        else:
            for t in shown[:rem_rows]:
                _draw_task_row(x, ry, col_w, t)
                ry += row_step
            if len(shown) > rem_rows:
                d.text((x + 18 * s, grid_top + grid_h - 24 * s), f"+{len(shown) - rem_rows} more upcoming", font=f_meta, fill=pal["muted"])

    if "right" in col_x:
        x = col_x["right"]
        mid_gap = 14 * s
        sched_h = int((grid_h - mid_gap) * 0.39) if sec["schedule"] else 0
        if sec["schedule"]:
            _draw_rounded(d, (x, grid_top, x + col_w, grid_top + sched_h), 18 * s, pal["card"], outline=pal["border"], width=1)
            sched_date = today + dt.timedelta(days=1) if now.hour >= 17 else today
            classes = _classes_for_date(ws, sched_date)
            if not classes:
                for delta in range(0, 7):
                    cand = today + dt.timedelta(days=delta)
                    c_list = _classes_for_date(ws, cand)
                    if c_list:
                        sched_date, classes = cand, c_list
                        break
            day_hdr = "TODAY'S SCHEDULE" if sched_date == today else ("TOMORROW'S SCHEDULE" if sched_date == today + dt.timedelta(days=1) else "NEXT CLASS DAY")
            d.text((x + 16 * s, grid_top + 13 * s), f"{day_hdr} · {sched_date.strftime('%a %d %b').upper()}", font=f_sec, fill=pal["lime"])
            f_sched_time = load_font(["consolab.ttf", "segoeuib.ttf", "arialbd.ttf"], 9.5 * s * ts)
            f_sched_item = load_font(["segoeuib.ttf", "arialbd.ttf"], 11 * s * ts)
            sy = grid_top + 38 * s
            cls_step = 31 * s * min(1.06, ts)
            max_cls = max(2, int((sched_h - 46 * s) / cls_step))
            if not classes:
                d.text((x + 16 * s, sy + 6 * s), "No classes scheduled.", font=f_sched_item, fill=pal["ink"])
                d.text((x + 16 * s, sy + 24 * s), "Open day for deep focus & revision.", font=f_meta, fill=pal["muted"])
            else:
                for slot in classes[:max_cls]:
                    is_lab = bool(slot.get("lab"))
                    _draw_rounded(d, (x + 12 * s, sy, x + col_w - 12 * s, sy + 26 * s), 7 * s, pal["card_alt"])
                    d.text((x + 18 * s, sy + 7 * s), _fmt_clock_min(int(slot.get("start") or 0)), font=f_sched_time, fill=pal["lime"] if is_lab else pal["accent"])
                    d.text((x + 84 * s, sy + 6 * s), _truncate(d, slot.get("title", "Class"), f_sched_item, col_w - 102 * s), font=f_sched_item, fill=pal["ink"])
                    sy += cls_step

        # Bottom (~61%): Today's Tasks & Pending (replacing Daily Pulse & Alarms)
        task_y = (grid_top + sched_h + mid_gap) if sec["schedule"] else grid_top
        task_h = (grid_top + grid_h) - task_y
        _draw_rounded(d, (x, task_y, x + col_w, task_y + task_h), 18 * s, pal["card"], outline=pal["border"], width=1)
        college_overdue = sum(1 for t in pending if not t.get("done") and (_parse_date(t.get("due")) or today) < today)
        d.text((x + 18 * s, task_y + 16 * s), f"TODAY'S TASKS & PENDING  ({len(pending)})", font=f_sec, fill=pal["coral"] if college_overdue > 0 else pal["lime"])
        ry = task_y + 46 * s
        max_pend = max(2, int((task_h - 62 * s) / row_step))
        if not pending:
            d.text((x + 18 * s, ry + 10 * s), "All caught up for today!", font=f_item, fill=pal["lime"])
            d.text((x + 18 * s, ry + 34 * s), "Zero overdue or pending college tasks.", font=f_meta, fill=pal["muted"])
        else:
            for t in pending[:max_pend]:
                _draw_task_row(x, ry, col_w, t)
                ry += row_step
            if len(pending) > max_pend:
                d.text((x + 18 * s, task_y + task_h - 22 * s), f"+{len(pending) - max_pend} more pending", font=f_meta, fill=pal["muted"])

    d.text((left_pad, height - bot_pad + 12 * s),
           f"Semestra Cloud Sync · {theme.title()} · {width}×{height} · Scale: {text_scale.title()}",
           font=f_meta, fill=pal["muted"])
    return Image.alpha_composite(img, overlay).convert("RGB")


def render_phone_wallpaper(ws: dict[str, Any], profile: dict[str, Any] | None = None,
                           theme: str = "slate") -> Image.Image:
    """Exports a vertical 1080×2400 lock-screen wallpaper directly from the laptop."""
    width, height = 1080, 2400
    pal = THEMES.get(theme, THEMES["slate"])
    s = 1.0
    img = Image.new("RGBA", (width, height), pal["bg_top"] + (255,))
    gd = ImageDraw.Draw(img)
    r1, g1, b1 = pal["bg_top"]
    r2, g2, b2 = pal["bg_bot"]
    for y in range(height):
        t = y / max(1, height - 1)
        gd.line([(0, y), (width, y)], fill=(int(r1 + (r2 - r1) * t), int(g1 + (g2 - g1) * t), int(b1 + (b2 - b1) * t), 255))
    glow = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    gl = ImageDraw.Draw(glow)
    gl.ellipse((width * 0.45, -180, width * 1.3, 620), fill=pal["glow1"])
    gl.ellipse((-260, height * 0.62, 520, height * 1.08), fill=pal["glow2"])
    img = Image.alpha_composite(img, glow.filter(ImageFilter.GaussianBlur(110)))

    ov = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    f_ey = load_font(["segoeuib.ttf"], 22)
    f_ti = load_font(["segoeuib.ttf"], 48)
    f_sub = load_font(["segoeui.ttf"], 24)
    f_it = load_font(["segoeuib.ttf"], 26)
    f_me = load_font(["segoeui.ttf"], 20)
    f_bg = load_font(["segoeuib.ttf"], 18)

    pad = 54
    cw = width - pad * 2
    y = int(height * 0.08)  # Positioned high above home-screen app icons
    now = dt.datetime.now()
    today = now.date()
    d.text((pad, y), f"SEMESTRA · {now.strftime('%I:%M %p')}", font=f_ey, fill=pal["lime"])
    y += 34
    d.text((pad, y), now.strftime("%a, %d %b %Y"), font=f_ti, fill=pal["ink"])
    y += 66
    tasks = [t for t in (ws.get("tasks_json") or []) if isinstance(t, dict) and not t.get("done")]
    tasks.sort(key=lambda t: (0 if _is_task_overdue(t, now)[0] else 1, str(t.get("due") or "9999"), str(t.get("dueTime") or "99:99")))
    pending = [t for t in tasks if not _parse_date(t.get("due")) or _parse_date(t.get("due")) <= today]
    future = [t for t in tasks if _parse_date(t.get("due")) and _parse_date(t.get("due")) > today]

    for title, items, col in [("PENDING & DUE TODAY", pending[:5], pal["coral"]), ("UPCOMING & EXAMS", future[:5], pal["lime"])]:
        ch = 72 + max(1, len(items)) * 68 + 20
        _draw_rounded(d, (pad, y, pad + cw, y + ch), 28, pal["card"], outline=pal["border"], width=2)
        d.text((pad + 28, y + 26), f"{title} ({len(items)})", font=f_ey, fill=col)
        ry = y + 74
        if not items:
            d.text((pad + 28, ry), "Nothing scheduled here.", font=f_sub, fill=pal["muted"])
        for t in items:
            due = _parse_date(t.get("due"))
            due_time = _parse_time_hhmm(t.get("dueTime"))
            late, late_badge = _is_task_overdue(t, now)
            tag = late_badge if late else (("BY " + due_time if due_time else "TODAY") if due == today else (f"{(due - today).days}D" if due else "NO LIMIT"))
            t_col = (239, 68, 68) if late else col
            bw = _draw_badge(d, pad + cw - 28, ry + 8, tag, t_col, f_bg, 1.45)
            d.text((pad + 28, ry), _truncate(d, t.get("title", "Task"), f_it, cw - bw - 82), font=f_it, fill=(255, 118, 118) if late else pal["ink"])
            sub_txt = f"{t.get('kind', 'Task')} · {t.get('due', '')}{' ' + due_time if due_time else ''}" + (" · Mark done" if late else "")
            d.text((pad + 28, ry + 32), sub_txt, font=f_me, fill=(248, 160, 160) if late else pal["muted"])
            ry += 68
        y += ch + 28

    classes = _classes_for_date(ws, today) or _classes_for_date(ws, today + dt.timedelta(days=1))
    ch = 72 + max(1, len(classes[:5])) * 54 + 20
    _draw_rounded(d, (pad, y, pad + cw, y + ch), 28, pal["card"], outline=pal["border"], width=2)
    d.text((pad + 28, y + 26), "SCHEDULE", font=f_ey, fill=pal["accent"])
    ry = y + 74
    for slot in (classes[:5] or [{"start": 0, "title": "No classes scheduled"}]):
        txt = slot["title"] if slot.get("start") == 0 and slot["title"].startswith("No ") else f"{_fmt_clock_min(int(slot.get('start') or 0))}  {slot.get('title')}"
        d.text((pad + 28, ry), _truncate(d, txt, f_it, cw - 56), font=f_it, fill=pal["lime"] if slot.get("lab") else pal["ink"])
        ry += 54
    return Image.alpha_composite(img, ov).convert("RGB")


def _get_windows_wallpaper_state() -> dict[str, Any]:
    wp, bg_type = "", None
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"Control Panel\Desktop", 0, winreg.KEY_READ) as k:
            wp = str(winreg.QueryValueEx(k, "Wallpaper")[0] or "")
    except Exception:
        pass
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\Explorer\Wallpapers", 0, winreg.KEY_READ) as k:
            bg_type = int(winreg.QueryValueEx(k, "BackgroundType")[0])
    except Exception:
        pass
    return {"path": wp, "background_type": bg_type, "is_spotlight": "irisservice" in wp.lower() or bg_type == 3}


def diagnostics() -> dict[str, Any]:
    w, h = get_screen_size()
    st = _get_windows_wallpaper_state()
    return {
        "screen_width": w,
        "screen_height": h,
        "current_windows_wallpaper": st["path"],
        "background_type": st["background_type"],
        "is_spotlight": st["is_spotlight"],
        "backup_exists": BACKUP_META.exists(),
        "startup_enabled": is_startup_enabled(),
        "pythonw_path": find_pythonw(),
        "ico_exists": BRAND_ICO.exists(),
    }


def backup_original_wallpaper() -> None:
    ensure_data_dir()
    if BACKUP_META.exists():
        return
    st = _get_windows_wallpaper_state()
    cur = st["path"]
    if not cur or Path(cur).resolve() == WALLPAPER_PNG.resolve():
        return
    saved_copy = ""
    src = Path(cur)
    if src.exists() and src.is_file():
        dst = DATA_DIR / f"original_wallpaper_backup{src.suffix or '.jpg'}"
        try:
            shutil.copy2(src, dst)
            saved_copy = str(dst)
        except Exception:
            pass
    BACKUP_META.write_text(json.dumps({
        "original_path": cur,
        "backup_copy": saved_copy,
        "background_type": st["background_type"],
    }, indent=2), encoding="utf-8")


def apply_windows_wallpaper(image_path: Path, background_type: int = 0) -> tuple[bool, str]:
    abs_path = str(image_path.resolve())
    # Switch Windows 11 out of Spotlight mode (BackgroundType=3) -> Picture mode (0)
    try:
        with winreg.CreateKey(winreg.HKEY_CURRENT_USER, r"Software\Microsoft\Windows\CurrentVersion\Explorer\Wallpapers") as k:
            winreg.SetValueEx(k, "BackgroundType", 0, winreg.REG_DWORD, int(background_type))
    except Exception:
        pass
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"Control Panel\Desktop", 0, winreg.KEY_SET_VALUE) as k:
            winreg.SetValueEx(k, "WallpaperStyle", 0, winreg.REG_SZ, "10")  # Fill
            winreg.SetValueEx(k, "TileWallpaper", 0, winreg.REG_SZ, "0")
    except Exception:
        pass

    SPI_SETDESKWALLPAPER = 20
    FLAGS = 0x01 | 0x02
    try:
        ok = bool(ctypes.windll.user32.SystemParametersInfoW(SPI_SETDESKWALLPAPER, 0, abs_path, FLAGS))
        if ok:
            return True, f"Desktop wallpaper applied ({abs_path})"
        bmp_path = DATA_DIR / "semestra_wallpaper.bmp"
        Image.open(image_path).convert("RGB").save(bmp_path, "BMP")
        if ctypes.windll.user32.SystemParametersInfoW(SPI_SETDESKWALLPAPER, 0, str(bmp_path.resolve()), FLAGS):
            return True, f"Desktop wallpaper applied via BMP fallback ({bmp_path})"
        return False, "Windows rejected SystemParametersInfoW (policy lock)."
    except Exception as e:
        return False, f"Failed to set wallpaper: {e}"


def generate_and_apply(ws: dict[str, Any], profile: dict[str, Any] | None = None,
                       theme: str = "slate", icon_gutter: str = "left",
                       sections: dict[str, bool] | None = None, text_scale: str = "normal",
                       left_px: int | None = None, right_px: int | None = None,
                       top_px: int | None = None, bottom_px: int | None = None,
                       done_days: int = 3,
                       apply_now: bool = True) -> dict[str, Any]:
    ensure_data_dir()
    if apply_now:
        backup_original_wallpaper()
    w, h = get_screen_size()
    img = render_wallpaper(ws, profile=profile, theme=theme, icon_gutter=icon_gutter,
                           sections=sections, text_scale=text_scale,
                           left_px=left_px, right_px=right_px, top_px=top_px, bottom_px=bottom_px,
                           done_days=done_days, width=w, height=h)
    img.save(WALLPAPER_PNG, "PNG", optimize=True)
    ok, msg = True, f"Rendered preview ({w}×{h})."
    if apply_now:
        # Windows 10/11 caches wallpapers by file path — alternate between _a and _b
        # so SystemParametersInfoW ALWAYS forces an immediate visual desktop repaint.
        cur = _get_windows_wallpaper_state().get("path", "")
        wp_a = DATA_DIR / "semestra_wallpaper_a.png"
        wp_b = DATA_DIR / "semestra_wallpaper_b.png"
        target_wp = wp_b if str(wp_a).lower() in cur.lower() else wp_a
        img.save(target_wp, "PNG", optimize=True)
        ok, msg = apply_windows_wallpaper(target_wp, background_type=0)
    return {"ok": ok, "message": msg, "path": str(WALLPAPER_PNG), "width": w, "height": h, "theme": theme, "updated_at": dt.datetime.now().isoformat()}


def export_phone_wallpaper(ws: dict[str, Any], profile: dict[str, Any] | None = None, theme: str = "slate") -> dict[str, Any]:
    ensure_data_dir()
    img = render_phone_wallpaper(ws, profile=profile, theme=theme)
    img.save(PHONE_WALLPAPER_PNG, "PNG", optimize=True)
    return {"ok": True, "path": str(PHONE_WALLPAPER_PNG), "width": 1080, "height": 2400, "message": "Phone wallpaper PNG saved!"}


def restore_original_wallpaper() -> dict[str, Any]:
    if not BACKUP_META.exists():
        return {"ok": False, "message": "No original wallpaper backup saved yet."}
    try:
        meta = json.loads(BACKUP_META.read_text(encoding="utf-8"))
        target = meta.get("backup_copy") or meta.get("original_path") or ""
        bg_type = int(meta.get("background_type") if meta.get("background_type") is not None else 0)
        if not target or not Path(target).exists():
            return {"ok": False, "message": f"Original wallpaper file not found: {target}"}
        ok, msg = apply_windows_wallpaper(Path(target), background_type=bg_type)
        return {"ok": ok, "message": "Original wallpaper & Windows mode restored!" if ok else msg}
    except Exception as e:
        return {"ok": False, "message": str(e)}


def ensure_brand_ico() -> bool:
    if not BRAND_ICON.exists():
        return False
    try:
        im = Image.open(BRAND_ICON).convert("RGBA")
        im.save(BRAND_ICO, format="ICO", sizes=[(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
        return True
    except Exception:
        return False


def is_startup_enabled() -> bool:
    return STARTUP_VBS.exists()


def set_startup_enabled(enabled: bool) -> dict[str, Any]:
    try:
        if enabled:
            STARTUP_DIR.mkdir(parents=True, exist_ok=True)
            runner = find_pythonw()
            script = str(Path(__file__).resolve())
            vbs = (
                'Set WshShell = CreateObject("WScript.Shell")\n'
                f'WshShell.Run """{runner}"" ""{script}"" --refresh", 0, False\n'
            )
            STARTUP_VBS.write_text(vbs, encoding="utf-8")
            return {"ok": True, "enabled": True, "message": f"Auto-refresh on Windows login enabled ({Path(runner).name})!"}
        else:
            if STARTUP_VBS.exists():
                STARTUP_VBS.unlink()
            return {"ok": True, "enabled": False, "message": "Auto-refresh on Windows login disabled."}
    except Exception as e:
        return {"ok": False, "enabled": is_startup_enabled(), "message": str(e)}


def _load_json(path: Path, default: Any) -> Any:
    try:
        if path.exists():
            return json.loads(path.read_text(encoding="utf-8"))
    except Exception:
        pass
    return default


def main() -> None:
    if "--make-ico" in sys.argv:
        print("ICO_OK:", ensure_brand_ico(), str(BRAND_ICO))
        return
    if "--diagnostics" in sys.argv:
        print(json.dumps(diagnostics(), indent=2))
        return
    if "--refresh" in sys.argv or "--preview" in sys.argv:
        cfg = _load_json(CONFIG_FILE, {})
        ws = _load_json(WORKSPACE_FILE, {})
        prof = _load_json(DATA_DIR / "profile.json", {})
        res = generate_and_apply(
            ws, profile=prof,
            theme=cfg.get("wallpaper_theme", "slate"),
            icon_gutter=cfg.get("wallpaper_gutter", "left"),
            sections=cfg.get("wallpaper_sections"),
            text_scale=cfg.get("wallpaper_text_scale", "normal"),
            left_px=cfg.get("wallpaper_left_px", 230),
            right_px=cfg.get("wallpaper_right_px", 30),
            top_px=cfg.get("wallpaper_top_px", 26),
            bottom_px=cfg.get("wallpaper_bottom_px", 64),
            done_days=cfg.get("wallpaper_done_days", 3),
            apply_now=("--preview" not in sys.argv),
        )
        print(json.dumps(res, indent=2))


if __name__ == "__main__":
    main()
