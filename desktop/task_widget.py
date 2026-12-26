"""
Semestra Desktop Floating Quick-Task Widget
- Add Today's, Tomorrow's, Future, or Exam tasks straight from your Windows desktop.
- Immediately updates your PC desktop wallpaper (<0.5s) & syncs to Supabase cloud!
- Check off pending tasks directly from the widget.
- Cycle all 10 wallpaper themes with 1 click right on the widget.
"""
from __future__ import annotations

import datetime as dt
import json
import os
import subprocess
import sys
import threading
import time
import tkinter as tk
import urllib.request
import uuid
from pathlib import Path
from typing import Any

APP_DIR = Path(__file__).resolve().parent
sys.path.insert(0, str(APP_DIR))
import wallpaper_engine as we

DATA_DIR = we.DATA_DIR
WORKSPACE_FILE = we.WORKSPACE_FILE
CONFIG_FILE = we.CONFIG_FILE
PROFILE_FILE = DATA_DIR / "profile.json"
TOKEN_FILE = DATA_DIR / "local_token.txt"
POS_FILE = DATA_DIR / "widget_pos.json"

BG = "#0f172a"
CARD = "#172238"
CARD_ALT = "#1f2e4a"
BORDER = "#2a3b5c"
INK = "#f8fafc"
MUTED = "#94a3b8"
LIME = "#bceb78"
LIME_INK = "#0f172a"
ACCENT = "#6366f1"
CORAL = "#fb7185"
RED = "#ef4444"
RED_BG = "#3b1520"
RED_TITLE = "#ff7b7b"


def _parse_time_hhmm(raw: str) -> str:
    s = str(raw or "").strip()
    if len(s) >= 5 and s[2] == ":" and s[:2].isdigit() and s[3:5].isdigit():
        hh, mm = int(s[:2]), int(s[3:5])
        if 0 <= hh <= 23 and 0 <= mm <= 59:
            return f"{hh:02d}:{mm:02d}"
    return ""


def _is_task_overdue(t: dict[str, Any], now: dt.datetime) -> tuple[bool, str]:
    if t.get("done"):
        return False, ""
    due_str = str(t.get("due") or "").strip()
    if not due_str:
        return False, ""
    try:
        d = dt.date.fromisoformat(due_str[:10])
    except Exception:
        return False, ""
    today = now.date()
    if d < today:
        return True, f"{(today - d).days}d LATE"
    if d == today:
        due_time = _parse_time_hhmm(t.get("dueTime") or "")
        if due_time and now.strftime("%H:%M") >= due_time:
            return True, "TIME UP"
    return False, ""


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


def _sync_via_server_or_disk(ws: dict[str, Any]) -> None:
    """If Semestra Desktop server is running, push via /api/workspace/save; else save & refresh wallpaper directly."""
    used_server = False
    if TOKEN_FILE.exists():
        tok = TOKEN_FILE.read_text(encoding="utf-8").strip()
        try:
            req = urllib.request.Request(
                "http://127.0.0.1:47821/api/workspace/save",
                data=json.dumps({"workspace": ws}).encode("utf-8"),
                headers={"Content-Type": "application/json", "X-Semestra-Token": tok},
                method="POST",
            )
            with urllib.request.urlopen(req, timeout=1.5) as resp:
                used_server = resp.status == 200
        except Exception:
            used_server = False

    if not used_server:
        lock_path = WORKSPACE_FILE.with_suffix(".lock")
        fd = None
        for _ in range(10):
            try:
                fd = os.open(str(lock_path), os.O_CREAT | os.O_EXCL | os.O_WRONLY)
                break
            except FileExistsError:
                time.sleep(0.08)
        try:
            ws["_local_dirty"] = True
            _write_json(WORKSPACE_FILE, ws)
        finally:
            if fd is not None:
                os.close(fd)
                try:
                    lock_path.unlink()
                except OSError:
                    pass

    # ALWAYS refresh wallpaper immediately so the desktop reflects changes RIGHT AWAY!
    cfg = _read_json(CONFIG_FILE, {})
    prof = _read_json(PROFILE_FILE, {})
    we.generate_and_apply(
        ws,
        profile=prof,
        theme=cfg.get("wallpaper_theme", "slate"),
        icon_gutter=cfg.get("wallpaper_gutter", "left"),
        sections=cfg.get("wallpaper_sections"),
        text_scale=cfg.get("wallpaper_text_scale", "normal"),
        left_px=cfg.get("wallpaper_left_px", 230),
        right_px=cfg.get("wallpaper_right_px", 30),
        top_px=cfg.get("wallpaper_top_px", 26),
        bottom_px=cfg.get("wallpaper_bottom_px", 64),
        done_days=cfg.get("wallpaper_done_days", 3),
        apply_now=True,
    )


