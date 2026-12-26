"""Automated unit tests for Semestra Desktop, Task Widget, and Wallpaper Engine."""
from __future__ import annotations

import datetime as dt
import json
import sys
import tempfile
import unittest
from pathlib import Path

DESKTOP_DIR = Path(__file__).resolve().parent
sys.path.insert(0, str(DESKTOP_DIR))

import semestra_desktop as sd  # noqa: E402
import task_widget as tw  # noqa: E402
import wallpaper_engine as we  # noqa: E402


class SemestraDesktopTests(unittest.TestCase):
    def test_merge_by_id_respects_tombstones(self) -> None:
        local = [{"id": "a", "title": "Keep"}, {"id": "b", "title": "Deleted"}]
        remote = [{"id": "b", "title": "Deleted"}, {"id": "c", "title": "Cloud"}]
        merged = sd._merge_by_id(local, remote, {"b"})
        self.assertEqual({x["id"] for x in merged}, {"a", "c"})

    def test_sync_after_login_preserves_prelogin_tasks(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            orig = (
                sd.DATA_DIR, sd.WORKSPACE_FILE, sd.SESSION_FILE, sd.PROFILE_FILE,
                sd.ensure_fresh_token, sd.load_session, sd.supabase_request,
                sd.apply_wallpaper_if_enabled,
            )
            pushed: list[dict] = []
            try:
                sd.DATA_DIR = tmp
                sd.WORKSPACE_FILE = tmp / "workspace.json"
                sd.SESSION_FILE = tmp / "session.json"
                sd.PROFILE_FILE = tmp / "profile.json"
                sd.SESSION_FILE.write_text(json.dumps({"access_token": "tok", "user": {"id": "u1", "email": "a@b.com"}}))
                sd.ensure_fresh_token = lambda: "tok"
                sd.apply_wallpaper_if_enabled = lambda force=False, apply_now=True: {}
                sd._write_json(sd.WORKSPACE_FILE, {
                    "tasks_json": [{"id": "pre1", "title": "Pre-login DSA"}],
                    "schedules_json": [{"id": "s1", "title": "Morning block"}],
                    "focus_stats_json": {"history": {}},
                    "profile_prefs_json": {},
                    "_local_dirty": False,
                    "_cloud_updated_at": "",
                })

                def fake_sb(method, path, token=None, body=None, prefer=None, timeout=20):
                    if method == "GET" and "/rest/v1/profiles" in path:
                        return (200, [])
                    if method == "GET" and "/rest/v1/workspace_snapshots" in path:
                        return (200, [{
                            "updated_at": "2026-12-22T14:55:59+00:00",
                            "tasks_json": [],
                            "schedules_json": [],
                            "profile_prefs_json": {},
                        }])
                    if method == "POST" and "/rest/v1/workspace_snapshots" in path:
                        pushed.append(body)
                        return (200, [{"updated_at": "2026-12-26T16:45:00+00:00"}])
                    return (200, [])

                sd.supabase_request = fake_sb
                res = sd._sync_after_login()
                self.assertTrue(res.get("ok"))
                ws_after = sd.load_workspace()
                self.assertEqual([t["id"] for t in ws_after["tasks_json"]], ["pre1"])
                self.assertEqual([s["id"] for s in ws_after["schedules_json"]], ["s1"])
                self.assertTrue((tmp / "workspace.pre_sync_backup.json").exists())
                self.assertEqual(len(pushed), 1)
                self.assertEqual([t["id"] for t in pushed[0]["tasks_json"]], ["pre1"])
            finally:
                (
                    sd.DATA_DIR, sd.WORKSPACE_FILE, sd.SESSION_FILE, sd.PROFILE_FILE,
                    sd.ensure_fresh_token, sd.load_session, sd.supabase_request,
                    sd.apply_wallpaper_if_enabled,
                ) = orig

    def test_pull_from_cloud_normalizes_focus_history(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            orig = (
                sd.DATA_DIR, sd.WORKSPACE_FILE, sd.SESSION_FILE, sd.PROFILE_FILE,
                sd.ensure_fresh_token, sd.load_session, sd.supabase_request,
                sd.apply_wallpaper_if_enabled,
            )
            try:
                sd.DATA_DIR = tmp
                sd.WORKSPACE_FILE = tmp / "workspace.json"
                sd.SESSION_FILE = tmp / "session.json"
                sd.PROFILE_FILE = tmp / "profile.json"
                sd.SESSION_FILE.write_text(json.dumps({"access_token": "tok", "user": {"id": "u1"}}))
                sd.ensure_fresh_token = lambda: "tok"
                sd.apply_wallpaper_if_enabled = lambda force=False, apply_now=True: {}
                sd._write_json(sd.WORKSPACE_FILE, {
                    "tasks_json": [],
                    "focus_stats_json": {"history": {"2026-12-24": 30}},
                    "profile_prefs_json": {},
                })
                sd.supabase_request = lambda method, path, **kw: (
                    (200, []) if "/rest/v1/profiles" in path
                    else (200, [{"updated_at": "2026-12-26T10:00:00+00:00", "tasks_json": [], "focus_stats_json": {"history": []}}])
                )
                res = sd.pull_from_cloud(merge_local=False)
                self.assertTrue(res.get("ok"))
                self.assertEqual(sd.load_workspace()["focus_stats_json"]["history"], {"2026-12-24": 30})
            finally:
                (
                    sd.DATA_DIR, sd.WORKSPACE_FILE, sd.SESSION_FILE, sd.PROFILE_FILE,
                    sd.ensure_fresh_token, sd.load_session, sd.supabase_request,
                    sd.apply_wallpaper_if_enabled,
                ) = orig

    def test_task_overdue_and_time_parsing(self) -> None:
        now = dt.datetime(2026, 12, 26, 15, 30)
        self.assertEqual(tw._parse_time_hhmm("09:05"), "09:05")
        self.assertEqual(tw._parse_time_hhmm("25:00"), "")
        self.assertEqual(tw._is_task_overdue({"due": "2026-12-25", "done": False}, now), (True, "1d LATE"))
        self.assertEqual(tw._is_task_overdue({"due": "2026-12-26", "dueTime": "14:00", "done": False}, now), (True, "TIME UP"))
        self.assertEqual(tw._is_task_overdue({"due": "2026-12-26", "dueTime": "18:00", "done": False}, now), (False, ""))
        self.assertEqual(tw._is_task_overdue({"due": "2026-12-25", "done": True}, now), (False, ""))
        self.assertEqual(tw._is_task_overdue({"due": "", "done": False}, now), (False, ""))

    def test_wallpaper_render_generates_valid_png(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            out_png = tmp / "wp.png"
            orig_files = (we.DATA_DIR, we.WALLPAPER_PNG)
            try:
                we.DATA_DIR = tmp
                we.WALLPAPER_PNG = out_png
                today = dt.date.today().isoformat()
                tmrw = (dt.date.today() + dt.timedelta(days=1)).isoformat()
                ws = {
                    "tasks_json": [
                        {"id": "1", "title": "Overdue Lab", "kind": "Task", "due": "2020-01-01", "done": False},
                        {"id": "2", "title": "Personal Errand", "kind": "Personal", "due": "", "done": False},
                        {"id": "3", "title": "Java Exam", "kind": "Exam", "due": tmrw, "done": False},
                        {"id": "4", "title": "Today Task", "kind": "Task", "due": today, "dueTime": "23:59", "done": False},
                    ],
                    "focus_stats_json": {"dailyMinutes": 45, "streakDays": 3},
                    "profile_prefs_json": {"timetable": sd._default_vtu_timetable(), "sleep_sessions": []},
                }
                res = we.generate_and_apply(ws, profile={"semester": 3}, apply_now=False)
                self.assertTrue(res.get("ok"), res)
                self.assertTrue(out_png.exists())
                self.assertTrue(out_png.read_bytes().startswith(b"\x89PNG"))
            finally:
                we.DATA_DIR, we.WALLPAPER_PNG = orig_files

    def test_merge_tombstones_union_and_cap(self) -> None:
        local_pp = {"deleted_ids": [f"id-{i}" for i in range(250)]}
        cloud_pp = {"deleted_ids": [f"id-{i}" for i in range(200, 460)]}
        merged = sd._merge_tombstones(local_pp, cloud_pp)
        self.assertEqual(len(merged), 400)
        self.assertIn("id-459", merged)

    def test_smart_sync_merges_when_local_has_data_without_cloud_ts(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            orig = (
                sd.DATA_DIR, sd.WORKSPACE_FILE, sd.SESSION_FILE, sd.PROFILE_FILE,
                sd.ensure_fresh_token, sd.load_session, sd.supabase_request,
                sd.apply_wallpaper_if_enabled,
            )
            pushed: list[dict] = []
            try:
                sd.DATA_DIR = tmp
                sd.WORKSPACE_FILE = tmp / "workspace.json"
                sd.SESSION_FILE = tmp / "session.json"
                sd.PROFILE_FILE = tmp / "profile.json"
                sd.SESSION_FILE.write_text(json.dumps({"access_token": "tok", "user": {"id": "u1"}}))
                sd.ensure_fresh_token = lambda: "tok"
                sd.apply_wallpaper_if_enabled = lambda force=False, apply_now=True: {}
                sd._write_json(sd.WORKSPACE_FILE, {
                    "tasks_json": [{"id": "loc1", "title": "Local Offline"}],
                    "focus_stats_json": {"history": {}},
                    "profile_prefs_json": {},
                    "_local_dirty": False,
                    "_cloud_updated_at": "",
                })

                def fake_sb(method, path, token=None, body=None, prefer=None, timeout=20):
                    if method == "GET" and "/rest/v1/profiles" in path:
                        return (200, [])
                    if method == "GET" and "/rest/v1/workspace_snapshots" in path:
                        return (200, [{"updated_at": "2026-12-26T12:00:00+00:00", "tasks_json": [{"id": "cld1", "title": "Cloud"}]}])
                    if method == "POST" and "/rest/v1/workspace_snapshots" in path:
                        pushed.append(body)
                        return (200, [{"updated_at": "2026-12-26T12:05:00+00:00"}])
                    return (200, [])

                sd.supabase_request = fake_sb
                res = sd.smart_sync()
                self.assertTrue(res.get("ok"))
                self.assertEqual({t["id"] for t in sd.load_workspace()["tasks_json"]}, {"loc1", "cld1"})
                self.assertEqual(len(pushed), 1)
            finally:
                (
                    sd.DATA_DIR, sd.WORKSPACE_FILE, sd.SESSION_FILE, sd.PROFILE_FILE,
                    sd.ensure_fresh_token, sd.load_session, sd.supabase_request,
                    sd.apply_wallpaper_if_enabled,
                ) = orig

    def test_focus_history_list_entry_folds_into_dict(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            orig = (
                sd.DATA_DIR, sd.WORKSPACE_FILE, sd.SESSION_FILE, sd.PROFILE_FILE,
                sd.ensure_fresh_token, sd.load_session, sd.supabase_request,
                sd.apply_wallpaper_if_enabled,
            )
            try:
                sd.DATA_DIR = tmp
                sd.WORKSPACE_FILE = tmp / "workspace.json"
                sd.SESSION_FILE = tmp / "session.json"
                sd.PROFILE_FILE = tmp / "profile.json"
                sd.SESSION_FILE.write_text(json.dumps({"access_token": "tok", "user": {"id": "u1"}}))
                sd.ensure_fresh_token = lambda: "tok"
                sd.apply_wallpaper_if_enabled = lambda force=False, apply_now=True: {}
                sd._write_json(sd.WORKSPACE_FILE, {
                    "tasks_json": [],
                    "focus_stats_json": {"history": {"2026-12-25": 20}},
                    "profile_prefs_json": {},
                })
                sd.supabase_request = lambda method, path, **kw: (
                    (200, []) if "/rest/v1/profiles" in path
                    else (200, [{"updated_at": "2026-12-26T10:00:00+00:00", "tasks_json": [], "focus_stats_json": {"history": [{"date": "2026-12-25", "minutes": 45}]}}])
                )
                res = sd.pull_from_cloud(merge_local=True)
                self.assertTrue(res.get("ok"))
                self.assertEqual(sd.load_workspace()["focus_stats_json"]["history"]["2026-12-25"], 45)
            finally:
                (
                    sd.DATA_DIR, sd.WORKSPACE_FILE, sd.SESSION_FILE, sd.PROFILE_FILE,
                    sd.ensure_fresh_token, sd.load_session, sd.supabase_request,
                    sd.apply_wallpaper_if_enabled,
                ) = orig


if __name__ == "__main__":
    unittest.main()