class SemestraTaskWidget:
    def __init__(self, root: tk.Tk) -> None:
        self.root = root
        self.root.title("Semestra Quick Tasks")
        self.root.overrideredirect(True)
        self.root.configure(bg=BORDER)
        self.root.attributes("-alpha", 0.96)
        self.pinned = False
        self.root.attributes("-topmost", False)

        self.width = 330
        self.height = 420
        self._place_initial()

        self.mode = "today"  # today | tomorrow | +3d | exam | custom
        self.category = "college"  # college | personal
        self.last_mtime = 0.0
        self._drag_x = 0
        self._drag_y = 0

        self.shell = tk.Frame(root, bg=BG, padx=12, pady=10)
        self.shell.pack(fill="both", expand=True, padx=1, pady=1)

        # Top lime accent line
        tk.Frame(self.shell, bg=LIME, height=3).pack(fill="x", pady=(0, 8))

        # Draggable Header
        hdr = tk.Frame(self.shell, bg=BG)
        hdr.pack(fill="x")
        hdr.bind("<ButtonPress-1>", self._start_drag)
        hdr.bind("<B1-Motion>", self._do_drag)

        title = tk.Label(hdr, text="Semestra · Quick Tasks", bg=BG, fg=INK, font=("Segoe UI", 10, "bold"))
        title.pack(side="left")
        title.bind("<ButtonPress-1>", self._start_drag)
        title.bind("<B1-Motion>", self._do_drag)

        self._hdr_btn(hdr, "×", self.root.destroy, CORAL)
        self._hdr_btn(hdr, "↗", self._open_main_app, MUTED)
        self._hdr_btn(hdr, "◈", self._cycle_theme, LIME)
        self.pin_btn = self._hdr_btn(hdr, "📌", self._toggle_pin, MUTED)

        # Status line
        self.status_lbl = tk.Label(self.shell, text="Instant wallpaper sync ready", bg=BG, fg=MUTED, font=("Segoe UI", 8))
        self.status_lbl.pack(anchor="w", pady=(2, 8))

        # Input row
        inp_frame = tk.Frame(self.shell, bg=BG)
        inp_frame.pack(fill="x")
        self.entry = tk.Entry(
            inp_frame, bg=CARD, fg=INK, insertbackground=LIME,
            relief="flat", font=("Segoe UI", 10), highlightthickness=1,
            highlightbackground=BORDER, highlightcolor=ACCENT,
        )
        self.entry.pack(side="left", fill="x", expand=True, ipady=6, padx=(0, 6))
        self.entry.bind("<Return>", lambda e: self._add_task())

        add_btn = tk.Button(
            inp_frame, text="+ Add", bg=LIME, fg=LIME_INK, relief="flat",
            font=("Segoe UI", 9, "bold"), cursor="hand2", padx=10, pady=5,
            activebackground="#a3e635", activeforeground=LIME_INK,
            command=self._add_task,
        )
        add_btn.pack(side="right")

        # Category + Date mode chips
        cat_row = tk.Frame(self.shell, bg=BG)
        cat_row.pack(fill="x", pady=(6, 2))
        self.cat_btns: dict[str, tk.Button] = {}
        for ck, clbl in [("college", "🎓 College"), ("personal", "🏠 Personal (Non-College)")]:
            cb = tk.Button(
                cat_row, text=clbl, relief="flat", font=("Segoe UI", 8, "bold"),
                cursor="hand2", padx=8, pady=3, command=lambda k=ck: self._set_category(k),
            )
            cb.pack(side="left", padx=(0, 6))
            self.cat_btns[ck] = cb
        self._set_category("college")

        self.chip_row = tk.Frame(self.shell, bg=BG)
        self.chip_row.pack(fill="x", pady=(4, 4))
        self.mode_btns: dict[str, tk.Button] = {}
        for key, lbl in [("today", "Today"), ("tomorrow", "Tmrw"), ("+3d", "+3d"), ("exam", "Exam"), ("custom", "Date"), ("none", "No Date")]:
            b = tk.Button(
                self.chip_row, text=lbl, relief="flat", font=("Segoe UI", 8, "bold"),
                cursor="hand2", padx=6, pady=3, command=lambda k=key: self._set_mode(k),
            )
            b.pack(side="left", padx=(0, 3))
            self.mode_btns[key] = b

        # Optional custom date input
        self.date_row = tk.Frame(self.shell, bg=BG)
        tk.Label(self.date_row, text="Due (YYYY-MM-DD):", bg=BG, fg=MUTED, font=("Segoe UI", 8)).pack(side="left")
        self.custom_date = tk.Entry(
            self.date_row, bg=CARD, fg=INK, insertbackground=LIME,
            relief="flat", font=("Segoe UI", 9), width=12,
            highlightthickness=1, highlightbackground=BORDER,
        )
        self.custom_date.insert(0, (dt.date.today() + dt.timedelta(days=2)).isoformat())
        self.custom_date.pack(side="left", padx=6, ipady=2)

        # Optional end time (HH:MM, 24h) — when passed, task turns RED until marked Done
        self.time_row = tk.Frame(self.shell, bg=BG)
        tk.Label(self.time_row, text="End time (HH:MM, optional):", bg=BG, fg=MUTED, font=("Segoe UI", 8)).pack(side="left")
        self.custom_time = tk.Entry(
            self.time_row, bg=CARD, fg=INK, insertbackground=LIME,
            relief="flat", font=("Segoe UI", 9), width=7,
            highlightthickness=1, highlightbackground=BORDER,
        )
        self.custom_time.pack(side="left", padx=6, ipady=2)
        self.custom_time.bind("<Return>", lambda e: self._add_task())

        self._set_mode("today")

        # Divider
        tk.Frame(self.shell, bg=BORDER, height=1).pack(fill="x", pady=(8, 6))

        # Bottom action bar: Undo last done + open full Task Planner
        bot_bar = tk.Frame(self.shell, bg=BG)
        bot_bar.pack(side="bottom", fill="x", pady=(6, 0))
        self.undo_btn = tk.Button(
            bot_bar, text="↶ Undo", bg=CARD, fg=MUTED, relief="flat",
            font=("Segoe UI", 8, "bold"), cursor="hand2", padx=8, pady=6,
            activebackground=CARD_ALT, activeforeground=INK,
            command=self._undo_last_done,
        )
        self.undo_btn.pack(side="right", padx=(6, 0))
        manage_btn = tk.Button(
            bot_bar, text="Manage All Tasks in App ↗", bg=CARD_ALT, fg=LIME,
            relief="flat", font=("Segoe UI", 8, "bold"), cursor="hand2", pady=6,
            activebackground=ACCENT, activeforeground="#ffffff",
            command=self._open_planner_in_app,
        )
        manage_btn.pack(side="left", fill="x", expand=True)

        # Scrollable task list container (shows ALL open tasks, not capped at 6)
        self.list_lbl = tk.Label(self.shell, text="TODAY & UPCOMING", bg=BG, fg=LIME, font=("Segoe UI", 8, "bold"))
        self.list_lbl.pack(anchor="w", pady=(0, 4))
        list_outer = tk.Frame(self.shell, bg=BG)
        list_outer.pack(fill="both", expand=True)
        self.list_canvas = tk.Canvas(list_outer, bg=BG, highlightthickness=0, bd=0)
        self.list_canvas.pack(side="left", fill="both", expand=True)
        self.list_frame = tk.Frame(self.list_canvas, bg=BG)
        self._canvas_win = self.list_canvas.create_window((0, 0), window=self.list_frame, anchor="nw")
        self.list_frame.bind("<Configure>", lambda e: self.list_canvas.configure(scrollregion=self.list_canvas.bbox("all")))
        self.list_canvas.bind("<Configure>", lambda e: self.list_canvas.itemconfigure(self._canvas_win, width=e.width))
        self.list_canvas.bind("<Enter>", lambda e: self.list_canvas.bind_all("<MouseWheel>", self._on_mousewheel))
        self.list_canvas.bind("<Leave>", lambda e: self.list_canvas.unbind_all("<MouseWheel>"))
        self._last_done_id = ""

        self.refresh_tasks()
        self._last_wp_date = dt.date.today()
        self._last_wp_ts = time.time()
        self._last_overdue_sig = self._overdue_signature()
        self._wp_busy = False
        self._refresh_wallpaper_async("Wallpaper synced ✓")
        self._watch_file()

    def _hdr_btn(self, parent: tk.Frame, txt: str, cmd: Any, color: str) -> tk.Button:
        b = tk.Button(
            parent, text=txt, bg=BG, fg=color, relief="flat",
            activebackground=CARD_ALT, activeforeground=INK,
            font=("Segoe UI", 9, "bold"), cursor="hand2", padx=5, command=cmd,
        )
        b.pack(side="right", padx=(2, 0))
        return b

    def _place_initial(self) -> None:
        sw = self.root.winfo_screenwidth()
        sh = self.root.winfo_screenheight()
        pos = _read_json(POS_FILE, None)
        if isinstance(pos, dict) and "x" in pos and "y" in pos:
            x, y = int(pos["x"]), int(pos["y"])
        else:
            x = max(20, sw - self.width - 24)
            y = max(20, sh - self.height - 68)
        x = max(0, min(x, max(0, sw - 80)))
        y = max(0, min(y, max(0, sh - 80)))
        self.root.geometry(f"{self.width}x{self.height}+{x}+{y}")

    def bring_to_front(self) -> None:
        self._place_initial()
        self.root.deiconify()
        self.root.lift()
        self.root.attributes("-topmost", True)
        if not self.pinned:
            self.root.after(250, lambda: self.root.attributes("-topmost", self.pinned))

    def _start_drag(self, event: tk.Event) -> None:
        self._drag_x = event.x_root - self.root.winfo_x()
        self._drag_y = event.y_root - self.root.winfo_y()

    def _do_drag(self, event: tk.Event) -> None:
        x = event.x_root - self._drag_x
        y = event.y_root - self._drag_y
        self.root.geometry(f"+{x}+{y}")
        _write_json(POS_FILE, {"x": x, "y": y})

    def _toggle_pin(self) -> None:
        self.pinned = not self.pinned
        self.root.attributes("-topmost", self.pinned)
        self.pin_btn.configure(fg=LIME if self.pinned else MUTED)
        self._set_status("Pinned on top" if self.pinned else "Normal desktop layer")

    def _set_category(self, cat: str) -> None:
        self.category = cat
        for k, b in self.cat_btns.items():
            active = k == cat
            b.configure(bg=LIME if (active and cat == "personal") else (ACCENT if active else CARD),
                        fg=LIME_INK if (active and cat == "personal") else ("#ffffff" if active else MUTED))

    def _set_mode(self, mode: str) -> None:
        self.mode = mode
        for k, b in self.mode_btns.items():
            active = k == mode
            b.configure(bg=ACCENT if active else CARD, fg="#ffffff" if active else MUTED)
        self.date_row.pack_forget()
        self.time_row.pack_forget()
        if mode in ("exam", "custom"):
            self.date_row.pack(fill="x", pady=(2, 2), after=self.chip_row)
            self.time_row.pack(fill="x", pady=(2, 2), after=self.date_row)
        elif mode != "none":
            self.time_row.pack(fill="x", pady=(2, 2), after=self.chip_row)

    def _set_status(self, msg: str, color: str = MUTED) -> None:
        self.status_lbl.configure(text=msg, fg=color)

    def _parse_custom_date(self, raw: str, default_days: int = 0) -> dt.date | None:
        today = dt.date.today()
        s = (raw or "").strip()
        if not s:
            return today + dt.timedelta(days=default_days)
        for fmt in ("%Y-%m-%d", "%d-%m-%Y", "%d/%m/%Y", "%Y/%m/%d"):
            try:
                return dt.datetime.strptime(s[:10], fmt).date()
            except ValueError:
                pass
        for fmt in ("%d-%m", "%d/%m", "%d %b", "%d %B", "%b %d", "%B %d"):
            try:
                parsed = dt.datetime.strptime(s, fmt).date().replace(year=today.year)
                if parsed < today:
                    parsed = parsed.replace(year=today.year + 1)
                return parsed
            except ValueError:
                pass
        return None

    def _target_due_and_kind(self) -> tuple[str | None, str, str]:
        today = dt.date.today()
        is_pers = getattr(self, "category", "college") == "personal"
        if self.mode == "today":
            return today.isoformat(), ("Personal" if is_pers else "Task"), "High"
        if self.mode == "tomorrow":
            return (today + dt.timedelta(days=1)).isoformat(), ("Personal" if is_pers else "Task"), "Normal"
        if self.mode == "+3d":
            return (today + dt.timedelta(days=3)).isoformat(), ("Personal" if is_pers else "Task"), "Normal"
        if self.mode == "none":
            return "", ("Personal" if is_pers else "Task"), "Normal"
        kind = "Personal" if is_pers else ("Exam" if self.mode == "exam" else "Task")
        prio = "High" if self.mode == "exam" else "Normal"
        d = self._parse_custom_date(self.custom_date.get(), default_days=7 if self.mode == "exam" else 0)
        if d is None:
            self._set_status("Invalid date (use YYYY-MM-DD)", CORAL)
            return None, kind, prio
        if d < today:
            self._set_status("Past date blocked! Pick today or future", CORAL)
            return None, kind, prio
        return d.isoformat(), kind, prio

    def _add_task(self) -> None:
        title = self.entry.get().strip()
        if not title:
            return
        due, kind, priority = self._target_due_and_kind()
        if due is None:
            return
        due_time = ""
        if due:
            raw_time = self.custom_time.get().strip()
            if raw_time:
                due_time = _parse_time_hhmm(raw_time)
                if not due_time:
                    self._set_status("Invalid time (use HH:MM, e.g. 18:30)", CORAL)
                    return
        ws = _read_json(WORKSPACE_FILE, {})
        tasks = list(ws.get("tasks_json") or [])
        tasks.append({
            "id": str(uuid.uuid4()),
            "title": title,
            "kind": kind,
            "priority": priority,
            "due": due,
            "dueTime": due_time,
            "subjectCode": "",
            "notes": "",
            "done": False,
        })
        ws["tasks_json"] = tasks
        self.entry.delete(0, tk.END)
        self.custom_time.delete(0, tk.END)
        self._set_status("Added · updating wallpaper…", LIME)
        self._commit_async(ws, f"Added '{title[:20]}' · Wallpaper updated ✓")

    def _on_mousewheel(self, event: tk.Event) -> None:
        self.list_canvas.yview_scroll(int(-1 * (event.delta / 120)), "units")

    def _toggle_done(self, task_id: str) -> None:
        ws = _read_json(WORKSPACE_FILE, {})
        tasks = []
        for t in (ws.get("tasks_json") or []):
            if isinstance(t, dict) and t.get("id") == task_id:
                t = dict(t)
                t["done"] = True
                t["doneAt"] = int(dt.datetime.now().timestamp() * 1000)
                self._last_done_id = task_id
                self.undo_btn.configure(fg=LIME)
            tasks.append(t)
        ws["tasks_json"] = tasks
        self._set_status("Completing · updating wallpaper…", LIME)
        self._commit_async(ws, "Marked done · Click ↶ Undo to restore")

    def _undo_last_done(self) -> None:
        tid = getattr(self, "_last_done_id", "")
        if not tid:
            return
        ws = _read_json(WORKSPACE_FILE, {})
        tasks = []
        for t in (ws.get("tasks_json") or []):
            if isinstance(t, dict) and t.get("id") == tid:
                t = dict(t)
                t["done"] = False
                t["doneAt"] = 0
            tasks.append(t)
        ws["tasks_json"] = tasks
        self._last_done_id = ""
        self.undo_btn.configure(fg=MUTED)
        self._set_status("Restored task · updating wallpaper…", LIME)
        self._commit_async(ws, "Restored task ✓")

    def _delete_task(self, task_id: str) -> None:
        ws = _read_json(WORKSPACE_FILE, {})
        ws["tasks_json"] = [
            t for t in (ws.get("tasks_json") or [])
            if not (isinstance(t, dict) and str(t.get("id") or "") == task_id)
        ]
        pp = ws.get("profile_prefs_json") if isinstance(ws.get("profile_prefs_json"), dict) else {}
        dead = list(dict.fromkeys([*(pp.get("deleted_ids") or []), task_id]))[-400:]
        pp["deleted_ids"] = dead
        ws["profile_prefs_json"] = pp
        self._set_status("Deleting · updating wallpaper…", CORAL)
        self._commit_async(ws, "Deleted task · Wallpaper updated ✓")

    def _cycle_theme(self) -> None:
        cfg = _read_json(CONFIG_FILE, {})
        ids = [m["id"] for m in we.THEME_META]
        cur = cfg.get("wallpaper_theme", "slate")
        nxt = ids[(ids.index(cur) + 1) % len(ids)] if cur in ids else "slate"
        cfg["wallpaper_theme"] = nxt
        _write_json(CONFIG_FILE, cfg)
        name = next((m["name"] for m in we.THEME_META if m["id"] == nxt), nxt)
        self._set_status(f"Theme → {name}…", LIME)

        def _run() -> None:
            ws = _read_json(WORKSPACE_FILE, {})
            prof = _read_json(PROFILE_FILE, {})
            we.generate_and_apply(
                ws, profile=prof, theme=nxt,
                icon_gutter=cfg.get("wallpaper_gutter", "left"),
                sections=cfg.get("wallpaper_sections"),
                text_scale=cfg.get("wallpaper_text_scale", "normal"),
                left_px=cfg.get("wallpaper_left_px", 230),
                right_px=cfg.get("wallpaper_right_px", 30),
                top_px=cfg.get("wallpaper_top_px", 26),
                bottom_px=cfg.get("wallpaper_bottom_px", 64),
                done_days=cfg.get("wallpaper_done_days", 3),
                apply_now=True,
            )
            self.root.after(0, lambda: self._set_status(f"Wallpaper theme: {name} ✓", LIME))

        threading.Thread(target=_run, daemon=True).start()

    def _open_main_app(self) -> None:
        self._open_planner_in_app(tab="")

    def _open_planner_in_app(self, tab: str = "planner") -> None:
        def _launch() -> None:
            url = f"http://127.0.0.1:47821/{('#' + tab) if tab else ''}"
            server_up = False
            try:
                with urllib.request.urlopen("http://127.0.0.1:47821/", timeout=1.0) as r:
                    server_up = r.status == 200
            except Exception:
                server_up = False

            if not server_up:
                py_exe = sys.executable
                if py_exe.lower().endswith("python.exe"):
                    pw = Path(py_exe).with_name("pythonw.exe")
                    if pw.exists():
                        py_exe = str(pw)
                subprocess.Popen([py_exe, str(APP_DIR / "semestra_desktop.py"), "--no-browser"], cwd=str(APP_DIR))
                for _ in range(25):
                    try:
                        with urllib.request.urlopen("http://127.0.0.1:47821/", timeout=0.5):
                            break
                    except Exception:
                        import time
                        time.sleep(0.2)

            edge = None
            for cand in [
                r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
                r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
            ]:
                if os.path.exists(cand):
                    edge = cand
                    break
            if edge:
                subprocess.Popen([
                    edge, f"--app={url}",
                    f"--user-data-dir={DATA_DIR / 'edge_app'}",
                    "--window-size=1260,840",
                ])
            else:
                import webbrowser
                webbrowser.open(url)

        threading.Thread(target=_launch, daemon=True).start()

    def _commit_async(self, ws: dict[str, Any], done_msg: str) -> None:
        _write_json(WORKSPACE_FILE, ws)
        self.refresh_tasks()

        def _run() -> None:
            try:
                _sync_via_server_or_disk(ws)
                self.root.after(0, lambda: self._set_status(done_msg, LIME))
            except Exception as e:
                self.root.after(0, lambda: self._set_status(f"Error: {e}", CORAL))

        threading.Thread(target=_run, daemon=True).start()

    def _overdue_signature(self) -> tuple[tuple[str, bool], ...]:
        ws = _read_json(WORKSPACE_FILE, {})
        now = dt.datetime.now()
        return tuple(
            (str(t.get("id") or ""), _is_task_overdue(t, now)[0])
            for t in (ws.get("tasks_json") or [])
            if isinstance(t, dict) and not t.get("done")
        )

    def refresh_tasks(self) -> None:
        for w in self.list_frame.winfo_children():
            w.destroy()
        ws = _read_json(WORKSPACE_FILE, {})
        now = dt.datetime.now()
        today = now.date()
        open_tasks = [t for t in (ws.get("tasks_json") or []) if isinstance(t, dict) and not t.get("done")]
        open_tasks.sort(key=lambda t: (0 if _is_task_overdue(t, now)[0] else 1, str(t.get("due") or "9999"), str(t.get("dueTime") or "99:99")))
        overdue_n = sum(1 for t in open_tasks if _is_task_overdue(t, now)[0])
        self.list_lbl.configure(
            text=f"TODAY & UPCOMING ({len(open_tasks)})" + (f" · {overdue_n} LATE" if overdue_n else ""),
            fg=RED_TITLE if overdue_n else LIME,
        )

        if not open_tasks:
            tk.Label(self.list_frame, text="All caught up! Add a task above\nto see it on your wallpaper.",
                     bg=BG, fg=MUTED, font=("Segoe UI", 9), justify="center").pack(pady=36)
            return

        for t in open_tasks:
            is_late, late_tag = _is_task_overdue(t, now)
            row_bg = RED_BG if is_late else CARD
            row = tk.Frame(self.list_frame, bg=row_bg, padx=8, pady=6,
                           highlightthickness=1 if is_late else 0,
                           highlightbackground=RED)
            row.pack(fill="x", pady=2)
            tid = str(t.get("id") or "")
            chk = tk.Button(
                row, text="○", bg=row_bg, fg=RED_TITLE if is_late else LIME, relief="flat", cursor="hand2",
                activebackground=CARD_ALT, font=("Segoe UI", 10, "bold"),
                command=lambda i=tid: self._toggle_done(i),
            )
            chk.pack(side="left", padx=(0, 6))

            txt = tk.Frame(row, bg=row_bg)
            txt.pack(side="left", fill="x", expand=True)
            title = str(t.get("title") or "Task")
            if len(title) > 28:
                title = title[:27] + "…"
            tk.Label(txt, text=title, bg=row_bg, fg=RED_TITLE if is_late else INK, font=("Segoe UI", 9, "bold"), anchor="w").pack(fill="x")

            due_str = str(t.get("due") or "").strip()
            due_time = _parse_time_hhmm(t.get("dueTime") or "")
            tag = "NO LIMIT" if not due_str else due_str
            col = MUTED
            if is_late:
                tag, col = late_tag, RED_TITLE
            else:
                try:
                    d = dt.date.fromisoformat(due_str[:10])
                    diff = (d - today).days
                    if diff == 0:
                        tag, col = (f"BY {due_time}" if due_time else "TODAY"), ACCENT
                    elif diff == 1:
                        tag, col = "TMRW", LIME
                    else:
                        tag, col = f"IN {diff}d", LIME
                except Exception:
                    pass
            del_btn = tk.Button(
                row, text="✕", bg=row_bg, fg=CORAL, relief="flat", cursor="hand2",
                activebackground=CARD_ALT, font=("Segoe UI", 8, "bold"),
                command=lambda i=tid: self._delete_task(i),
            )
            del_btn.pack(side="right", padx=(4, 0))
            tk.Label(row, text=tag, bg=row_bg, fg=col, font=("Segoe UI", 8, "bold")).pack(side="right")

    def _refresh_wallpaper_async(self, done_msg: str = "") -> None:
        if getattr(self, "_wp_busy", False):
            return
        self._wp_busy = True
        self._last_wp_date = dt.date.today()
        self._last_wp_ts = time.time()

        def _run() -> None:
            try:
                ws = _read_json(WORKSPACE_FILE, {})
                cfg = _read_json(CONFIG_FILE, {})
                prof = _read_json(PROFILE_FILE, {})
                we.generate_and_apply(
                    ws,
                    profile=prof,
                    theme=cfg.get("wallpaper_theme", "slate"),
                    icon_gutter=cfg.get("wallpaper_gutter", "left"),
                    sections=cfg.get("wallpaper_sections"),
                    text_scale=cfg.get("wallpaper_text_scale", "normal"),
                    left_px=cfg.get("wallpaper_left_px", 230),
                    right_px=cfg.get("wallpaper_right_px", 30),
                    top_px=cfg.get("wallpaper_top_px", 26),
                    bottom_px=cfg.get("wallpaper_bottom_px", 64),
                    done_days=cfg.get("wallpaper_done_days", 3),
                    apply_now=True,
                )
                if done_msg:
                    self.root.after(0, lambda: self._set_status(done_msg, LIME))
            except Exception:
                pass
            finally:
                self._wp_busy = False

        threading.Thread(target=_run, daemon=True).start()

    def _watch_file(self) -> None:
        try:
            changed = False
            if WORKSPACE_FILE.exists():
                mt = WORKSPACE_FILE.stat().st_mtime
                if self.last_mtime and mt != self.last_mtime:
                    changed = True
                if mt != self.last_mtime:
                    self.last_mtime = mt
                    self.refresh_tasks()
            today = dt.date.today()
            now_ts = time.time()
            cur_sig = self._overdue_signature()
            overdue_flipped = cur_sig != getattr(self, "_last_overdue_sig", cur_sig)
            self._last_overdue_sig = cur_sig
            if changed or overdue_flipped or today != getattr(self, "_last_wp_date", today) or (now_ts - getattr(self, "_last_wp_ts", now_ts)) >= 900:
                if overdue_flipped or today != getattr(self, "_last_wp_date", today):
                    self.refresh_tasks()
                msg = "Task time ended · marked red" if overdue_flipped else "Auto-refreshed wallpaper ✓"
                self._refresh_wallpaper_async(msg)
        except Exception:
            pass
        self.root.after(3000, self._watch_file)


def main() -> None:
    import socket
    lock_sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    try:
        lock_sock.bind(("127.0.0.1", 47829))
        lock_sock.listen(4)
    except OSError:
        # Widget already open — wake and raise it to the front instead of exiting silently
        try:
            with socket.create_connection(("127.0.0.1", 47829), timeout=1.0) as s:
                s.sendall(b"SHOW\n")
        except Exception:
            pass
        return
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    root = tk.Tk()
    app = SemestraTaskWidget(root)
    app.bring_to_front()

    def _listen_show() -> None:
        while True:
            try:
                conn, _ = lock_sock.accept()
                with conn:
                    conn.recv(64)
                root.after(0, app.bring_to_front)
            except OSError:
                break
            except Exception:
                pass

    threading.Thread(target=_listen_show, daemon=True).start()
    root.mainloop()


if __name__ == "__main__":
    main()
