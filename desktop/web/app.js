/* Semestra Desktop Pro — Full Engineering Companion SPA */
(() => {
  const TOKEN = window.__SEMESTRA_TOKEN__ || "";
  const $ = (id) => document.getElementById(id);
  const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
  const uid = () => (crypto.randomUUID ? crypto.randomUUID() : "id-" + Date.now() + "-" + Math.random().toString(16).slice(2));
  const todayIso = () => { const d = new Date(); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`; };
  const nowHHMM = () => { const d = new Date(); return String(d.getHours()).padStart(2, "0") + ":" + String(d.getMinutes()).padStart(2, "0"); };
  const isTaskLate = (t) => {
    if (!t || t.done || !t.due) return false;
    const td = todayIso();
    if (t.due < td) return true;
    if (t.due === td && t.dueTime && /^\d{2}:\d{2}$/.test(t.dueTime) && nowHHMM() >= t.dueTime) return true;
    return false;
  };

  let state = {
    tab: "dashboard",
    signedIn: false,
    user: { id: "", email: "" },
    profile: {},
    workspace: {},
    config: {},
    wallpaper: {},
    diagnostics: null,
    authMode: "login",
    plannerFilter: "All",
    plannerQuery: "",
    habitFilter: "All",
    // Focus
    focusSecsLeft: 25 * 60,
    focusTotalSecs: 25 * 60,
    focusSubject: "",
    focusRunning: false,
    focusTimerId: null,
    focusVolume: 0.25,
    soundNode: null,
    gainNode: null,
    audioCtx: null,
    customAudio: null,
    activeSound: "none",
    // Flashcards
    cardIdx: 0,
    cardFlipped: false,
    // Docs & Community & Campus
    docs: [],
    docQuery: "",
    docSubject: "All",
    comms: [],
    commSubTab: "rooms", // rooms | saved | leaderboard
    activeComm: null,
    messages: [],
    savedMessages: [],
    leaderboard: [],
    chatPollId: null,
    campusClubs: [],
    aiHistory: [],
    wpView: "pc", // pc | phone
    wpCacheBust: Date.now(),
  };

  async function api(url, opts = {}) {
    const headers = Object.assign({ "X-Semestra-Token": TOKEN }, opts.headers || {});
    if (opts.body && typeof opts.body !== "string") {
      headers["Content-Type"] = "application/json";
      opts.body = JSON.stringify(opts.body);
    }
    const res = await fetch(url, Object.assign({}, opts, { headers }));
    const data = await res.json();
    if (res.status === 403 && !url.includes("/api/bootstrap")) {
      window.location.reload();
    }
    return data;
  }

  async function sbProxy(method, path, body = null, prefer = "") {
    return api("/api/supabase/proxy", { method: "POST", body: { method, path, body, prefer } });
  }

  let toastTimer = null;
  function toast(msg, ms = 2800) {
    const t = $("toast");
    t.textContent = msg;
    t.classList.remove("hidden");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => t.classList.add("hidden"), ms);
  }

  function setSyncPill(text, cls = "pill-muted") {
    const p = $("syncStatusPill");
    p.className = "pill " + cls;
    p.textContent = text;
  }

  function fmtDuration(mins) {
    const m = Math.max(0, Math.round(mins || 0));
    if (m <= 0) return "0m";
    if (m < 60) return `${m}m`;
    return `${Math.floor(m / 60)}h ${m % 60}m`;
  }

  function fmtClockMin(min) {
    const h = Math.floor((min || 0) / 60) % 24;
    const m = (min || 0) % 60;
    return `${String(h % 12 || 12).padStart(2, "0")}:${String(m).padStart(2, "0")} ${h < 12 ? "AM" : "PM"}`;
  }

  function fmtClockMs(ms) { return ms ? new Date(Number(ms)).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }) : ""; }
  function fmtDateTime(isoOrMs) { return isoOrMs ? new Date(isoOrMs).toLocaleString([], { weekday: "short", month: "short", day: "numeric", hour: "2-digit", minute: "2-digit" }) : ""; }

  function renderMarkdown(raw) {
    const safe = esc(raw);
    const lines = safe.split("\n");
    let out = "", inList = false;
    const inline = (s) => s.replace(/\*\*(.+?)\*\*/g, "<strong>$1</strong>").replace(/\*(.+?)\*/g, "<em>$1</em>").replace(/`(.+?)`/g, "<code>$1</code>");
    for (const ln of lines) {
      if (ln.startsWith("### ")) { if (inList) { out += "</ul>"; inList = false; } out += `<h3>${inline(ln.slice(4))}</h3>`; }
      else if (ln.startsWith("- ")) { if (!inList) { out += "<ul>"; inList = true; } out += `<li>${inline(ln.slice(2))}</li>`; }
      else if (ln.trim() === "") { if (inList) { out += "</ul>"; inList = false; } out += "<div style='height:6px'></div>"; }
      else { if (inList) { out += "</ul>"; inList = false; } out += `<div>${inline(ln)}</div>`; }
    }
    if (inList) out += "</ul>";
    return `<div class="md">${out}</div>`;
  }

  function sleepMinutesOn(iso) {
    const pp = state.workspace.profile_prefs_json || {};
    const sessions = pp.sleep_sessions || [];
    let ms = sessions.filter((s) => s && s.date === iso).reduce((a, s) => a + Math.max(0, Number(s.dur_ms || 0)), 0);
    if (iso === todayIso()) {
      const start = Number(pp.sleep_active_start_ms || 0);
      if (start > 0 && Date.now() >= start) ms += Date.now() - start;
    }
    return Math.floor(ms / 60000);
  }

  function computeSgpa() {
    const map = { O: 10, "A+": 9, A: 8, "B+": 7, B: 6, C: 5, P: 4, F: 0 };
    let tc = 0, tp = 0;
    for (const s of state.workspace.gpa_subjects_json || []) {
      const cr = Number(s.credits || 0), gp = map[String(s.grade || "").toUpperCase()];
      if (cr > 0 && gp !== undefined) { tc += cr; tp += cr * gp; }
    }
    return tc > 0 ? (tp / tc).toFixed(2) : "0.00";
  }

  function computeReadiness() {
    const fs = state.workspace.focus_stats_json || {};
    const tasks = state.workspace.tasks_json || [];
    const doneTasks = tasks.filter((t) => t.done).length;
    const overdue = tasks.filter((t) => isTaskLate(t)).length;
    const habits = state.workspace.habits_json || [];
    const doneH = habits.filter((h) => (h.doneDates || h.days || []).includes(todayIso())).length;
    const attPct = Number((state.workspace.attendance_json || {}).overallPercent || 0);
    const focusRatio = Math.min(1, Number(fs.dailyMinutes || 0) / Math.max(30, Number(fs.dailyGoal || 180)));
    const streakPts = Math.min(20, Number(fs.streakDays || 0) * 3);
    const habitPts = habits.length ? Math.round((doneH / habits.length) * 20) : 10;
    const taskPts = Math.max(0, 20 - overdue * 5 + Math.min(5, doneTasks));
    const sleepPts = sleepMinutesOn(todayIso()) >= 390 ? 10 : Math.round((sleepMinutesOn(todayIso()) / 390) * 10);
    const attPts = attPct > 0 ? Math.round((Math.min(100, attPct) / 100) * 10) : 5;
    return Math.max(0, Math.min(100, Math.round(focusRatio * 20 + streakPts + habitPts + taskPts + sleepPts + attPts)));
  }

  function daysBetween(iso) {
    if (!iso) return null;
    return Math.round((new Date(iso.slice(0, 10) + "T00:00:00") - new Date(todayIso() + "T00:00:00")) / 86400000);
  }

  async function saveWorkspace(patch) {
    Object.assign(state.workspace, patch);
    await api("/api/workspace/save", { method: "POST", body: { workspace: state.workspace } });
    setSyncPill("Syncing…", "pill-amber");
    setTimeout(() => setSyncPill(state.signedIn ? "Cloud synced ✓" : "Saved locally", state.signedIn ? "pill-lime" : "pill-muted"), 1600);
    render();
  }

  function openModal(title, html) { $("editModalTitle").textContent = title; $("editModalBody").innerHTML = html; $("editModal").classList.remove("hidden"); }
  function closeModal() { $("editModal").classList.add("hidden"); }

  const NAV_GROUPS = {
    today: [],
    study: [
      ["planner", "Planner & Exams"],
      ["timetable", "Timetable & Schedules"],
      ["focus", "Focus & Soundscapes"],
      ["routine", "Routine & Sleep"],
      ["alarms", "Alarms & History"],
      ["insights", "Progress & Insights"],
    ],
    academics: [
      ["gpa", "GPA & CIE"],
      ["attendance", "Attendance & Results"],
      ["flashcards", "Flashcards"],
      ["documents", "Cloud PDFs"],
    ],
    connect: [
      ["community", "Community & Ranks"],
      ["campus", "Campus Life"],
    ],
    studio: [
      ["wallpaper", "Auto Wallpaper"],
      ["ai", "AI Study Assistant"],
      ["settings", "Cloud & Diagnostics"],
    ],
  };

  function groupForTab(tab) {
    if (tab === "dashboard") return "today";
    for (const [g, items] of Object.entries(NAV_GROUPS)) {
      if (items.some(([t]) => t === tab)) return g;
    }
    return "today";
  }

  function updateHeaderAndSidebar() {
    const titles = {
      dashboard: ["SEMESTRA ENGINEERING HUB", "Today Hub"],
      insights: ["READINESS & HEATMAP", "Progress & Insights"],
      planner: ["EXAMS & DEADLINES", "Planner & Tasks"],
      timetable: ["WEEKLY CLASSROOM GRID", "Timetable & Schedules"],
      focus: ["DEEP WORK ENGINE", "Focus & Soundscapes"],
      routine: ["DAILY LIFE & RECOVERY", "Routine & Sleep"],
      alarms: ["RELIABLE WAKE-UP LOGS", "Alarms & History"],
      gpa: ["ACADEMIC CALCULATOR", "GPA & CIE Target"],
      attendance: ["SAFE-BUNK & RESULTS", "Attendance & Results"],
      flashcards: ["ACTIVE RECALL", "Flashcards"],
      documents: ["SUPABASE & TIGRIS", "Cloud PDFs & Notes"],
      community: ["WHATSAPP / TELEGRAM HUB", "Community & Ranks"],
      campus: ["CLUBS, EVENTS & INTERNSHIPS", "Campus Life"],
      ai: ["BUILT-IN ZERO-KEY TUTOR", "AI Study Assistant"],
      wallpaper: ["PC + PHONE ENGINE", "Auto Wallpaper Studio"],
      settings: ["SYNC & DIAGNOSTICS", "Cloud & Diagnostics"],
    };
    const [eye, ttl] = titles[state.tab] || titles.dashboard;
    $("pageEyebrow").textContent = eye;
    $("pageTitle").textContent = ttl;

    const grp = groupForTab(state.tab);
    document.querySelectorAll(".pnav-btn").forEach((b) => b.classList.toggle("active", b.dataset.group === grp));
    const subItems = NAV_GROUPS[grp] || [];
    const bar = $("subnavBar");
    if (subItems.length > 0) {
      bar.classList.remove("hidden");
      $("subnavInner").innerHTML = subItems
        .map(([t, label]) => `<button class="snav-btn ${state.tab === t ? "active" : ""}" data-stab="${t}">${esc(label)}</button>`)
        .join("");
      $("subnavInner").querySelectorAll("[data-stab]").forEach((b) => (b.onclick = () => switchTab(b.dataset.stab)));
    } else {
      bar.classList.add("hidden");
    }

    $("fabAi").classList.toggle("hidden", state.tab === "ai");
    $("authActionBtn").textContent = state.signedIn ? (state.profile.full_name ? state.profile.full_name.split(" ")[0] + " · Out" : "Sign out") : "Sign in";
  }

  function switchTab(tab) {
    if (state.chatPollId) { clearInterval(state.chatPollId); state.chatPollId = null; }
    state.tab = tab;
    updateHeaderAndSidebar();
    render();
    if (tab === "documents" && state.signedIn && !state.docs.length) loadDocuments();
    if (tab === "community" && state.signedIn) { loadCommunities(); loadLeaderboard(); loadSavedMessages(); }
    if (tab === "campus" && state.signedIn) loadCampus();
    if (tab === "wallpaper") refreshWpPreview(false);
    if (tab === "settings") loadDiagnostics();
  }

  // ---------------- Ctrl+K COMMAND PALETTE ----------------
  const COMMANDS = [
    { label: "Go to Today Hub", run: () => switchTab("dashboard") },
    { label: "Go to Progress & Insights", run: () => switchTab("insights") },
    { label: "Go to Planner & Exams", run: () => switchTab("planner") },
    { label: "+ Add New Task or Exam", run: () => { switchTab("planner"); showTaskModal(null); } },
    { label: "Go to Timetable & Schedules", run: () => switchTab("timetable") },
    { label: "Start Focus Timer", run: () => switchTab("focus") },
    { label: "Toggle Sleep / Awake", run: () => toggleSleep() },
    { label: "Go to Routine & Sleep", run: () => switchTab("routine") },
    { label: "Go to Alarms & History", run: () => switchTab("alarms") },
    { label: "Go to GPA & CIE Calculator", run: () => switchTab("gpa") },
    { label: "Go to Attendance & Safe-Bunk", run: () => switchTab("attendance") },
    { label: "Go to Flashcards", run: () => switchTab("flashcards") },
    { label: "Go to Cloud PDFs", run: () => switchTab("documents") },
    { label: "Go to Community & Leaderboard", run: () => switchTab("community") },
    { label: "Ask Semestra AI", run: () => switchTab("ai") },
    { label: "Update PC Desktop Wallpaper Now", run: () => refreshWpPreview(true) },
    { label: "Open Floating Desktop Task Widget", run: () => api("/api/widget/open", { method: "POST" }).then((r) => toast(r.message || "Widget launched!")) },
    { label: "Open Auto Wallpaper Studio", run: () => switchTab("wallpaper") },
    { label: "Sync Cloud Now", run: () => $("syncNowBtn").click() },
    { label: "Run Diagnostics", run: () => switchTab("settings") },
  ];

  function openCmdPalette() {
    $("cmdModal").classList.remove("hidden");
    $("cmdInput").value = "";
    renderCmdList("");
    setTimeout(() => $("cmdInput").focus(), 30);
  }
  function renderCmdList(q) {
    const list = COMMANDS.filter((c) => !q || c.label.toLowerCase().includes(q.toLowerCase()));
    $("cmdResults").innerHTML = list.map((c, i) => `<button class="item-row" style="cursor:pointer;width:100%;text-align:left" data-cmd="${i}"><div class="item-title">${esc(c.label)}</div></button>`).join("") || `<div class="muted">No matching command.</div>`;
    $("cmdResults").querySelectorAll("[data-cmd]").forEach((b) => (b.onclick = () => {
      $("cmdModal").classList.add("hidden");
      list[Number(b.dataset.cmd)].run();
    }));
  }

  // ---------------- RENDER ROUTER ----------------
  function render() {
    const c = $("content");
    ({
      dashboard: renderDashboard, insights: renderInsights, planner: renderPlanner,
      timetable: renderTimetable, focus: renderFocus, routine: renderRoutine,
      alarms: renderAlarms, gpa: renderGpa, attendance: renderAttendance,
      flashcards: renderFlashcards, documents: renderDocuments, community: renderCommunity,
      campus: renderCampus, ai: renderAi, wallpaper: renderWallpaper, settings: renderSettings,
    }[state.tab] || renderDashboard)(c);
  }

  // ---------------- 1. DASHBOARD ----------------
  function renderDashboard(c) {
    const ws = state.workspace;
    const tasks = (ws.tasks_json || []).filter((t) => !t.done).sort((a, b) => Number(isTaskLate(b)) - Number(isTaskLate(a)) || String(a.due || "9999").localeCompare(String(b.due || "9999")) || String(a.dueTime || "99:99").localeCompare(String(b.dueTime || "99:99")));
    const today = todayIso();
    const overdue = tasks.filter((t) => isTaskLate(t));
    const pending = tasks.filter((t) => !t.due || t.due <= today);
    const upcoming = tasks.filter((t) => t.due && t.due > today);
    const nextExam = upcoming.find((t) => String(t.kind || "").toLowerCase() === "exam");
    const fs = ws.focus_stats_json || {}, pp = ws.profile_prefs_json || {};
    const dayIdx = new Date().getDay() === 0 ? 7 : new Date().getDay();
    const classes = (pp.timetable || []).filter((s) => Number(s.day) === dayIdx).sort((a, b) => Number(a.start) - Number(b.start));
    const sleeping = Number(pp.sleep_active_start_ms || 0) > 0;
    const h = new Date().getHours();
    const greet = h < 12 ? "Good morning" : h < 17 ? "Good afternoon" : "Good evening";
    const name = state.profile.full_name || (state.user.email ? state.user.email.split("@")[0] : "Engineer");

    c.innerHTML = `
      <div class="stack">
        <div class="card card-hero">
          <div class="row-flex" style="justify-content:space-between">
            <div>
              <div class="eyebrow">${esc((state.profile.college || pp.college || "SEMESTRA WORKSPACE").toUpperCase())} · SEM ${esc(state.profile.semester || pp.semester || 3)} · READINESS ${computeReadiness()}/100</div>
              <h2 style="font-size:26px;margin-top:4px">${greet}, ${esc(name)}</h2>
              <div class="muted" style="color:#cbd5e1;margin-top:4px">${ws._last_sync_at ? "Last cloud sync: " + esc(fmtDateTime(ws._last_sync_at)) : "Sign in to auto-sync your phone & laptop."}</div>
            </div>
            <div class="row-flex">
              <button class="btn btn-lime" id="dAddTask">+ Add Task</button>
              <button class="btn btn-soft" id="dSleepBtn" style="background:rgba(255,255,255,0.12);color:#fff;border-color:rgba(255,255,255,0.2)">${sleeping ? "☀ I'm Awake" : "☾ Go to Sleep"}</button>
              <button class="btn btn-soft" id="dStartFocus" style="background:rgba(255,255,255,0.12);color:#fff;border-color:rgba(255,255,255,0.2)">◎ Focus Timer</button>
            </div>
          </div>
          ${nextExam ? `<div style="margin-top:14px;padding:12px 14px;border-radius:12px;background:rgba(188,235,120,0.12);border:1px solid rgba(188,235,120,0.35);display:flex;justify-content:space-between;align-items:center">
            <div><div class="eyebrow">NEXT EXAM COUNTDOWN</div><div style="font-weight:800;font-size:15px">${esc(nextExam.title)}</div></div>
            <span class="pill pill-lime" style="font-size:13px">${daysBetween(nextExam.due)} DAYS LEFT</span></div>` : ""}
        </div>

        <div class="grid-kpi">
          <div class="kpi"><div class="val">${tasks.length}</div><div class="lbl">Open Tasks</div></div>
          <div class="kpi"><div class="val" style="color:${overdue.length ? "var(--coral)" : "var(--lime)"}">${overdue.length}</div><div class="lbl">Overdue</div></div>
          <div class="kpi"><div class="val" style="color:var(--lime)">${Number(fs.dailyMinutes || 0)}m</div><div class="lbl">Focus Today</div></div>
          <div class="kpi"><div class="val" style="color:var(--accent)">${Number(fs.streakDays || 0)}d</div><div class="lbl">Streak</div></div>
          <div class="kpi"><div class="val">${fmtDuration(sleepMinutesOn(today))}</div><div class="lbl">${sleeping ? "Sleeping" : "Sleep Today"}</div></div>
          <div class="kpi"><div class="val" style="color:var(--green)">${computeSgpa()}</div><div class="lbl">SGPA</div></div>
        </div>

        <div class="grid-3">
          <div class="card">
            <div class="card-head"><h2>Pending & Due Today (${pending.length})</h2><button class="btn btn-soft" data-go="planner">All</button></div>
            <div class="list">${pending.length ? pending.slice(0, 6).map((t) => {
              const late = isTaskLate(t);
              const badge = late ? (t.due === today && t.dueTime ? "TIME UP" : "LATE") : (t.due === today ? (t.dueTime ? "BY " + esc(t.dueTime) : "TODAY") : "NO LIMIT");
              return `<div class="item-row ${late ? "overdue" : ""}"><button class="check-circle" data-toggle-task="${esc(t.id)}" title="Mark done"></button>
                <div class="item-main"><div class="item-title">${esc(t.title)}</div><div class="item-sub">${esc(t.kind || "Task")}${t.subjectCode ? " · " + esc(t.subjectCode) : ""}${t.dueTime ? " · Ends " + esc(t.dueTime) : ""}${late ? " · Mark done" : ""}</div></div>
                <span class="pill ${late ? "pill-coral" : "pill-accent"}">${badge}</span></div>`;
            }).join("") : `<div class="muted">Zero overdue or pending items!</div>`}</div>
          </div>
          <div class="card">
            <div class="card-head"><h2>Upcoming & Exams (${upcoming.length})</h2><button class="btn btn-soft" data-go="planner">Plan</button></div>
            <div class="list">${upcoming.length ? upcoming.slice(0, 6).map((t) => {
              const d = daysBetween(t.due), isEx = String(t.kind || "").toLowerCase() === "exam";
              return `<div class="item-row"><div class="item-main"><div class="item-title">${esc(t.title)}</div><div class="item-sub">${esc(t.kind || "Task")} · ${esc(t.due || "")}</div></div>
                <span class="pill ${isEx ? "pill-coral" : "pill-lime"}">${d === 1 ? "TMR" : d + "D"}</span></div>`;
            }).join("") : `<div class="muted">No upcoming tasks yet.</div>`}</div>
          </div>
          <div class="card">
            <div class="card-head"><h2>Today's Classes (${classes.length})</h2><button class="btn btn-soft" data-go="timetable">Edit</button></div>
            <div class="list">${classes.length ? classes.map((s) => `<div class="item-row"><span class="pill ${s.lab ? "pill-lime" : "pill-accent"}">${fmtClockMin(s.start)}</span>
              <div class="item-main"><div class="item-title">${esc(s.title)}</div><div class="item-sub">${esc(s.code || "")}${s.lab ? " · Lab" : ""}</div></div></div>`).join("") : `<div class="muted">No classes today — great day for deep study!</div>`}</div>
          </div>
        </div>

        <div class="grid-4">
          <button class="tool-tile" id="dOpenWidget"><div class="t-title">⊞ Task Widget</div><div class="t-sub">Floating desktop quick-add</div></button>
          <button class="tool-tile" data-go="wallpaper"><div class="t-title">▣ Auto Wallpaper</div><div class="t-sub">10 themes · PC & Phone</div></button>
          <button class="tool-tile" data-go="documents"><div class="t-title">▤ Cloud PDFs</div><div class="t-sub">190+ VTU notes & papers</div></button>
          <button class="tool-tile" data-go="routine"><div class="t-title">☾ Routine & Sleep</div><div class="t-sub">Track night sleep & naps</div></button>
          <button class="tool-tile" data-go="alarms"><div class="t-title">⏰ Alarms & History</div><div class="t-sub">Verify morning rings</div></button>
          <button class="tool-tile" data-go="gpa"><div class="t-title">∑ GPA & CIE</div><div class="t-sub">SGPA & SEE target calc</div></button>
          <button class="tool-tile" data-go="attendance"><div class="t-title">◔ Attendance</div><div class="t-sub">Safe-bunk & results</div></button>
          <button class="tool-tile" data-go="community"><div class="t-title">💬 Community</div><div class="t-sub">Groups, polls & ranks</div></button>
        </div>
      </div>`;

    $("dAddTask").onclick = () => showTaskModal(null);
    $("dSleepBtn").onclick = toggleSleep;
    $("dStartFocus").onclick = () => switchTab("focus");
    $("dOpenWidget").onclick = () => api("/api/widget/open", { method: "POST" }).then((r) => toast(r.message || "Widget launched!"));
    c.querySelectorAll("[data-go]").forEach((b) => (b.onclick = () => switchTab(b.dataset.go)));
    c.querySelectorAll("[data-toggle-task]").forEach((b) => (b.onclick = () => toggleTaskDone(b.dataset.toggleTask)));
  }

  // ---------------- 2. PROGRESS & INSIGHTS ----------------
  function renderInsights(c) {
    const score = computeReadiness();
    const r = 64, circ = 2 * Math.PI * r;
    const fs = state.workspace.focus_stats_json || {};
    const hist = fs.history || {};
    const last7Sleep = Array.from({ length: 7 }, (_, i) => {
      const d = new Date(); d.setDate(d.getDate() - (6 - i));
      const iso = d.toISOString().slice(0, 10);
      return { lbl: d.toLocaleDateString([], { weekday: "short" }), min: sleepMinutesOn(iso) };
    });
    const maxSleep = Math.max(480, ...last7Sleep.map((x) => x.min));

    const weeks = [];
    for (let w = 11; w >= 0; w--) {
      const col = [];
      for (let d = 6; d >= 0; d--) {
        const dtObj = new Date(); dtObj.setDate(dtObj.getDate() - (w * 7 + d));
        const iso = dtObj.toISOString().slice(0, 10);
        const mins = Number(hist[iso] || (iso === todayIso() ? fs.dailyMinutes || 0 : 0));
        const lvl = mins >= 120 ? "l4" : mins >= 60 ? "l3" : mins >= 30 ? "l2" : mins > 0 ? "l1" : "";
        col.push(`<div class="hm-cell ${lvl}" title="${iso}: ${mins}m"></div>`);
      }
      weeks.push(`<div class="hm-col">${col.join("")}</div>`);
    }

    c.innerHTML = `
      <div class="stack">
        <div class="grid-2">
          <div class="card" style="display:flex;align-items:center;gap:22px">
            <div style="position:relative;width:150px;height:150px;flex-shrink:0">
              <svg width="150" height="150"><circle cx="75" cy="75" r="${r}" stroke="var(--border)" stroke-width="12" fill="none"/>
              <circle cx="75" cy="75" r="${r}" stroke="var(--lime)" stroke-width="12" fill="none" stroke-linecap="round"
                stroke-dasharray="${circ}" stroke-dashoffset="${circ * (1 - score / 100)}" transform="rotate(-90 75 75)"/></svg>
              <div style="position:absolute;inset:0;display:flex;flex-direction:column;align-items:center;justify-content:center">
                <div style="font-size:30px;font-weight:800">${score}</div><div class="muted" style="font-size:10px">READINESS</div>
              </div>
            </div>
            <div>
              <h2>Semester Readiness Score</h2>
              <p class="muted" style="margin-top:6px">Combines daily focus goal, active streak, routine completion, overdue tasks, sleep recovery, and attendance %.</p>
              <div class="row-flex" style="margin-top:10px">
                <span class="pill pill-lime">${Number(fs.streakDays || 0)}d streak</span>
                <span class="pill pill-accent">${Number(fs.totalMinutes || 0)}m total focus</span>
                <span class="pill pill-muted">SGPA ${computeSgpa()}</span>
              </div>
            </div>
          </div>

          <div class="card">
            <div class="card-head"><h2>7-Day Sleep Recovery</h2><span class="pill pill-accent">Avg ${fmtDuration(last7Sleep.reduce((a, x) => a + x.min, 0) / Math.max(1, last7Sleep.filter((x) => x.min > 0).length))}</span></div>
            <div style="display:grid;grid-template-columns:repeat(7,1fr);gap:8px;align-items:end;height:120px;margin-top:10px">
              ${last7Sleep.map((x) => `<div style="display:flex;flex-direction:column;align-items:center;gap:4px;height:100%;justify-content:flex-end">
                <div style="font-size:10px;color:var(--muted)">${x.min ? Math.round(x.min / 60 * 10) / 10 + "h" : ""}</div>
                <div style="width:100%;height:${Math.max(4, Math.round((x.min / maxSleep) * 86))}px;background:${x.min >= 420 ? "var(--lime)" : x.min > 0 ? "var(--accent)" : "var(--border)"};border-radius:6px"></div>
                <div style="font-size:10.5px;color:var(--muted)">${x.lbl}</div>
              </div>`).join("")}
            </div>
          </div>
        </div>

        <div class="card">
          <div class="card-head"><h2>12-Week Study Activity Heatmap</h2><span class="muted">Hover any square for date & minutes</span></div>
          <div class="heatmap">${weeks.join("")}</div>
        </div>
      </div>`;
  }

  // ---------------- 3. PLANNER ----------------
  function renderPlanner(c) {
    const today = todayIso();
    const all = state.workspace.tasks_json || [];
    const filtered = all.filter((t) => {
      if (state.plannerQuery && !`${t.title} ${t.subjectCode || ""} ${t.notes || ""}`.toLowerCase().includes(state.plannerQuery.toLowerCase())) return false;
      const f = state.plannerFilter;
      if (f === "Done") return !!t.done;
      if (t.done && f !== "All") return false;
      if (f === "Overdue") return isTaskLate(t);
      if (f === "Today") return t.due === today && !t.done;
      if (f === "Upcoming") return t.due && t.due > today && !t.done;
      if (f === "Exams") return String(t.kind || "").toLowerCase() === "exam" && !t.done;
      if (f === "Labs") return String(t.kind || "").toLowerCase() === "lab" && !t.done;
      return !t.done || f === "All";
    }).sort((a, b) => Number(!!a.done) - Number(!!b.done) || Number(isTaskLate(b)) - Number(isTaskLate(a)) || String(a.due || "9999").localeCompare(String(b.due || "9999")) || String(a.dueTime || "99:99").localeCompare(String(b.dueTime || "99:99")));

    c.innerHTML = `<div class="card">
      <div class="card-head">
        <div class="row-flex" style="flex:1">
          <input id="pSearch" class="input" style="max-width:280px" placeholder="Search tasks, exams, subjects…" value="${esc(state.plannerQuery)}" />
          <div class="chips">${["All", "Overdue", "Today", "Upcoming", "Exams", "Labs", "Done"].map((f) => `<button class="chip ${state.plannerFilter === f ? "active" : ""}" data-pf="${f}">${f}</button>`).join("")}</div>
        </div>
        <button class="btn btn-lime" id="pAddBtn">+ Add Task / Exam</button>
      </div>
      <div class="list">${filtered.length ? filtered.map((t) => {
        const late = isTaskLate(t);
        const badge = t.due === today && t.dueTime ? "TIME UP" : "OVERDUE";
        return `<div class="item-row ${t.done ? "done" : ""} ${late ? "overdue" : ""}">
          <button class="check-circle ${t.done ? "checked" : ""}" data-t-chk="${esc(t.id)}" title="${t.done ? "Completed" : "Mark done"}">${t.done ? "✓" : ""}</button>
          <div class="item-main"><div class="item-title">${esc(t.title)}</div>
            <div class="item-sub">${esc(t.kind || "Task")} · ${esc(t.priority || "Normal")}${t.due ? " · Due " + esc(t.due) : " · No Limit"}${t.dueTime ? " " + esc(t.dueTime) : ""}${t.subjectCode ? " · " + esc(t.subjectCode) : ""}${late ? " · Mark done to clear" : ""}</div></div>
          ${late ? `<span class="pill pill-coral">${badge}</span>` : ""}
          <button class="btn btn-soft" data-t-edit="${esc(t.id)}">Edit</button>
          <button class="btn btn-danger" data-t-del="${esc(t.id)}">✕</button></div>`;
      }).join("") : `<div class="muted" style="padding:14px">No items match this filter.</div>`}</div>
    </div>`;

    $("pAddBtn").onclick = () => showTaskModal(null);
    $("pSearch").oninput = (e) => { state.plannerQuery = e.target.value; renderPlanner(c); };
    c.querySelectorAll("[data-pf]").forEach((b) => (b.onclick = () => { state.plannerFilter = b.dataset.pf; renderPlanner(c); }));
    c.querySelectorAll("[data-t-chk]").forEach((b) => (b.onclick = () => toggleTaskDone(b.dataset.tChk)));
    c.querySelectorAll("[data-t-edit]").forEach((b) => (b.onclick = () => showTaskModal(all.find((x) => x.id === b.dataset.tEdit))));
    c.querySelectorAll("[data-t-del]").forEach((b) => (b.onclick = () => { saveWorkspace({ tasks_json: all.filter((x) => x.id !== b.dataset.tDel) }); toast("Task deleted · Wallpaper updating…"); }));
  }

  function showTaskModal(task) {
    const t = task || { id: uid(), title: "", kind: "Task", priority: "Normal", due: todayIso(), dueTime: "", subjectCode: "", repeatDays: 0, notes: "", done: false };
    openModal(task ? "Edit Task / Exam" : "New Task / Exam", `
      <form id="taskForm" class="form-stack">
        <div><label class="label">Title</label><input class="input" id="tfTitle" value="${esc(t.title)}" required /></div>
        <div class="row-2">
          <div><label class="label">Kind</label><select class="select" id="tfKind">${["Task", "Personal", "Exam", "Lab", "Assignment", "Revision"].map((k) => `<option ${t.kind === k ? "selected" : ""}>${k}</option>`).join("")}</select></div>
          <div><label class="label">Priority</label><select class="select" id="tfPri">${["High", "Normal", "Low"].map((k) => `<option ${t.priority === k ? "selected" : ""}>${k}</option>`).join("")}</select></div>
        </div>
        <div class="row-2">
          <div><label class="label">Due Date (empty = No Limit)</label><input class="input" type="date" id="tfDue" min="${task ? "" : todayIso()}" value="${esc(t.due || "")}" /></div>
          <div><label class="label">End Time (optional)</label><input class="input" type="time" id="tfTime" value="${esc(t.dueTime || "")}" /></div>
        </div>
        <div class="row-2">
          <div><label class="label">Subject Code</label><input class="input" id="tfCode" value="${esc(t.subjectCode || "")}" placeholder="e.g. 1BCS302" /></div>
          <div><label class="label">Repeat Every N Days (0 = once)</label><input class="input" type="number" min="0" max="365" id="tfRepeat" value="${Number(t.repeatDays || 0)}" /></div>
        </div>
        <div><label class="label">Notes</label><textarea class="textarea" id="tfNotes">${esc(t.notes || "")}</textarea></div>
        <button class="btn btn-lime" type="submit">Save & Sync + Update Wallpaper</button>
      </form>`);
    $("taskForm").onsubmit = (e) => {
      e.preventDefault();
      const dueVal = $("tfDue").value;
      if (!task && dueVal && dueVal < todayIso()) { toast("Due date cannot be in the past."); return; }
      const updated = Object.assign({}, t, { title: $("tfTitle").value.trim(), kind: $("tfKind").value, priority: $("tfPri").value, due: dueVal, dueTime: dueVal ? $("tfTime").value.trim() : "", subjectCode: $("tfCode").value.trim(), repeatDays: Math.max(0, Number($("tfRepeat").value || 0)), notes: $("tfNotes").value.trim() });
      const list = [...(state.workspace.tasks_json || [])];
      const idx = list.findIndex((x) => x.id === updated.id);
      if (idx >= 0) list[idx] = updated; else list.push(updated);
      closeModal(); saveWorkspace({ tasks_json: list }); toast("Saved · Syncing & updating PC wallpaper!");
    };
  }
  function toggleTaskDone(id) {
    saveWorkspace({ tasks_json: (state.workspace.tasks_json || []).map((t) => {
      if (t.id !== id) return t;
      const done = !t.done;
      return Object.assign({}, t, { done, doneAt: done ? Date.now() : 0 });
    }) });
    toast("Task updated · Wallpaper refreshing!");
  }

  // ---------------- 4. TIMETABLE & SCHEDULES ----------------
  function renderTimetable(c) {
    const pp = state.workspace.profile_prefs_json || {};
    const tt = pp.timetable || [];
    const days = ["", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"];
    const schedules = state.workspace.schedules_json || [];
    const holidays = state.workspace.holidays_json || [];

    c.innerHTML = `<div class="stack">
      <div class="card">
        <div class="card-head">
          <h2>Weekly Class Timetable</h2>
          <div class="row-flex">
            <button class="btn btn-soft" id="ttExportBtn">Export JSON</button>
            <button class="btn btn-lime" id="ttAddBtn">+ Add Class</button>
          </div>
        </div>
        <div class="grid-3">
          ${[1,2,3,4,5,6,7].map((day) => {
            const slots = tt.filter((s) => Number(s.day) === day).sort((a, b) => Number(a.start) - Number(b.start));
            return `<div style="background:var(--card-alt);border:1px solid var(--border);border-radius:12px;padding:12px">
              <div class="eyebrow" style="margin-bottom:8px">${days[day]}</div>
              ${slots.length ? slots.map((s) => `<div style="display:flex;align-items:center;justify-content:space-between;gap:6px;padding:6px 0;border-bottom:1px solid var(--border)">
                <div><div style="font-weight:700;font-size:12.5px">${esc(s.title)} ${s.lab ? '<span class="pill pill-lime">LAB</span>' : ""}</div>
                  <div class="muted" style="font-size:11px">${fmtClockMin(s.start)} – ${fmtClockMin(s.end)} ${esc(s.code || "")}</div></div>
                <button class="btn btn-danger" style="padding:4px 7px;font-size:11px" data-tt-del="${esc(s.id)}">✕</button></div>`).join("") : `<div class="muted" style="font-size:11.5px">No classes</div>`}
            </div>`;
          }).join("")}
        </div>
      </div>

      <div class="grid-2">
        <div class="card">
          <div class="card-head"><h2>Study Schedule Windows</h2><button class="btn btn-soft" id="scAddBtn">+ Add Window</button></div>
          <div class="list">${schedules.length ? schedules.map((s) => `<div class="item-row">
            <div class="item-main"><div class="item-title">${esc(s.name)}</div><div class="item-sub">${fmtClockMin(s.start)} – ${fmtClockMin(s.end)}</div></div>
            <button class="btn ${s.enabled ? "btn-lime" : "btn-soft"}" data-sc-tog="${esc(s.id)}">${s.enabled ? "ON" : "OFF"}</button>
            <button class="btn btn-danger" data-sc-del="${esc(s.id)}">✕</button></div>`).join("") : `<div class="muted">No focus schedule windows yet.</div>`}</div>
        </div>
        <div class="card">
          <div class="card-head"><h2>Academic Holidays</h2><button class="btn btn-soft" id="holAddBtn">+ Add Holiday</button></div>
          <div class="list">${holidays.length ? holidays.map((h, i) => `<div class="item-row">
            <div class="item-main"><div class="item-title">${esc(h.name)}</div><div class="item-sub">${esc(h.start)} → ${esc(h.end)}</div></div>
            <button class="btn btn-danger" data-hol-del="${i}">✕</button></div>`).join("") : `<div class="muted">No holidays added yet.</div>`}</div>
        </div>
      </div>
    </div>`;

    $("ttExportBtn").onclick = () => {
      const a = document.createElement("a");
      a.href = URL.createObjectURL(new Blob([JSON.stringify(tt, null, 2)], { type: "application/json" }));
      a.download = "semestra-timetable.json"; a.click();
    };
    $("ttAddBtn").onclick = () => {
      openModal("Add Class Slot", `<form id="ttForm" class="form-stack">
        <div class="row-2"><div><label class="label">Day</label><select class="select" id="ttDay">${[1,2,3,4,5,6,7].map((i) => `<option value="${i}">${days[i]}</option>`).join("")}</select></div>
        <div><label class="label">Subject Code</label><input class="input" id="ttCode" placeholder="1BCS302" /></div></div>
        <div><label class="label">Class Name</label><input class="input" id="ttTitle" required placeholder="Object Oriented Java" /></div>
        <div class="row-2"><div><label class="label">Start</label><input class="input" type="time" id="ttStart" value="09:00" /></div>
        <div><label class="label">End</label><input class="input" type="time" id="ttEnd" value="10:00" /></div></div>
        <label class="row-flex"><input type="checkbox" id="ttLab" /> Mark as Lab session</label>
        <button class="btn btn-lime" type="submit">Add to Timetable</button></form>`);
      $("ttForm").onsubmit = (e) => {
        e.preventDefault();
        const toMin = (v) => { const [hh, mm] = v.split(":").map(Number); return hh * 60 + mm; };
        closeModal();
        saveWorkspace({ profile_prefs_json: Object.assign({}, pp, { timetable: [...tt, { id: uid(), day: Number($("ttDay").value), start: toMin($("ttStart").value), end: toMin($("ttEnd").value), title: $("ttTitle").value.trim(), code: $("ttCode").value.trim(), lab: $("ttLab").checked, subject: true }] }) });
      };
    };
    c.querySelectorAll("[data-tt-del]").forEach((b) => (b.onclick = () => saveWorkspace({ profile_prefs_json: Object.assign({}, pp, { timetable: tt.filter((x) => x.id !== b.dataset.ttDel) }) })));
    $("scAddBtn").onclick = () => {
      openModal("Add Study Schedule Window", `<form id="scForm" class="form-stack">
        <input class="input" id="scName" required placeholder="Evening Deep Study" />
        <div class="row-2"><input class="input" type="time" id="scStart" value="19:00" /><input class="input" type="time" id="scEnd" value="21:30" /></div>
        <button class="btn btn-lime" type="submit">Save Window</button></form>`);
      $("scForm").onsubmit = (e) => {
        e.preventDefault();
        const toMin = (v) => { const [hh, mm] = v.split(":").map(Number); return hh * 60 + mm; };
        closeModal();
        saveWorkspace({ schedules_json: [...schedules, { id: uid(), name: $("scName").value.trim(), start: toMin($("scStart").value), end: toMin($("scEnd").value), days: 127, enabled: true }] });
      };
    };
    c.querySelectorAll("[data-sc-tog]").forEach((b) => (b.onclick = () => saveWorkspace({ schedules_json: schedules.map((x) => (x.id === b.dataset.scTog ? Object.assign({}, x, { enabled: !x.enabled }) : x)) })));
    c.querySelectorAll("[data-sc-del]").forEach((b) => (b.onclick = () => saveWorkspace({ schedules_json: schedules.filter((x) => x.id !== b.dataset.scDel) })));
    $("holAddBtn").onclick = () => {
      openModal("Add Holiday", `<form id="holForm" class="form-stack"><input class="input" id="holName" required />
        <div class="row-2"><input class="input" type="date" id="holStart" value="${todayIso()}" /><input class="input" type="date" id="holEnd" value="${todayIso()}" /></div>
        <button class="btn btn-lime" type="submit">Add Holiday</button></form>`);
      $("holForm").onsubmit = (e) => { e.preventDefault(); closeModal(); saveWorkspace({ holidays_json: [...holidays, { name: $("holName").value.trim(), start: $("holStart").value, end: $("holEnd").value }] }); };
    };
    c.querySelectorAll("[data-hol-del]").forEach((b) => (b.onclick = () => saveWorkspace({ holidays_json: holidays.filter((_, idx) => idx !== Number(b.dataset.holDel)) })));
  }

  // ---------------- 5. FOCUS & SOUNDSCAPES (+ LOCAL AUDIO) ----------------
  function stopSound() {
    if (state.soundNode) { try { state.soundNode.stop(); state.soundNode.disconnect(); } catch (_) {} state.soundNode = null; }
    if (state.customAudio) { state.customAudio.pause(); state.customAudio = null; }
    state.activeSound = "none";
  }

  function startSound(kind) {
    stopSound();
    if (kind === "none") return;
    if (!state.audioCtx) state.audioCtx = new (window.AudioContext || window.webkitAudioContext)();
    const ctx = state.audioCtx;
    if (ctx.state === "suspended") ctx.resume();
    const len = ctx.sampleRate * 4;
    const buf = ctx.createBuffer(1, len, ctx.sampleRate);
    const data = buf.getChannelData(0);
    let last = 0;
    for (let i = 0; i < len; i++) {
      const w = Math.random() * 2 - 1;
      if (kind === "brown" || kind === "rain" || kind === "ocean") { last = (last + 0.02 * w) / 1.02; data[i] = last * 3.0; }
      else data[i] = w * 0.25;
    }
    const src = ctx.createBufferSource(); src.buffer = buf; src.loop = true;
    const filter = ctx.createBiquadFilter();
    filter.type = kind === "rain" ? "bandpass" : "lowpass";
    filter.frequency.value = kind === "rain" ? 1100 : kind === "wind" ? 600 : kind === "ocean" ? 320 : 480;
    const gain = ctx.createGain(); gain.gain.value = state.focusVolume;
    src.connect(filter); filter.connect(gain); gain.connect(ctx.destination); src.start();
    state.soundNode = src; state.gainNode = gain; state.activeSound = kind;
  }

  function renderFocus(c) {
    const fs = state.workspace.focus_stats_json || {};
    const goal = Number(fs.dailyGoal || 180);
    const pct = state.focusTotalSecs ? (state.focusTotalSecs - state.focusSecsLeft) / state.focusTotalSecs : 0;
    const r = 96, circ = 2 * Math.PI * r;
    const mm = String(Math.floor(state.focusSecsLeft / 60)).padStart(2, "0");
    const ss = String(state.focusSecsLeft % 60).padStart(2, "0");

    c.innerHTML = `<div class="grid-2">
      <div class="card">
        <div class="card-head"><h2>Deep Study Timer</h2><span class="pill pill-lime">Goal ${goal}m</span></div>
        <div class="focus-wrap">
          <input id="fSubj" class="input" style="max-width:280px;text-align:center" placeholder="Subject / topic (optional)" value="${esc(state.focusSubject)}" />
          <div class="ring-box">
            <svg width="220" height="220"><circle cx="110" cy="110" r="${r}" stroke="var(--border)" stroke-width="12" fill="none"/>
            <circle cx="110" cy="110" r="${r}" stroke="var(--lime)" stroke-width="12" fill="none" stroke-linecap="round"
              stroke-dasharray="${circ}" stroke-dashoffset="${circ * (1 - pct)}" transform="rotate(-90 110 110)"/></svg>
            <div class="ring-time"><div class="digits" id="fDigits">${mm}:${ss}</div><div class="muted">${state.focusRunning ? "DEEP FOCUS" : "READY"}</div></div>
          </div>
          <div class="chips">${[15, 25, 45, 60, 90].map((m) => `<button class="chip ${state.focusTotalSecs === m * 60 ? "active" : ""}" data-fmin="${m}">${m}m</button>`).join("")}</div>
          <div class="row-flex">
            <button class="btn btn-lime" id="fToggle">${state.focusRunning ? "Pause" : "Start Focus"}</button>
            <button class="btn btn-soft" id="fReset">Reset</button>
            <button class="btn btn-accent" id="fComplete">Log +${Math.round(state.focusTotalSecs / 60)}m</button>
          </div>
        </div>
      </div>

      <div class="stack">
        <div class="card">
          <div class="card-head"><h2>Gapless Focus Soundscapes</h2><span class="pill pill-accent">Web Audio</span></div>
          <div class="chips" style="margin-bottom:12px">
            ${[["none","Off"],["rain","Steady Rain"],["brown","Brown Noise"],["ocean","Ocean Waves"],["wind","Soft Wind"],["lofi","Warm Drone"]].map(([k,l]) => `<button class="chip ${state.activeSound === k ? "active" : ""}" data-snd="${k}">${l}</button>`).join("")}
          </div>
          <label class="label">Volume (${Math.round(state.focusVolume * 100)}%)</label>
          <input id="fVol" type="range" min="0" max="1" step="0.05" value="${state.focusVolume}" style="width:100%" />
          <div style="margin-top:12px">
            <label class="label">Or play audio from your laptop storage</label>
            <input id="fAudioFile" type="file" accept="audio/*" class="input" />
          </div>
        </div>
        <div class="card">
          <div class="card-head"><h2>Focus Progress</h2><button class="btn btn-soft" id="fGoalBtn">Goal: ${goal}m</button></div>
          <div class="grid-3" style="margin-top:6px">
            <div class="kpi"><div class="val" style="color:var(--lime)">${Number(fs.dailyMinutes || 0)}m</div><div class="lbl">Today</div></div>
            <div class="kpi"><div class="val">${Number(fs.weeklyMinutes || 0)}m</div><div class="lbl">This Week</div></div>
            <div class="kpi"><div class="val" style="color:var(--accent)">${Number(fs.streakDays || 0)}d</div><div class="lbl">Streak</div></div>
          </div>
          <div class="bar-bg" style="margin-top:12px"><div class="bar-fill" style="width:${Math.min(100, Math.round(((fs.dailyMinutes || 0) / goal) * 100))}%"></div></div>
        </div>
        <div class="card">
          <div class="card-head"><h2>Focus Parking Lot</h2>${(fs.parkingLot || []).length ? `<button class="btn btn-danger" id="fParkClear">Clear</button>` : ""}</div>
          <p class="muted" style="margin-bottom:8px">Jot down distracting thoughts without breaking focus.</p>
          <form id="fParkForm" class="row-flex" style="margin-bottom:8px"><input id="fParkInp" class="input" style="flex:1" placeholder="Thought to check later…" required /><button class="btn btn-soft" type="submit">Park</button></form>
          <div class="list">${(fs.parkingLot || []).map((p, idx) => `<div class="item-row" style="padding:7px 10px"><div class="item-title" style="flex:1">${esc(p)}</div><button class="btn btn-danger" style="padding:3px 7px;font-size:10px" data-pk-del="${idx}">✕</button></div>`).join("") || `<div class="muted">Parking lot clear.</div>`}</div>
        </div>
      </div>
    </div>`;

    $("fGoalBtn").onclick = () => {
      openModal("Daily Focus Goal", `<form id="fgForm" class="form-stack"><label class="label">Minutes per day</label><input class="input" type="number" id="fgVal" min="15" max="720" value="${goal}" required /><button class="btn btn-lime" type="submit">Save Goal</button></form>`);
      $("fgForm").onsubmit = (e) => { e.preventDefault(); closeModal(); saveWorkspace({ focus_stats_json: Object.assign({}, fs, { dailyGoal: Math.max(15, Number($("fgVal").value || 180)) }) }); };
    };
    $("fParkForm").onsubmit = (e) => {
      e.preventDefault(); const txt = $("fParkInp").value.trim(); if (!txt) return;
      saveWorkspace({ focus_stats_json: Object.assign({}, fs, { parkingLot: [txt, ...(fs.parkingLot || [])].slice(0, 20) }) });
    };
    if ($("fParkClear")) $("fParkClear").onclick = () => saveWorkspace({ focus_stats_json: Object.assign({}, fs, { parkingLot: [] }) });
    c.querySelectorAll("[data-pk-del]").forEach((b) => (b.onclick = () => saveWorkspace({ focus_stats_json: Object.assign({}, fs, { parkingLot: (fs.parkingLot || []).filter((_, i) => i !== Number(b.dataset.pkDel)) }) })));

    $("fSubj").oninput = (e) => { state.focusSubject = e.target.value; };
    $("fVol").oninput = (e) => {
      state.focusVolume = Number(e.target.value);
      if (state.gainNode) state.gainNode.gain.value = state.focusVolume;
      if (state.customAudio) state.customAudio.volume = state.focusVolume;
    };
    $("fAudioFile").onchange = (e) => {
      const f = e.target.files?.[0]; if (!f) return;
      stopSound();
      const aud = new Audio(URL.createObjectURL(f));
      aud.loop = true; aud.volume = state.focusVolume; aud.play();
      state.customAudio = aud; state.activeSound = "custom";
      toast("Looping: " + f.name);
    };
    c.querySelectorAll("[data-fmin]").forEach((b) => (b.onclick = () => {
      clearInterval(state.focusTimerId); state.focusRunning = false;
      state.focusTotalSecs = Number(b.dataset.fmin) * 60; state.focusSecsLeft = state.focusTotalSecs; renderFocus(c);
    }));
    $("fToggle").onclick = () => {
      if (state.focusRunning) { clearInterval(state.focusTimerId); state.focusRunning = false; renderFocus(c); }
      else {
        state.focusRunning = true;
        state.focusTimerId = setInterval(() => {
          state.focusSecsLeft = Math.max(0, state.focusSecsLeft - 1);
          if (state.focusSecsLeft === 0) {
            clearInterval(state.focusTimerId); state.focusRunning = false;
            logFocusMinutes(Math.round(state.focusTotalSecs / 60)); toast("Focus session complete!");
          } else if (state.tab === "focus" && $("fDigits")) {
            $("fDigits").textContent = `${String(Math.floor(state.focusSecsLeft / 60)).padStart(2, "0")}:${String(state.focusSecsLeft % 60).padStart(2, "0")}`;
          }
        }, 1000);
        renderFocus(c);
      }
    };
    $("fReset").onclick = () => { clearInterval(state.focusTimerId); state.focusRunning = false; state.focusSecsLeft = state.focusTotalSecs; renderFocus(c); };
    $("fComplete").onclick = () => logFocusMinutes(Math.round(state.focusTotalSecs / 60));
    c.querySelectorAll("[data-snd]").forEach((b) => (b.onclick = () => { startSound(b.dataset.snd); renderFocus(c); }));
  }

  function logFocusMinutes(mins) {
    const fs = Object.assign({}, state.workspace.focus_stats_json || {});
    const hist = Object.assign({}, fs.history || {});
    hist[todayIso()] = Number(hist[todayIso()] || fs.dailyMinutes || 0) + mins;
    fs.dailyMinutes = Number(fs.dailyMinutes || 0) + mins;
    fs.weeklyMinutes = Number(fs.weeklyMinutes || 0) + mins;
    fs.totalMinutes = Number(fs.totalMinutes || 0) + mins;
    fs.completedSessions = Number(fs.completedSessions || 0) + 1;
    fs.streakDays = Math.max(1, Number(fs.streakDays || 0));
    fs.history = hist;
    saveWorkspace({ focus_stats_json: fs });
    toast(`Logged +${mins} min focus!`);
  }

  // ---------------- 6. ROUTINE & SLEEP ----------------
  function toggleSleep() {
    const pp = Object.assign({}, state.workspace.profile_prefs_json || {});
    const start = Number(pp.sleep_active_start_ms || 0), now = Date.now();
    if (start > 0 && now > start) {
      const dur = now - start;
      pp.sleep_active_start_ms = 0;
      pp.sleep_sessions = [{ start, end: now, dur_ms: dur, date: todayIso() }, ...(pp.sleep_sessions || [])].slice(0, 120);
      saveWorkspace({ profile_prefs_json: pp }); toast(`Logged ${fmtDuration(dur / 60000)} sleep!`);
    } else {
      pp.sleep_active_start_ms = now;
      saveWorkspace({ profile_prefs_json: pp }); toast("Sleep started at " + fmtClockMs(now));
    }
  }

  function renderRoutine(c) {
    const pp = state.workspace.profile_prefs_json || {};
    const sleeping = Number(pp.sleep_active_start_ms || 0) > 0;
    const today = todayIso();
    const sessions = (pp.sleep_sessions || []).filter((s) => s && s.date === today);
    const noteObj = (pp.routine_notes || {})[today] || { mood: "", note: "" };
    const habits = state.workspace.habits_json || [];
    const shownHabits = habits.filter((h) => state.habitFilter === "All" || (h.cue || "Anytime") === state.habitFilter);
    const last7 = Array.from({ length: 7 }, (_, i) => { const d = new Date(); d.setDate(d.getDate() - (6 - i)); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`; });

    c.innerHTML = `<div class="stack">
      <div class="grid-2">
        <div class="card card-hero">
          <div class="card-head">
            <div><div class="eyebrow">SLEEP & RECOVERY</div><h2 style="font-size:28px;margin-top:4px">${fmtDuration(sleepMinutesOn(today))}</h2></div>
            <span class="pill ${sleeping ? "pill-amber" : "pill-lime"}">${sleeping ? "SLEEPING" : "AWAKE"}</span>
          </div>
          <p class="muted" style="color:#cbd5e1;margin-bottom:12px">${sleeping ? "Sleeping since " + fmtClockMs(pp.sleep_active_start_ms) : "Night sleep + daytime naps summed automatically. Syncs to phone widget."}</p>
          <div class="row-flex">
            <button class="btn ${sleeping ? "btn-lime" : "btn-accent"}" id="rSleepToggle">${sleeping ? "☀ I'm Awake — stop & save" : "☾ Go to Sleep"}</button>
            <button class="btn btn-soft" id="rManualSleep" style="background:rgba(255,255,255,0.12);color:#fff">+ Log Past Nap/Sleep</button>
          </div>
          ${sessions.length ? `<div style="margin-top:12px;font-size:12px;color:#e2e8f0">${sessions.map((s, idx) => `<div style="display:flex;justify-content:space-between;margin-top:4px">
            <span>${Math.round(s.dur_ms / 60000) < 180 ? "Nap" : "Sleep"}: ${fmtClockMs(s.start)} → ${fmtClockMs(s.end)} (${fmtDuration(s.dur_ms / 60000)})</span>
            <button class="btn btn-danger" style="padding:2px 6px;font-size:10px" data-sl-del="${idx}">✕</button></div>`).join("")}</div>` : ""}
        </div>

        <div class="card">
          <h2>Daily Life Check-in</h2>
          <p class="muted" style="margin:4px 0 10px">How are you feeling today?</p>
          <div class="chips" style="margin-bottom:10px">${["Energized","Good","Tired","Stressed"].map((m) => `<button class="chip ${noteObj.mood === m ? "active" : ""}" data-mood="${m}">${m}</button>`).join("")}</div>
          <input id="rNote" class="input" value="${esc(noteObj.note || "")}" placeholder="One-line journal (wins, blockers, energy…)" />
          <button class="btn btn-soft" id="rSaveNote" style="margin-top:10px">Save Check-in</button>
        </div>
      </div>

      <div class="card">
        <div class="card-head">
          <h2>Daily Routine Checklist (${habits.filter((h) => (h.doneDates || h.days || []).includes(today)).length}/${habits.length})</h2>
          <div class="row-flex">
            <button class="btn btn-soft" id="hAddBtn">+ New Routine</button>
            <button class="btn btn-lime" id="hMarkAll">✓ Mark All Done</button>
          </div>
        </div>
        <div class="chips" style="margin-bottom:10px">${["All","Morning","Study","Evening","Anytime"].map((f) => `<button class="chip ${state.habitFilter === f ? "active" : ""}" data-hf="${f}">${f}</button>`).join("")}</div>
        <div class="list">${shownHabits.map((h) => {
          const dates = h.doneDates || h.days || [];
          const done = dates.includes(today);
          return `<div class="item-row ${done ? "done" : ""}">
            <button class="check-circle ${done ? "checked" : ""}" data-h-tog="${esc(h.id)}">${done ? "✓" : ""}</button>
            <div class="item-main"><div class="item-title">${esc(h.title)}</div><div class="item-sub">${esc(h.cue || "Anytime")}</div></div>
            <div class="dot-row">${last7.map((d) => `<span class="h-dot ${dates.includes(d) ? "on" : ""}" title="${d}" data-h-dot="${esc(h.id)}|${d}"></span>`).join("")}</div>
            <button class="btn btn-danger" data-h-del="${esc(h.id)}">✕</button></div>`;
        }).join("") || `<div class="muted">No routines in this filter.</div>`}</div>
      </div>
    </div>`;

    $("rSleepToggle").onclick = toggleSleep;
    $("rManualSleep").onclick = () => {
      openModal("Log Past Sleep / Nap", `<form id="msForm" class="form-stack">
        <label class="label">Duration (minutes)</label><input class="input" type="number" id="msMins" value="30" min="5" max="900" required />
        <button class="btn btn-lime" type="submit">Add to Today's Total</button></form>`);
      $("msForm").onsubmit = (e) => {
        e.preventDefault();
        const mins = Number($("msMins").value || 30), now = Date.now(), dur = mins * 60000;
        closeModal();
        saveWorkspace({ profile_prefs_json: Object.assign({}, pp, { sleep_sessions: [{ start: now - dur, end: now, dur_ms: dur, date: today }, ...(pp.sleep_sessions || [])] }) });
        toast(`Added ${fmtDuration(mins)}!`);
      };
    };
    c.querySelectorAll("[data-sl-del]").forEach((b) => (b.onclick = () => {
      const target = sessions[Number(b.dataset.slDel)];
      saveWorkspace({ profile_prefs_json: Object.assign({}, pp, { sleep_sessions: (pp.sleep_sessions || []).filter((s) => s !== target) }) });
    }));
    let selectedMood = noteObj.mood || "";
    c.querySelectorAll("[data-mood]").forEach((b) => (b.onclick = () => { selectedMood = b.dataset.mood; c.querySelectorAll("[data-mood]").forEach((x) => x.classList.toggle("active", x.dataset.mood === selectedMood)); }));
    $("rSaveNote").onclick = () => {
      const notes = Object.assign({}, pp.routine_notes || {}); notes[today] = { mood: selectedMood, note: $("rNote").value.trim() };
      saveWorkspace({ profile_prefs_json: Object.assign({}, pp, { routine_notes: notes }) }); toast("Daily check-in saved!");
    };
    c.querySelectorAll("[data-hf]").forEach((b) => (b.onclick = () => { state.habitFilter = b.dataset.hf; renderRoutine(c); }));
    $("hAddBtn").onclick = () => {
      openModal("New Daily Routine", `<form id="hForm" class="form-stack"><input class="input" id="hTitle" placeholder="e.g. 30 min DSA practice" required />
        <select class="select" id="hCue"><option>Morning</option><option>Study</option><option>Evening</option><option>Anytime</option></select>
        <button class="btn btn-lime" type="submit">Add Routine</button></form>`);
      $("hForm").onsubmit = (e) => { e.preventDefault(); closeModal(); saveWorkspace({ habits_json: [...habits, { id: uid(), title: $("hTitle").value.trim(), cue: $("hCue").value, doneDates: [] }] }); };
    };
    $("hMarkAll").onclick = () => saveWorkspace({ habits_json: habits.map((h) => ({ ...h, doneDates: [...new Set([...(h.doneDates || h.days || []), today])] })) });
    c.querySelectorAll("[data-h-tog]").forEach((b) => (b.onclick = () => saveWorkspace({ habits_json: habits.map((h) => { if (h.id !== b.dataset.hTog) return h; const s = new Set(h.doneDates || h.days || []); s.has(today) ? s.delete(today) : s.add(today); return { ...h, doneDates: [...s] }; }) })));
    c.querySelectorAll("[data-h-dot]").forEach((b) => (b.onclick = () => { const [id, d] = b.dataset.hDot.split("|"); saveWorkspace({ habits_json: habits.map((h) => { if (h.id !== id) return h; const s = new Set(h.doneDates || h.days || []); s.has(d) ? s.delete(d) : s.add(d); return { ...h, doneDates: [...s] }; }) }); }));
    c.querySelectorAll("[data-h-del]").forEach((b) => (b.onclick = () => saveWorkspace({ habits_json: habits.filter((h) => h.id !== b.dataset.hDel) })));
  }

  // ---------------- 7. ALARMS & HISTORY ----------------
  function renderAlarms(c) {
    const alarms = state.workspace.alarms_json || [];
    const pp = state.workspace.profile_prefs_json || {};
    const hist = pp.alarm_history || [];
    c.innerHTML = `<div class="grid-2">
      <div class="card">
        <div class="card-head"><h2>Synced Phone Alarms (${alarms.length})</h2><button class="btn btn-lime" id="alAddBtn">+ Add Alarm</button></div>
        <div class="list">${alarms.map((a) => `<div class="item-row">
          <div class="item-main"><div class="item-title">${String(a.hour || 0).padStart(2, "0")}:${String(a.minute || 0).padStart(2, "0")} · ${esc(a.label || "Study alarm")}</div>
            <div class="item-sub">${a.strict ? "🔒 STRICT PUZZLE" : "EASY"}${a.puzzle ? " · " + esc(a.puzzle) : ""}</div></div>
          <button class="btn ${a.enabled ? "btn-lime" : "btn-soft"}" data-al-tog="${esc(a.id)}">${a.enabled ? "ON" : "OFF"}</button>
          <button class="btn btn-danger" data-al-del="${esc(a.id)}">✕</button></div>`).join("") || `<div class="muted">No alarms synced yet.</div>`}</div>
      </div>
      <div class="card">
        <div class="card-head"><h2>Alarm History · Did it ring?</h2>${hist.length ? `<button class="btn btn-danger" id="alClearHist">Clear</button>` : ""}</div>
        <div class="list">${hist.map((h) => {
          const st = h.status || "RANG";
          const cls = st === "DISMISSED" ? "pill-lime" : st === "MISSED" ? "pill-coral" : st === "SNOOZED" ? "pill-amber" : "pill-accent";
          return `<div class="item-row"><div class="item-main"><div class="item-title">${esc(h.label || "Alarm")} ${h.scheduled ? "(" + esc(h.scheduled) + ")" : ""}</div>
            <div class="item-sub">${esc(fmtDateTime(h.at))}${h.detail ? " · " + esc(h.detail) : ""}</div></div><span class="pill ${cls}">${esc(st)}</span></div>`;
        }).join("") || `<div class="muted">No alarm history logged yet.</div>`}</div>
      </div>
    </div>`;
    $("alAddBtn").onclick = () => {
      openModal("Add Study Alarm", `<form id="alForm" class="form-stack"><input class="input" id="alLabel" placeholder="Morning revision" required /><input class="input" type="time" id="alTime" value="06:00" />
        <label class="row-flex"><input type="checkbox" id="alStrict" checked /> Strict Mode (puzzle required)</label>
        <select class="select" id="alPuzzle"><option value="math">Math puzzle</option><option value="photo">Photo match</option><option value="memory">Memory sequence</option></select>
        <button class="btn btn-lime" type="submit">Add Alarm</button></form>`);
      $("alForm").onsubmit = (e) => { e.preventDefault(); const [hh, mm] = $("alTime").value.split(":").map(Number); closeModal(); saveWorkspace({ alarms_json: [...alarms, { id: uid(), label: $("alLabel").value.trim(), hour: hh, minute: mm, daysMask: 127, enabled: true, strict: $("alStrict").checked, puzzle: $("alPuzzle").value, vibrate: true }] }); };
    };
    if ($("alClearHist")) $("alClearHist").onclick = () => saveWorkspace({ profile_prefs_json: Object.assign({}, pp, { alarm_history: [] }) });
    c.querySelectorAll("[data-al-tog]").forEach((b) => (b.onclick = () => saveWorkspace({ alarms_json: alarms.map((a) => (a.id === b.dataset.alTog ? Object.assign({}, a, { enabled: !a.enabled }) : a)) })));
    c.querySelectorAll("[data-al-del]").forEach((b) => (b.onclick = () => saveWorkspace({ alarms_json: alarms.filter((a) => a.id !== b.dataset.alDel) })));
  }

  // ---------------- 8. GPA & CIE ----------------
  function renderGpa(c) {
    const subs = state.workspace.gpa_subjects_json || [];
    const prior = state.workspace.gpa_prior_json || { priorCredits: 0, priorCgpa: 0, targetCgpa: 8.5 };
    const sgpa = Number(computeSgpa());
    const semCr = subs.reduce((a, s) => a + Number(s.credits || 0), 0);
    const pCr = Number(prior.priorCredits || 0), pCg = Number(prior.priorCgpa || 0), tgt = Number(prior.targetCgpa || 8.5);
    const cgpa = pCr + semCr > 0 ? ((pCr * pCg + semCr * sgpa) / (pCr + semCr)).toFixed(2) : sgpa.toFixed(2);
    const reqSgpa = semCr > 0 ? ((tgt * (pCr + semCr) - pCr * pCg) / semCr).toFixed(2) : "-";
    c.innerHTML = `<div class="stack">
      <div class="grid-4">
        <div class="kpi"><div class="val" style="color:var(--lime)">${sgpa.toFixed(2)}</div><div class="lbl">Current SGPA</div></div>
        <div class="kpi"><div class="val" style="color:var(--accent)">${cgpa}</div><div class="lbl">Projected CGPA</div></div>
        <div class="kpi"><div class="val">${semCr}</div><div class="lbl">Sem Credits</div></div>
        <div class="kpi"><div class="val" style="color:var(--amber)">${reqSgpa}</div><div class="lbl">SGPA for ${tgt} CGPA</div></div>
      </div>
      <div class="card">
        <div class="card-head">
          <h2>Subjects & CIE Internals</h2>
          <div class="row-flex">
            <button class="btn btn-soft" id="gpaPriorBtn">Prior & Target CGPA</button>
            <button class="btn btn-lime" id="gpaAddBtn">+ Add Subject</button>
          </div>
        </div>
        <table class="tbl"><thead><tr><th>Code</th><th>Subject</th><th>Cr</th><th>Grade</th><th>CIE (/50)</th><th>SEE Target</th><th></th></tr></thead><tbody>
        ${subs.map((s) => { const cie = Number(s.cie ?? -1); const need = cie >= 0 ? Math.max(35, (80 - cie) * 2) : null;
          return `<tr><td>${esc(s.code || "-")}</td><td><b>${esc(s.name)}</b></td><td>${s.credits}</td><td><span class="pill pill-accent">${esc(s.grade)}</span></td><td>${cie >= 0 ? cie + "/50" : "-"}</td>
          <td>${cie >= 0 ? `<button class="btn btn-soft" style="padding:3px 8px;font-size:11px" data-see="${cie}">${need > 100 ? "Grades" : "A+: " + need + "/100"}</button>` : "-"}</td>
          <td><button class="btn btn-danger" style="padding:4px 8px" data-gpa-del="${esc(s.id)}">✕</button></td></tr>`;
        }).join("") || `<tr><td colspan="7" class="muted">No subjects added yet.</td></tr>`}
        </tbody></table>
      </div>
    </div>`;
    $("gpaPriorBtn").onclick = () => {
      openModal("Prior & Target CGPA", `<form id="gpForm" class="form-stack">
        <label class="label">Prior Credits Earned</label><input class="input" type="number" step="0.5" id="gpCr" value="${pCr}" />
        <label class="label">Prior CGPA</label><input class="input" type="number" step="0.01" min="0" max="10" id="gpCg" value="${pCg}" />
        <label class="label">Target CGPA</label><input class="input" type="number" step="0.01" min="0" max="10" id="gpTg" value="${tgt}" />
        <button class="btn btn-lime" type="submit">Save & Compute</button></form>`);
      $("gpForm").onsubmit = (e) => { e.preventDefault(); closeModal(); saveWorkspace({ gpa_prior_json: { priorCredits: Number($("gpCr").value || 0), priorCgpa: Number($("gpCg").value || 0), targetCgpa: Number($("gpTg").value || 8.5) } }); };
    };
    c.querySelectorAll("[data-see]").forEach((b) => (b.onclick = () => {
      const cie = Number(b.dataset.see);
      const rows = [[90,"O (10)"],[80,"A+ (9)"],[70,"A (8)"],[60,"B+ (7)"],[55,"B (6)"],[50,"C (5)"],[40,"P (4)"]].map(([cut,lbl]) => {
        const s100 = Math.max(35, (cut - cie) * 2);
        return `<tr><td><b>${lbl}</b></td><td>${s100 > 100 ? '<span class="pill pill-coral">Not reachable</span>' : `<span class="pill pill-lime">${s100} / 100</span>`}</td></tr>`;
      }).join("");
      openModal(`SEE Marks Needed (CIE: ${cie}/50)`, `<p class="muted" style="margin-bottom:10px">Minimum 35/100 in SEE required.</p><table class="tbl"><thead><tr><th>Grade</th><th>SEE Needed</th></tr></thead><tbody>${rows}</tbody></table>`);
    }));
    $("gpaAddBtn").onclick = () => {
      openModal("Add Subject Grade / CIE", `<form id="gForm" class="form-stack"><div class="row-2"><input class="input" id="gCode" placeholder="1BCS302" /><input class="input" id="gCredits" type="number" step="0.5" value="4" /></div>
        <input class="input" id="gName" placeholder="Subject name" required /><div class="row-2"><select class="select" id="gGrade">${["O","A+","A","B+","B","C","P","F"].map((g) => `<option>${g}</option>`).join("")}</select><input class="input" id="gCie" type="number" min="0" max="50" placeholder="CIE /50" /></div>
        <button class="btn btn-lime" type="submit">Add Subject</button></form>`);
      $("gForm").onsubmit = (e) => { e.preventDefault(); closeModal(); saveWorkspace({ gpa_subjects_json: [...subs, { id: uid(), code: $("gCode").value.trim(), name: $("gName").value.trim(), credits: Number($("gCredits").value || 4), grade: $("gGrade").value, cie: $("gCie").value === "" ? -1 : Number($("gCie").value) }] }); };
    };
    c.querySelectorAll("[data-gpa-del]").forEach((b) => (b.onclick = () => saveWorkspace({ gpa_subjects_json: subs.filter((s) => s.id !== b.dataset.gpaDel) })));
  }

  // ---------------- 9. ATTENDANCE & SAFE-BUNK ----------------
  function renderAttendance(c) {
    const att = state.workspace.attendance_json || {};
    const res = state.workspace.results_json || {};
    const subjects = att.subjects || att.courses || [];
    const resList = res.subjects || res.results || res.courses || [];
    c.innerHTML = `<div class="stack">
      <div class="grid-2">
        <div class="card">
          <div class="card-head"><h2>Official Attendance</h2><span class="pill ${(att.overallPercent || 0) >= 75 ? "pill-lime" : "pill-coral"}">${att.overallPercent || 0}%</span></div>
          <div class="list">${subjects.map((s) => { const pct = Number(s.percent ?? s.percentage ?? 0);
            return `<div class="item-row"><div class="item-main"><div class="item-title">${esc(s.name || s.subject || s.code)}</div><div class="bar-bg" style="margin-top:6px"><div class="bar-fill" style="width:${Math.min(100, pct)}%;background:${pct >= 75 ? "var(--lime)" : "var(--coral)"}"></div></div></div><span class="pill ${pct >= 75 ? "pill-lime" : "pill-coral"}">${pct}%</span></div>`;
          }).join("") || `<div class="muted">Sync attendance from your college portal on the Android app.</div>`}</div>
        </div>
        <div class="card">
          <h2>Safe-Bunk / Recovery Calculator</h2>
          <p class="muted" style="margin:4px 0 10px">Instant verdict for any subject (target 75%).</p>
          <div class="row-2"><input id="sbAtt" class="input" type="number" placeholder="Attended" value="22" /><input id="sbTot" class="input" type="number" placeholder="Total" value="28" /></div>
          <button class="btn btn-lime" id="sbCalc" style="margin-top:10px">Calculate</button>
          <div id="sbOut" class="muted" style="margin-top:10px;font-size:13.5px"></div>
        </div>
      </div>
      <div class="card">
        <h2>Exam Results</h2>
        ${resList.length ? `<table class="tbl" style="margin-top:8px"><thead><tr><th>Subject</th><th>CIE</th><th>SEE</th><th>Total</th><th>Result</th></tr></thead><tbody>
          ${resList.map((r) => `<tr><td>${esc(r.name || r.subject || r.code)}</td><td>${esc(r.cie ?? r.internal ?? "-")}</td><td>${esc(r.see ?? r.external ?? "-")}</td><td><b>${esc(r.total ?? "-")}</b></td><td><span class="pill pill-lime">${esc(r.result || r.grade || "P")}</span></td></tr>`).join("")}
        </tbody></table>` : `<div class="muted" style="margin-top:6px">${Object.keys(res).length ? "Synced summary available on phone." : "No exam results synced yet."}</div>`}
      </div>
    </div>`;
    $("sbCalc").onclick = () => {
      const a = Number($("sbAtt").value || 0), t = Number($("sbTot").value || 0);
      if (t <= 0) { $("sbOut").textContent = "Enter total classes > 0."; return; }
      const pct = (a / t) * 100;
      if (pct >= 75) { const bunks = Math.floor(a / 0.75 - t); $("sbOut").innerHTML = `<span class="pill pill-lime">${pct.toFixed(1)}% SAFE</span> You can safely miss <b>${bunks}</b> more class(es).`; }
      else { const need = Math.ceil((0.75 * t - a) / 0.25); $("sbOut").innerHTML = `<span class="pill pill-coral">${pct.toFixed(1)}% SHORT</span> Attend the next <b>${need}</b> consecutive class(es) to hit 75%.`; }
    };
  }

  // ---------------- 10. FLASHCARDS ----------------
  function renderFlashcards(c) {
    const cards = state.workspace.cards_json || [];
    if (state.cardIdx >= cards.length) state.cardIdx = 0;
    const cur = cards[state.cardIdx];
    c.innerHTML = `<div class="card">
      <div class="card-head"><h2>Active Recall Deck (${cards.length} cards)</h2><button class="btn btn-lime" id="fcAddBtn">+ New Card</button></div>
      ${cur ? `<div class="flashcard" id="fcBox"><div class="eyebrow">${state.cardFlipped ? "ANSWER" : "QUESTION · CLICK TO FLIP"}</div>
        <div style="font-size:20px;font-weight:700;margin-top:12px">${esc(state.cardFlipped ? (cur.back || cur.answer) : (cur.front || cur.question))}</div>
        ${cur.subject ? `<div class="muted" style="margin-top:12px">${esc(cur.subject)}</div>` : ""}</div>
        <div class="row-flex" style="justify-content:center;margin-top:14px">
          <button class="btn btn-danger" id="fcAgain">Again</button><button class="btn btn-accent" id="fcGood">Good (2×)</button>
          <button class="btn btn-lime" id="fcEasy">Easy (3×)</button><button class="btn btn-soft" id="fcDel">Delete</button></div>`
        : `<div class="muted" style="padding:20px;text-align:center">No flashcards yet!</div>`}
    </div>`;
    $("fcAddBtn").onclick = () => {
      openModal("New Flashcard", `<form id="fcForm" class="form-stack"><input class="input" id="fcSub" placeholder="Subject" /><textarea class="textarea" id="fcFront" placeholder="Question" required></textarea><textarea class="textarea" id="fcBack" placeholder="Answer" required></textarea><button class="btn btn-lime" type="submit">Add Card</button></form>`);
      $("fcForm").onsubmit = (e) => { e.preventDefault(); closeModal(); saveWorkspace({ cards_json: [...cards, { id: uid(), subject: $("fcSub").value.trim(), front: $("fcFront").value.trim(), back: $("fcBack").value.trim(), interval: 0, reviews: 0, due: todayIso() }] }); };
    };
    if (cur) {
      $("fcBox").onclick = () => { state.cardFlipped = !state.cardFlipped; renderFlashcards(c); };
      const rate = (q) => {
        const next = cards.map((x) => { if (x.id !== cur.id) return x; const prev = Number(x.interval || 0); const iv = q <= 0 ? 0 : q >= 2 ? Math.min(90, Math.max(4, prev * 3)) : Math.min(90, Math.max(1, prev * 2)); const d = new Date(); d.setDate(d.getDate() + iv); return { ...x, interval: iv, reviews: Number(x.reviews || 0) + 1, due: d.toISOString().slice(0, 10) }; });
        state.cardFlipped = false; state.cardIdx = (state.cardIdx + 1) % cards.length; saveWorkspace({ cards_json: next });
      };
      $("fcAgain").onclick = () => rate(0); $("fcGood").onclick = () => rate(1); $("fcEasy").onclick = () => rate(2);
      $("fcDel").onclick = () => { state.cardFlipped = false; saveWorkspace({ cards_json: cards.filter((x) => x.id !== cur.id) }); };
    }
  }

  // ---------------- 11. CLOUD PDFs (SAVE TO DOWNLOADS) ----------------
  async function loadDocuments() {
    const res = await sbProxy("GET", "/rest/v1/documents?select=*&order=created_at.desc&limit=300");
    if (res.ok && Array.isArray(res.data)) { state.docs = res.data; if (state.tab === "documents") renderDocuments($("content")); }
    else toast(res.message || "Could not load documents.");
  }

  function renderDocuments(c) {
    if (!state.signedIn) { c.innerHTML = `<div class="card"><h2>Sign in to access 190+ Cloud PDFs</h2></div>`; return; }
    const subjects = ["All", ...new Set(state.docs.map((d) => d.subject).filter(Boolean))];
    const list = state.docs.filter((d) => (state.docSubject === "All" || d.subject === state.docSubject) && (!state.docQuery || `${d.title} ${d.subject}`.toLowerCase().includes(state.docQuery.toLowerCase())));
    c.innerHTML = `<div class="card">
      <div class="card-head">
        <input id="dSearch" class="input" style="max-width:340px" placeholder="Search PDFs by title or subject…" value="${esc(state.docQuery)}" />
        <div class="row-flex">
          <button class="btn btn-lime" id="dUploadBtn">+ Upload / Contribute PDF</button>
          <button class="btn btn-soft" id="dReload">↻ Refresh (${state.docs.length})</button>
        </div>
      </div>
      <div class="chips" style="margin-bottom:12px">${subjects.slice(0, 12).map((s) => `<button class="chip ${state.docSubject === s ? "active" : ""}" data-dsub="${esc(s)}">${esc(s)}</button>`).join("")}</div>
      <div class="list">${list.slice(0, 80).map((d) => {
        const mine = d.owner_id === state.user.id;
        return `<div class="item-row">
          <div class="item-main"><div class="item-title">${esc(d.title)}</div><div class="item-sub">${esc(d.subject || "General")} · ${Math.max(1, Math.round((d.file_size || 0) / 1024))} KB · ${esc(String(d.status || d.visibility || "shared").toUpperCase())}</div></div>
          <button class="btn btn-accent" data-d-open="${esc(d.id)}" data-d-title="${esc(d.title)}">Save & Open</button>
          ${mine ? `<button class="btn btn-danger" data-d-del="${esc(d.id)}">✕</button>` : ""}</div>`;
      }).join("") || `<div class="muted">No PDFs match your filter.</div>`}</div>
    </div>`;
    $("dReload").onclick = loadDocuments;
    $("dSearch").oninput = (e) => { state.docQuery = e.target.value; renderDocuments(c); };
    $("dUploadBtn").onclick = () => {
      openModal("Upload PDF (Private or Contribute)", `<form id="duForm" class="form-stack">
        <input class="input" type="file" id="duFile" accept="application/pdf" required />
        <input class="input" id="duTitle" placeholder="Document title" required />
        <input class="input" id="duSubj" placeholder="Subject (e.g. Operating Systems)" />
        <textarea class="textarea" id="duDesc" placeholder="Description (optional)"></textarea>
        <label class="row-flex"><input type="checkbox" id="duContrib" /> Contribute for all students (admin approval)</label>
        <button class="btn btn-lime" type="submit" id="duBtn">Upload PDF (max 10 MB)</button></form>`);
      $("duForm").onsubmit = async (e) => {
        e.preventDefault();
        const file = $("duFile").files?.[0];
        if (!file) return;
        if (file.size > 10 * 1024 * 1024) { toast("PDF must be under 10 MB."); return; }
        $("duBtn").disabled = true; $("duBtn").textContent = "Uploading…";
        const buf = await file.arrayBuffer();
        const b64 = btoa(new Uint8Array(buf).reduce((s, b) => s + String.fromCharCode(b), ""));
        const r = await api("/api/documents/upload", { method: "POST", body: {
          file_name: file.name, title: $("duTitle").value.trim(), subject: $("duSubj").value.trim(),
          description: $("duDesc").value.trim(), contribute: $("duContrib").checked, base64: b64,
        } });
        closeModal(); toast(r.message || (r.ok ? "Uploaded!" : "Upload failed"));
        if (r.ok) loadDocuments();
      };
    };
    c.querySelectorAll("[data-dsub]").forEach((b) => (b.onclick = () => { state.docSubject = b.dataset.dsub; renderDocuments(c); }));
    c.querySelectorAll("[data-d-open]").forEach((b) => (b.onclick = async () => {
      toast("Downloading PDF…");
      const r = await api("/api/documents/download", { method: "POST", body: { document_id: b.dataset.dOpen, title: b.dataset.dTitle } });
      toast(r.message || "Done");
      if (r.ok && r.url && !r.path) window.open(r.url, "_blank");
    }));
    c.querySelectorAll("[data-d-del]").forEach((b) => (b.onclick = async () => {
      const r = await sbProxy("POST", "/functions/v1/delete-document", { document_id: b.dataset.dDel });
      toast(r.ok ? "Deleted!" : (r.message || "Delete failed"));
      if (r.ok) loadDocuments();
    }));
  }

  // ---------------- 12. PRO COMMUNITY & SAVED MESSAGES ----------------
  async function loadCommunities() {
    const r = await sbProxy("GET", "/rest/v1/communities?select=*&order=created_at.desc&limit=100");
    if (r.ok && Array.isArray(r.data)) { state.comms = r.data; if (state.tab === "community") renderCommunity($("content")); }
  }
  async function loadLeaderboard() {
    const r = await sbProxy("GET", "/rest/v1/study_leaderboard?select=*&order=focus_week.desc&limit=40");
    if (r.ok && Array.isArray(r.data)) { state.leaderboard = r.data; if (state.tab === "community") renderCommunity($("content")); }
  }
  async function loadSavedMessages() {
    const r = await sbProxy("GET", "/rest/v1/saved_messages?select=*&order=created_at.desc&limit=60");
    if (r.ok && Array.isArray(r.data)) { state.savedMessages = r.data; if (state.tab === "community") renderCommunity($("content")); }
  }
  async function loadDms() {
    const r = await sbProxy("GET", "/rest/v1/dm_requests?select=*&order=updated_at.desc&limit=50");
    if (r.ok && Array.isArray(r.data)) { state.dms = r.data; if (state.tab === "community") renderCommunity($("content")); }
  }
  async function loadSocialExtras() {
    const [p, s, st] = await Promise.all([
      sbProxy("GET", "/rest/v1/study_posts?select=*&order=created_at.desc&limit=40"),
      sbProxy("GET", "/rest/v1/study_stories?select=*&order=created_at.desc&limit=30"),
      sbProxy("GET", "/rest/v1/starred_messages?select=*&order=created_at.desc&limit=60"),
    ]);
    state.studyPosts = p.ok && Array.isArray(p.data) ? p.data : [];
    state.studyStories = s.ok && Array.isArray(s.data) ? s.data : [];
    state.starredMessages = st.ok && Array.isArray(st.data) ? st.data : [];
    if (state.tab === "community") renderCommunity($("content"));
  }
  async function openDmThread(dm) {
    state.activeDm = dm; state.activeComm = null; state.commSubTab = "dms";
    const r = await sbProxy("GET", `/rest/v1/dm_messages?thread_id=eq.${encodeURIComponent(dm.id)}&select=*&order=created_at.asc&limit=100`);
    state.dmMessages = r.ok && Array.isArray(r.data) ? r.data : [];
    // Mark incoming unread messages as read (read receipts ✓✓)
    const unreadIds = state.dmMessages.filter((m) => m.sender_id !== state.user.id && !m.read_at).map((m) => m.id);
    if (unreadIds.length) {
      sbProxy("PATCH", `/rest/v1/dm_messages?id=in.(${unreadIds.map(encodeURIComponent).join(",")})`, { read_at: new Date().toISOString() });
    }
    renderCommunity($("content"));
  }
  async function openRoom(comm) {
    state.activeComm = comm; state.activeDm = null; state.commSubTab = "rooms";
    const r = await sbProxy("GET", `/rest/v1/community_messages?community_id=eq.${encodeURIComponent(comm.id)}&select=*&order=created_at.asc&limit=100`);
    state.messages = r.ok && Array.isArray(r.data) ? r.data : [];
    renderCommunity($("content"));
    if (state.chatPollId) clearInterval(state.chatPollId);
    state.chatPollId = setInterval(async () => {
      if (state.tab !== "community") return;
      if (state.activeComm) {
        const rr = await sbProxy("GET", `/rest/v1/community_messages?community_id=eq.${encodeURIComponent(state.activeComm.id)}&select=*&order=created_at.asc&limit=100`);
        if (rr.ok && Array.isArray(rr.data) && rr.data.length !== state.messages.length) { state.messages = rr.data; renderCommunity($("content")); }
      } else if (state.activeDm) {
        const rr = await sbProxy("GET", `/rest/v1/dm_messages?thread_id=eq.${encodeURIComponent(state.activeDm.id)}&select=*&order=created_at.asc&limit=100`);
        if (rr.ok && Array.isArray(rr.data) && rr.data.length !== (state.dmMessages || []).length) { state.dmMessages = rr.data; renderCommunity($("content")); }
      }
    }, 4500);
  }

  function renderCommunity(c) {
    if (!state.signedIn) { c.innerHTML = `<div class="card"><h2>Sign in to join Semestra Community</h2></div>`; return; }
    c.innerHTML = `<div class="chat-shell">
      <div class="card stack" style="overflow-y:auto">
        <div class="chips">
          <button class="chip ${state.commSubTab === "rooms" ? "active" : ""}" data-cst="rooms">Groups</button>
          <button class="chip ${state.commSubTab === "dms" ? "active" : ""}" data-cst="dms">DMs</button>
          <button class="chip ${state.commSubTab === "feed" ? "active" : ""}" data-cst="feed">Feed</button>
          <button class="chip ${state.commSubTab === "stories" ? "active" : ""}" data-cst="stories">Stories</button>
          <button class="chip ${state.commSubTab === "saved" ? "active" : ""}" data-cst="saved">Saved</button>
          <button class="chip ${state.commSubTab === "starred" ? "active" : ""}" data-cst="starred">Starred</button>
          <button class="chip ${state.commSubTab === "leaderboard" ? "active" : ""}" data-cst="leaderboard">Ranks</button>
        </div>
        <div class="row-flex">
          <button class="btn btn-lime" id="cmJoinCode" style="flex:1;padding:6px">Join Code</button>
          <button class="btn btn-soft" id="cmCreate" style="flex:1;padding:6px">+ Create</button>
        </div>
        ${state.commSubTab === "dms" ? `
          <button class="btn btn-accent" id="dmSearchBtn" style="padding:7px">🔍 Find @username</button>
          <div class="list">${(state.dms || []).map((dm) => {
            const peer = dm.requester_id === state.user.id ? dm.recipient_username : dm.requester_username;
            return `<div class="item-row" style="padding:8px 10px">
              <div class="item-main" style="cursor:pointer" data-dm-open="${esc(dm.id)}"><div class="item-title">@${esc(peer || "student")}</div><div class="item-sub">${esc(dm.status)}</div></div>
              ${dm.status === "pending" && dm.recipient_id === state.user.id ? `<button class="btn btn-lime" style="padding:4px 7px;font-size:11px" data-dm-acc="${esc(dm.id)}">✓</button>` : ""}</div>`;
          }).join("") || `<div class="muted">No DMs yet. Search @username above!</div>`}</div>`
        : `<div class="list">${state.comms.map((cm) => `<button class="item-row" style="cursor:pointer;text-align:left;width:100%;${state.activeComm?.id === cm.id ? "border-color:var(--lime)" : ""}" data-cm-open="${esc(cm.id)}">
          <div class="item-main"><div class="item-title">${esc(cm.name)}</div><div class="item-sub">${esc(cm.invite_code)} · ${cm.is_broadcast ? "CHANNEL" : esc(cm.kind)}</div></div></button>`).join("") || `<div class="muted">No communities found.</div>`}</div>`}
      </div>

      <div class="card" style="display:flex;flex-direction:column;overflow:hidden">
        ${state.commSubTab === "saved" ? `
          <div class="card-head"><h2>Saved Messages (Personal Bookmarks)</h2></div>
          <div class="chat-messages">${state.savedMessages.map((m) => `<div class="bubble me">${esc(m.body || m.attachment_title)}</div>`).join("") || `<div class="muted">Bookmark important notes or reminders here.</div>`}</div>
          <form id="svForm" class="row-flex" style="margin-top:10px"><input id="svBody" class="input" style="flex:1" placeholder="Save a note to self…" required /><button class="btn btn-lime" type="submit">Save</button></form>`
        : state.commSubTab === "starred" ? `
          <div class="card-head"><h2>Starred Messages</h2><button class="btn btn-soft" id="stRef">↻</button></div>
          <div class="list" style="overflow-y:auto">${(state.starredMessages || []).map((m) => `<div class="item-row"><div class="item-main"><div class="item-title">${esc(m.source_label || "Message")}</div><div class="item-sub">${esc(m.body || "")}</div></div><button class="btn btn-danger" style="padding:4px 8px" data-unstar="${esc(m.id)}">✕</button></div>`).join("") || `<div class="muted">Star any chat message to pin it here.</div>`}</div>`
        : state.commSubTab === "feed" ? `
          <div class="card-head"><h2>Study Feed</h2><div class="row-flex"><button class="btn btn-lime" id="fdNewBtn">+ New Post</button><button class="btn btn-soft" id="fdRef">↻</button></div></div>
          <div class="list" style="overflow-y:auto">${(state.studyPosts || []).map((p) => {
            const likes = Array.isArray(p.likes_json) ? p.likes_json : [];
            const liked = likes.includes(state.user.id);
            return `<div class="card" style="padding:12px"><div class="row-flex" style="justify-content:space-between"><strong>@${esc(p.username || "student")}</strong><span class="pill pill-accent">${esc(p.subject_tag || "General")}</span></div>
              <p style="margin:8px 0;font-size:13px">${esc(p.caption || "")}</p>
              <div class="row-flex"><button class="btn ${liked ? "btn-lime" : "btn-soft"}" style="padding:4px 10px" data-like-post="${esc(p.id)}">♥ ${likes.length}</button>
              ${p.user_id === state.user.id ? `<button class="btn btn-danger" style="padding:4px 8px" data-del-post="${esc(p.id)}">🗑</button>` : ""}</div></div>`;
          }).join("") || `<div class="muted">No study posts yet — share a tip or note!</div>`}</div>`
        : state.commSubTab === "stories" ? `
          <div class="card-head"><h2>24h Study Stories</h2><div class="row-flex"><button class="btn btn-lime" id="styNewBtn">+ Post Story</button><button class="btn btn-soft" id="styRef">↻</button></div></div>
          <div class="grid-2" style="overflow-y:auto">${(state.studyStories || []).map((s) => `<div class="card" style="padding:12px"><div class="eyebrow">@${esc(s.username || "student")}</div><p style="margin:6px 0;font-size:13.5px">${esc(s.text_content || "")}</p><div class="muted" style="font-size:11px">Expires ${esc((s.expires_at || "").slice(11, 16) || "24h")}</div></div>`).join("") || `<div class="muted">No active stories yet.</div>`}</div>`
        : state.commSubTab === "leaderboard" ? `
          <div class="card-head"><h2>Classmate & University Leaderboard</h2></div>
          <div class="list" style="overflow-y:auto">${state.leaderboard.map((u, i) => `<div class="item-row">
            <span class="pill ${i < 3 ? "pill-lime" : "pill-accent"}">#${i + 1}</span>
            <div class="item-main"><div class="item-title">${esc(u.display_name)}</div><div class="item-sub">${esc(u.college || "")} · ${u.streak_days}d streak · SGPA ${u.sgpa}</div></div>
            <span class="pill pill-lime">${u.focus_week}m / wk</span></div>`).join("")}</div>`
        : state.commSubTab === "dms" && state.activeDm ? `
          <div class="card-head"><h2>@${esc(state.activeDm.requester_id === state.user.id ? state.activeDm.recipient_username : state.activeDm.requester_username)}</h2>
            <div class="row-flex"><button class="btn btn-danger" style="padding:4px 8px" id="dmBlockBtn">Block</button><button class="btn btn-soft" id="dmRef">↻</button></div></div>
          <div class="chat-messages">${(state.dmMessages || []).map((m) => `<div class="bubble ${m.sender_id === state.user.id ? "me" : ""}">${esc(m.body)}${m.sender_id === state.user.id ? `<div class="meta" style="text-align:right;margin-top:2px">${m.read_at ? "✓✓ Seen" : "✓ Sent"}</div>` : ""}</div>`).join("") || `<div class="muted">Say hello!</div>`}</div>
          ${state.activeDm.status === "accepted" ? `<form id="dmSendForm" class="row-flex" style="margin-top:10px"><input id="dmBody" class="input" style="flex:1" placeholder="Message privately…" required /><button class="btn btn-lime" type="submit">Send</button></form>` : `<div class="muted">Waiting for request acceptance…</div>`}`
        : state.activeComm ? `
          <div class="card-head"><div><h2>${esc(state.activeComm.name)}</h2><div class="muted">Code: ${esc(state.activeComm.invite_code)}${state.activeComm.slow_mode_seconds ? ` · Slow ${state.activeComm.slow_mode_seconds}s` : ""} · Live sync</div></div>
            <div class="row-flex"><input id="cmSearch" class="input" style="width:130px;padding:4px 8px" placeholder="Search chat…" value="${esc(state.chatSearch || "")}" /><button class="btn btn-soft" id="cmPollBtn">+ Poll</button><button class="btn btn-soft" id="cmRefresh">↻</button></div></div>
          <div class="chat-messages">${state.messages.filter((m) => !state.chatSearch || `${m.sender_name} ${m.body}`.toLowerCase().includes(state.chatSearch.toLowerCase())).map((m) => {
            const mine = m.sender_id === state.user.id;
            const reacts = m.reactions || {};
            const rBadges = Object.entries(reacts).filter(([, arr]) => Array.isArray(arr) && arr.length).map(([em, arr]) => `${em} ${arr.length}`).join(" ");
            const poll = m.poll_json;
            return `<div class="bubble ${mine ? "me" : ""}">
              <div class="meta">${esc(m.sender_name || "Student")}${m.is_pinned ? " · 📌 PINNED" : ""}</div>
              <div>${esc(m.body)}</div>
              ${poll && Array.isArray(poll.options) ? `<div style="margin-top:6px">${poll.options.map((opt, idx) => {
                const votes = Array.isArray(opt.votes) ? opt.votes.length : 0;
                const total = poll.options.reduce((a, o) => a + (Array.isArray(o.votes) ? o.votes.length : 0), 0);
                const pct = total ? Math.round((votes / total) * 100) : 0;
                return `<div class="poll-bar" data-vote="${esc(m.id)}|${idx}"><div class="poll-bar-fill" style="width:${pct}%"></div><div class="poll-bar-text"><span>${esc(opt.text)}</span><span>${votes} (${pct}%)</span></div></div>`;
              }).join("")}</div>` : ""}
              <div style="display:flex;gap:6px;margin-top:6px;font-size:11px;opacity:0.85;flex-wrap:wrap">
                ${rBadges ? `<span>${esc(rBadges)}</span>` : ""}
                <button style="background:none;border:none;color:inherit;cursor:pointer" data-react="${esc(m.id)}|👍">👍</button>
                <button style="background:none;border:none;color:inherit;cursor:pointer" data-react="${esc(m.id)}|🔥">🔥</button>
                <button style="background:none;border:none;color:inherit;cursor:pointer" data-star-msg="${esc(m.id)}">☆ Star</button>
                <button style="background:none;border:none;color:inherit;cursor:pointer" data-save-msg="${esc(m.id)}">🔖 Save</button>
                ${mine ? `<button style="background:none;border:none;color:inherit;cursor:pointer" data-del-msg="${esc(m.id)}">🗑</button>` : ""}
              </div></div>`;
          }).join("") || `<div class="muted">No messages yet. Say hello!</div>`}</div>
          <form id="cmSendForm" class="row-flex" style="margin-top:10px"><input id="cmBody" class="input" style="flex:1" placeholder="Write a message…" required /><button class="btn btn-lime" type="submit">Send</button></form>`
        : `<div class="muted" style="margin:auto">Select a group/channel, open DMs, browse Feed/Stories, or check Ranks.</div>`}
      </div>
    </div>`;

    c.querySelectorAll("[data-cst]").forEach((b) => (b.onclick = () => {
      state.commSubTab = b.dataset.cst;
      if (state.commSubTab === "dms") loadDms();
      if (["feed", "stories", "starred"].includes(state.commSubTab)) loadSocialExtras();
      renderCommunity(c);
    }));
    if ($("cmSearch")) $("cmSearch").oninput = (e) => { state.chatSearch = e.target.value; renderCommunity(c); };
    if ($("stRef")) $("stRef").onclick = loadSocialExtras;
    if ($("fdRef")) $("fdRef").onclick = loadSocialExtras;
    if ($("styRef")) $("styRef").onclick = loadSocialExtras;
    if ($("fdNewBtn")) $("fdNewBtn").onclick = () => {
      openModal("New Study Post", `<form id="fpForm" class="form-stack"><input class="input" id="fpTag" placeholder="Subject tag (e.g. DSA)" value="General" /><textarea class="textarea" id="fpCap" placeholder="Share a study tip, question, or progress…" required></textarea><button class="btn btn-lime" type="submit">Publish Post</button></form>`);
      $("fpForm").onsubmit = async (e) => {
        e.preventDefault();
        const r = await sbProxy("POST", "/rest/v1/study_posts", { user_id: state.user.id, username: state.profile.username || state.profile.full_name || "student", subject_tag: $("fpTag").value.trim() || "General", caption: $("fpCap").value.trim() });
        closeModal(); toast(r.ok ? "Posted to feed!" : (r.message || "Failed")); loadSocialExtras();
      };
    };
    if ($("styNewBtn")) $("styNewBtn").onclick = () => {
      openModal("Post 24h Study Story", `<form id="stForm" class="form-stack"><textarea class="textarea" id="stCap" placeholder="What are you studying right now?" required></textarea><button class="btn btn-lime" type="submit">Share Story</button></form>`);
      $("stForm").onsubmit = async (e) => {
        e.preventDefault();
        const exp = new Date(Date.now() + 24 * 3600 * 1000).toISOString();
        const r = await sbProxy("POST", "/rest/v1/study_stories", { user_id: state.user.id, username: state.profile.username || state.profile.full_name || "student", text_content: $("stCap").value.trim(), expires_at: exp });
        closeModal(); toast(r.ok ? "Story posted!" : (r.message || "Failed")); loadSocialExtras();
      };
    };
    c.querySelectorAll("[data-like-post]").forEach((b) => (b.onclick = async () => {
      const post = (state.studyPosts || []).find((x) => x.id === b.dataset.likePost); if (!post) return;
      const likes = new Set(Array.isArray(post.likes_json) ? post.likes_json : []);
      likes.has(state.user.id) ? likes.delete(state.user.id) : likes.add(state.user.id);
      await sbProxy("PATCH", `/rest/v1/study_posts?id=eq.${encodeURIComponent(post.id)}`, { likes_json: [...likes] });
      loadSocialExtras();
    }));
    c.querySelectorAll("[data-del-post]").forEach((b) => (b.onclick = async () => {
      await sbProxy("DELETE", `/rest/v1/study_posts?id=eq.${encodeURIComponent(b.dataset.delPost)}`);
      loadSocialExtras();
    }));
    c.querySelectorAll("[data-unstar]").forEach((b) => (b.onclick = async () => {
      await sbProxy("DELETE", `/rest/v1/starred_messages?id=eq.${encodeURIComponent(b.dataset.unstar)}`);
      loadSocialExtras();
    }));
    if ($("dmBlockBtn")) $("dmBlockBtn").onclick = async () => {
      const peerId = state.activeDm.requester_id === state.user.id ? state.activeDm.recipient_id : state.activeDm.requester_id;
      if (!confirm("Block this user from sending DM requests?")) return;
      const r = await sbProxy("POST", "/rest/v1/user_blocks", { blocker_id: state.user.id, blocked_id: peerId });
      toast(r.ok ? "User blocked." : (r.message || "Could not block"));
    };
    if ($("dmSearchBtn")) $("dmSearchBtn").onclick = () => {
      openModal("Find Student by @username", `<form id="dsForm" class="form-stack"><div class="row-flex"><input class="input" id="dsQ" placeholder="@username" style="flex:1" required /><button class="btn btn-accent" type="submit">Search</button></div></form><div id="dsRes" class="list" style="margin-top:10px"></div>`);
      $("dsForm").onsubmit = async (e) => {
        e.preventDefault();
        const r = await sbProxy("POST", "/rest/v1/rpc/search_users_by_username", { p_query: $("dsQ").value.trim() });
        $("dsRes").innerHTML = (r.ok && Array.isArray(r.data) && r.data.length)
          ? r.data.map((u) => `<div class="item-row"><div class="item-main"><div class="item-title">@${esc(u.username)}</div><div class="item-sub">${esc(u.full_name)} · ${esc(u.college)}</div></div><button class="btn btn-lime" data-dm-req="${esc(u.id)}|${esc(u.username)}">Request DM</button></div>`).join("")
          : `<div class="muted">No user found.</div>`;
        $("dsRes").querySelectorAll("[data-dm-req]").forEach((btn) => (btn.onclick = async () => {
          const [rid, runame] = btn.dataset.dmReq.split("|");
          const rr = await sbProxy("POST", "/rest/v1/dm_requests", { requester_id: state.user.id, recipient_id: rid, requester_username: state.profile.username || "student", recipient_username: runame });
          closeModal(); toast(rr.ok ? "DM request sent!" : (rr.message || "Already requested")); loadDms();
        }));
      };
    };
    c.querySelectorAll("[data-dm-open]").forEach((b) => (b.onclick = () => openDmThread((state.dms || []).find((x) => x.id === b.dataset.dmOpen))));
    c.querySelectorAll("[data-dm-acc]").forEach((b) => (b.onclick = async () => { await sbProxy("PATCH", `/rest/v1/dm_requests?id=eq.${encodeURIComponent(b.dataset.dmAcc)}`, { status: "accepted" }); loadDms(); }));
    if ($("dmRef")) $("dmRef").onclick = () => openDmThread(state.activeDm);
    if ($("dmSendForm")) $("dmSendForm").onsubmit = async (e) => {
      e.preventDefault();
      const r = await sbProxy("POST", "/rest/v1/dm_messages", { thread_id: state.activeDm.id, sender_id: state.user.id, sender_username: state.profile.username || "student", body: $("dmBody").value.trim() });
      if (r.ok) { $("dmBody").value = ""; openDmThread(state.activeDm); }
    };
    $("cmJoinCode").onclick = () => {
      openModal("Join by Invite Code", `<form id="jcForm" class="form-stack"><input class="input" id="jcCode" placeholder="e.g. VTUHUB25" required /><button class="btn btn-lime" type="submit">Join</button></form>`);
      $("jcForm").onsubmit = async (e) => { e.preventDefault(); const r = await sbProxy("POST", "/rest/v1/rpc/join_community_by_code", { p_code: $("jcCode").value.trim() }); closeModal(); toast(r.ok ? "Joined!" : (r.message || "Invalid code")); loadCommunities(); };
    };
    $("cmCreate").onclick = () => {
      openModal("Create Group / Channel", `<form id="ccForm" class="form-stack"><input class="input" id="ccName" placeholder="e.g. AITM AIML Study Group" required />
        <input class="input" id="ccDesc" placeholder="Description" /><label class="row-flex"><input type="checkbox" id="ccBroad" /> Broadcast announcement channel (admins only post)</label><button class="btn btn-lime" type="submit">Create</button></form>`);
      $("ccForm").onsubmit = async (e) => {
        e.preventDefault();
        const code = "SEM" + Math.random().toString(36).slice(2, 7).toUpperCase();
        const r = await sbProxy("POST", "/rest/v1/communities", { name: $("ccName").value.trim(), description: $("ccDesc").value.trim(), kind: "group", invite_code: code, is_public: true, is_broadcast: $("ccBroad").checked, college: state.profile.college || "VTU", created_by: state.user.id });
        closeModal(); toast(r.ok ? `Created! Invite code: ${code}` : (r.message || "Failed")); loadCommunities();
      };
    };
    c.querySelectorAll("[data-cm-open]").forEach((b) => (b.onclick = () => openRoom(state.comms.find((x) => x.id === b.dataset.cmOpen))));
    if ($("svForm")) $("svForm").onsubmit = async (e) => { e.preventDefault(); const r = await sbProxy("POST", "/rest/v1/saved_messages", { user_id: state.user.id, body: $("svBody").value.trim() }); if (r.ok) { $("svBody").value = ""; loadSavedMessages(); } };
    if ($("cmRefresh")) $("cmRefresh").onclick = () => openRoom(state.activeComm);
    if ($("cmPollBtn")) $("cmPollBtn").onclick = () => {
      openModal("Create Poll", `<form id="plForm" class="form-stack"><input class="input" id="plQ" placeholder="Poll question" required /><input class="input" id="plO1" placeholder="Option 1" required /><input class="input" id="plO2" placeholder="Option 2" required /><input class="input" id="plO3" placeholder="Option 3 (optional)" /><button class="btn btn-lime" type="submit">Post Poll</button></form>`);
      $("plForm").onsubmit = async (e) => {
        e.preventDefault();
        const opts = [$("plO1").value.trim(), $("plO2").value.trim(), $("plO3").value.trim()].filter(Boolean).map((t) => ({ text: t, votes: [] }));
        const r = await sbProxy("POST", "/rest/v1/community_messages", { community_id: state.activeComm.id, sender_id: state.user.id, sender_name: state.profile.full_name || "Student", body: "📊 " + $("plQ").value.trim(), message_type: "poll", poll_json: { options: opts } });
        closeModal(); if (r.ok) openRoom(state.activeComm);
      };
    };
    c.querySelectorAll("[data-vote]").forEach((b) => (b.onclick = async () => {
      const [mid, oidx] = b.dataset.vote.split("|");
      const msg = state.messages.find((x) => x.id === mid); if (!msg?.poll_json?.options) return;
      const opts = msg.poll_json.options.map((o, idx) => {
        const s = new Set(o.votes || []); s.delete(state.user.id); if (idx === Number(oidx)) s.add(state.user.id);
        return { ...o, votes: [...s] };
      });
      await sbProxy("PATCH", `/rest/v1/community_messages?id=eq.${encodeURIComponent(mid)}`, { poll_json: { options: opts } });
      openRoom(state.activeComm);
    }));
    c.querySelectorAll("[data-react]").forEach((b) => (b.onclick = async () => {
      const [mid, em] = b.dataset.react.split("|");
      const msg = state.messages.find((x) => x.id === mid); if (!msg) return;
      const reacts = Object.assign({}, msg.reactions || {});
      const s = new Set(reacts[em] || []); s.has(state.user.id) ? s.delete(state.user.id) : s.add(state.user.id);
      reacts[em] = [...s];
      await sbProxy("PATCH", `/rest/v1/community_messages?id=eq.${encodeURIComponent(mid)}`, { reactions: reacts });
      openRoom(state.activeComm);
    }));
    c.querySelectorAll("[data-star-msg]").forEach((b) => (b.onclick = async () => {
      const msg = state.messages.find((x) => x.id === b.dataset.starMsg); if (!msg) return;
      const label = `${state.activeComm?.name || "Community"} · ${msg.sender_name || "Student"}`;
      const r = await sbProxy("POST", "/rest/v1/starred_messages", { user_id: state.user.id, source_label: label, body: msg.body || "" });
      toast(r.ok ? "Starred!" : (r.message || "Could not star")); loadSocialExtras();
    }));
    c.querySelectorAll("[data-save-msg]").forEach((b) => (b.onclick = async () => {
      const msg = state.messages.find((x) => x.id === b.dataset.saveMsg); if (!msg) return;
      await sbProxy("POST", "/rest/v1/saved_messages", { user_id: state.user.id, body: `${msg.sender_name}: ${msg.body}` });
      toast("Saved to Bookmarks!"); loadSavedMessages();
    }));
    c.querySelectorAll("[data-del-msg]").forEach((b) => (b.onclick = async () => {
      await sbProxy("DELETE", `/rest/v1/community_messages?id=eq.${encodeURIComponent(b.dataset.delMsg)}`);
      openRoom(state.activeComm);
    }));
    if ($("cmSendForm")) $("cmSendForm").onsubmit = async (e) => {
      e.preventDefault();
      const r = await sbProxy("POST", "/rest/v1/community_messages", { community_id: state.activeComm.id, sender_id: state.user.id, sender_name: state.profile.full_name || state.user.email.split("@")[0] || "Student", body: $("cmBody").value.trim() });
      if (r.ok) { $("cmBody").value = ""; openRoom(state.activeComm); } else toast(r.message || "Send failed.");
    };
  }

  // ---------------- 13. CAMPUS LIFE ----------------
  async function loadCampus() {
    const [r1, r2] = await Promise.all([
      sbProxy("GET", "/rest/v1/campus_clubs_events?select=*&order=created_at.desc&limit=50"),
      sbProxy("GET", "/rest/v1/campus_activities?select=*&order=created_at.desc&limit=30"),
    ]);
    if (r1.ok && Array.isArray(r1.data)) state.campusClubs = r1.data;
    if (r2.ok && Array.isArray(r2.data)) state.campusActivities = r2.data;
    if (state.tab === "campus") renderCampus($("content"));
  }
  function renderCampus(c) {
    if (!state.signedIn) { c.innerHTML = `<div class="card"><h2>Sign in to view Campus Clubs, Events & Internships</h2></div>`; return; }
    c.innerHTML = `<div class="stack">
      <div class="row-flex" style="justify-content:space-between">
        <div class="muted">Clubs, events, internships, student activities & campus help requests.</div>
        <div class="row-flex">
          <button class="btn btn-lime" id="cpAddClub">+ Post Club / Event</button>
          <button class="btn btn-soft" id="cpAddAct">+ Log Activity</button>
          <button class="btn btn-soft" id="cpHelpBtn">? Help Request</button>
        </div>
      </div>
      <div class="grid-3">${state.campusClubs.map((x) => {
        const mems = Array.isArray(x.members_json) ? x.members_json : [];
        const joined = mems.includes(state.user.id);
        return `<div class="card"><div class="card-head"><span class="pill pill-accent">${esc(String(x.kind || "club").toUpperCase())}</span><span class="muted">${mems.length} joined</span></div>
          <h2>${esc(x.title)}</h2><div class="muted" style="margin:6px 0">${esc(x.event_date || "")} · ${esc(x.location || "")}</div>
          <p style="font-size:12.5px;color:var(--muted);margin-bottom:10px">${esc(x.description || "")}</p>
          <button class="btn ${joined ? "btn-lime" : "btn-soft"}" data-cp-join="${esc(x.id)}">${joined ? "Joined ✓" : "Join / RSVP"}</button></div>`;
      }).join("") || `<div class="card muted">No clubs or events loaded yet.</div>`}</div>
      <div class="card">
        <h2>Recent Campus Activities</h2>
        <div class="list" style="margin-top:8px">${(state.campusActivities || []).slice(0, 12).map((a) => `<div class="item-row">
          <div class="item-main"><div class="item-title">${esc(a.title)}</div><div class="item-sub">${esc(a.category)} · @${esc(a.username || "student")}</div></div>
          <span class="pill pill-accent">${esc(a.category)}</span></div>`).join("") || `<div class="muted">No activities logged yet.</div>`}</div>
      </div>
    </div>`;
    $("cpAddClub").onclick = () => {
      openModal("Post Club / Event / Internship", `<form id="cpForm" class="form-stack">
        <input class="input" id="cpTitle" placeholder="Title" required />
        <div class="row-2"><select class="select" id="cpKind"><option value="club">Club</option><option value="event">Event</option><option value="internship">Internship</option></select><input class="input" id="cpDate" placeholder="Date / Schedule" /></div>
        <input class="input" id="cpLoc" placeholder="Location" />
        <textarea class="textarea" id="cpDesc" placeholder="Description"></textarea>
        <button class="btn btn-lime" type="submit">Post</button></form>`);
      $("cpForm").onsubmit = async (e) => {
        e.preventDefault();
        const r = await sbProxy("POST", "/rest/v1/campus_clubs_events", { title: $("cpTitle").value.trim(), kind: $("cpKind").value, college: state.profile.college || "VTU", event_date: $("cpDate").value.trim(), location: $("cpLoc").value.trim(), description: $("cpDesc").value.trim(), created_by: state.user.id });
        closeModal(); toast(r.ok ? "Posted!" : (r.message || "Failed")); loadCampus();
      };
    };
    $("cpAddAct").onclick = () => {
      openModal("Log Campus Activity", `<form id="caForm" class="form-stack">
        <input class="input" id="caTitle" placeholder="Activity title" required />
        <select class="select" id="caCat"><option>Study</option><option>Club</option><option>Event</option><option>Project</option><option>Sports</option></select>
        <button class="btn btn-lime" type="submit">Log Activity</button></form>`);
      $("caForm").onsubmit = async (e) => {
        e.preventDefault();
        const r = await sbProxy("POST", "/rest/v1/campus_activities", { user_id: state.user.id, username: state.profile.username || state.profile.full_name || "student", title: $("caTitle").value.trim(), category: $("caCat").value });
        closeModal(); toast(r.ok ? "Activity logged!" : (r.message || "Failed")); loadCampus();
      };
    };
    $("cpHelpBtn").onclick = () => {
      openModal("Campus Help Request", `<form id="chForm" class="form-stack">
        <input class="input" id="chSubj" placeholder="Subject" required />
        <textarea class="textarea" id="chMsg" placeholder="Describe how we can help…" required></textarea>
        <button class="btn btn-accent" type="submit">Send Request</button></form>`);
      $("chForm").onsubmit = async (e) => {
        e.preventDefault();
        const r = await sbProxy("POST", "/rest/v1/campus_help_requests", { user_id: state.user.id, username: state.profile.username || "", subject: $("chSubj").value.trim(), message: $("chMsg").value.trim() });
        closeModal(); toast(r.ok ? "Help request sent!" : (r.message || "Failed"));
      };
    };
    c.querySelectorAll("[data-cp-join]").forEach((b) => (b.onclick = async () => {
      const item = state.campusClubs.find((x) => x.id === b.dataset.cpJoin); if (!item) return;
      let r = await sbProxy("POST", "/rest/v1/rpc/toggle_campus_club_membership", { p_club_id: item.id });
      if (!r.ok) {
        const mems = new Set(Array.isArray(item.members_json) ? item.members_json : []);
        mems.has(state.user.id) ? mems.delete(state.user.id) : mems.add(state.user.id);
        r = await sbProxy("PATCH", `/rest/v1/campus_clubs_events?id=eq.${encodeURIComponent(item.id)}`, { members_json: [...mems] });
      }
      if (r.ok) loadCampus(); else toast(r.message || "Failed");
    }));
  }

  // ---------------- 14. AI STUDY ASSISTANT ----------------
  function renderAi(c) {
    c.innerHTML = `<div class="card" style="display:flex;flex-direction:column;height:calc(100vh - 150px)">
      <div class="card-head">
        <div><h2>Semestra Built-in Study AI</h2><div class="muted">Zero API key · reads live tasks, exams, timetable, sleep & GPA.</div></div>
        <div class="chips">
          ${["Plan my day","Exam strategy","Java viva quiz","OS viva quiz","Formula cheat-sheet"].map((p) => `<button class="chip" data-aip="${p}">${p}</button>`).join("")}
          <button class="chip" id="aiClear">Clear</button>
        </div>
      </div>
      <div class="chat-messages">${state.aiHistory.map((m) => `<div class="bubble ${m.role === "user" ? "me" : ""}">${m.role === "ai" ? renderMarkdown(m.text) : esc(m.text)}</div>`).join("") || `<div class="muted">Ask anything — try a Viva Quiz, Formula Cheat-Sheet, or Live Day Plan!</div>`}</div>
      <form id="aiForm" class="row-flex" style="margin-top:10px"><input id="aiInput" class="input" style="flex:1" placeholder="Ask Semestra AI…" required /><button class="btn btn-accent" type="submit">Ask</button></form>
    </div>`;
    const ask = async (q) => { state.aiHistory.push({ role: "user", text: q }); const r = await api("/api/ai/ask", { method: "POST", body: { prompt: q } }); state.aiHistory.push({ role: "ai", text: r.answer || "No response." }); renderAi(c); };
    $("aiForm").onsubmit = (e) => { e.preventDefault(); const q = $("aiInput").value.trim(); if (q) ask(q); };
    $("aiClear").onclick = () => { state.aiHistory = []; renderAi(c); };
    c.querySelectorAll("[data-aip]").forEach((b) => (b.onclick = () => ask(b.dataset.aip)));
  }

  // ---------------- 15. AUTO WALLPAPER STUDIO (PC + PHONE) ----------------
  async function refreshWpPreview(applyNow) {
    const r = await api(applyNow ? "/api/wallpaper/apply" : "/api/wallpaper/preview", { method: "POST" });
    if (r.status) state.wallpaper = r.status;
    state.wpCacheBust = Date.now();
    if (applyNow) toast(r.message || (r.ok ? "Wallpaper updated!" : "Failed to apply wallpaper"));
    if (state.tab === "wallpaper") renderWallpaper($("content"));
  }

  function renderWallpaper(c) {
    const wp = state.wallpaper;
    const sec = wp.sections || { pending: true, future: true, schedule: true, pulse: true };
    c.innerHTML = `<div class="stack">
      <div class="card card-hero">
        <div class="row-flex" style="justify-content:space-between">
          <div>
            <div class="eyebrow">WINDOWS PC + ANDROID PHONE WALLPAPER ENGINE</div>
            <h2 style="font-size:22px;margin-top:4px">Future tasks, pending work & timetable right on your screens.</h2>
            <div class="muted" style="color:#cbd5e1;margin-top:4px">Monitor: <b>${wp.screen_width || 1366}×${wp.screen_height || 768}</b> · ${wp.is_spotlight ? "⚠ Windows Spotlight detected (auto-switched to Picture mode on apply!)" : "Picture mode ready ✓"}</div>
          </div>
          <div class="row-flex">
            <button class="btn btn-lime" id="wpApplyBtn">▣ Apply to PC Now</button>
            <button class="btn btn-accent" id="wpWidgetBtn">⊞ Open Task Widget</button>
            <button class="btn btn-soft" id="wpPhoneExp">📱 Export Phone PNG</button>
            <button class="btn btn-soft" id="wpRestoreBtn">↶ Restore Original</button>
            <button class="btn btn-soft" id="wpFolderBtn">📁 Folder</button>
          </div>
        </div>
      </div>

      <div class="grid-2">
        <div class="card">
          <div class="card-head">
            <div class="chips"><button class="chip ${state.wpView === "pc" ? "active" : ""}" data-wpv="pc">PC Preview (${wp.screen_width || 1366}×${wp.screen_height || 768})</button><button class="chip ${state.wpView === "phone" ? "active" : ""}" data-wpv="phone">Phone Preview (1080×2400)</button></div>
            <span class="pill pill-lime">${esc(String(wp.theme || "slate").toUpperCase())}</span>
          </div>
          ${state.wpView === "pc"
            ? `<img class="wp-preview" src="/api/wallpaper/image?t=${state.wpCacheBust}" alt="PC Wallpaper" />`
            : `<img class="wp-preview-phone" src="/api/wallpaper/phone-image?t=${state.wpCacheBust}" alt="Phone Wallpaper" />`}
          ${wp.last_result?.message ? `<div class="muted" style="margin-top:8px">${esc(wp.last_result.message)}</div>` : ""}
        </div>

        <div class="card stack">
          <div>
            <label class="label">Wallpaper Theme (10 Styles)</label>
            <div class="theme-grid">
              ${(wp.themes || [
                {id:"slate",name:"Midnight Slate",swatch:"linear-gradient(135deg,#0b1220,#334155,#bceb78)"},
                {id:"indigo",name:"Deep Indigo",swatch:"linear-gradient(135deg,#0f1035,#4338ca,#bef264)"},
                {id:"amoled",name:"Obsidian Lime",swatch:"linear-gradient(135deg,#000000,#18181b,#a3e635)"},
                {id:"light",name:"Minimal Light",swatch:"linear-gradient(135deg,#f8fafc,#e0e7ff,#4f46e5)"},
                {id:"aurora",name:"Aurora Teal",swatch:"linear-gradient(135deg,#06181e,#0f766e,#2dd4bf)"},
                {id:"sunset",name:"Sunset Amber",swatch:"linear-gradient(135deg,#200e18,#9a3412,#fb923c)"},
                {id:"cyber",name:"Cyber Neon",swatch:"linear-gradient(135deg,#0c071c,#7e22ce,#22d3ee)"},
                {id:"forest",name:"Forest Sage",swatch:"linear-gradient(135deg,#0c1a12,#166534,#d9f99d)"},
                {id:"ocean",name:"Oceanic Blue",swatch:"linear-gradient(135deg,#07142a,#0369a1,#38bdf8)"},
                {id:"rose",name:"Rose Quartz",swatch:"linear-gradient(135deg,#1c0e1a,#9d174d,#f472b6)"},
              ]).map((t) => `<button class="theme-swatch ${wp.theme === t.id ? "active" : ""}" data-wp-th="${esc(t.id)}"><span class="swatch-dot" style="background:${t.swatch}"></span><span>${esc(t.name)}</span></button>`).join("")}
            </div>
          </div>
          <div>
            <label class="label">Desktop Icon Space & Custom Margins</label>
            <div class="chips" style="margin-bottom:8px">
              <button class="chip" data-wp-pre="230,30">2 Cols Left (230px)</button>
              <button class="chip" data-wp-pre="120,30">1 Col Left (120px)</button>
              <button class="chip" data-wp-pre="30,230">2 Cols Right</button>
              <button class="chip" data-wp-pre="30,30">Full Width</button>
            </div>
            <div class="row-2">
              <div><label class="label">Left Space: <span id="lblL">${wp.left_px ?? 230}px</span></label><input id="slL" type="range" min="16" max="420" step="10" value="${wp.left_px ?? 230}" style="width:100%" /></div>
              <div><label class="label">Right Space: <span id="lblR">${wp.right_px ?? 30}px</span></label><input id="slR" type="range" min="16" max="420" step="10" value="${wp.right_px ?? 30}" style="width:100%" /></div>
            </div>
            <div class="row-2" style="margin-top:6px">
              <div><label class="label">Top: <span id="lblT">${wp.top_px ?? 26}px</span></label><input id="slT" type="range" min="16" max="160" step="6" value="${wp.top_px ?? 26}" style="width:100%" /></div>
              <div><label class="label">Bottom: <span id="lblB">${wp.bottom_px ?? 64}px</span></label><input id="slB" type="range" min="48" max="160" step="6" value="${wp.bottom_px ?? 64}" style="width:100%" /></div>
            </div>
          </div>
          <div><label class="label">Keep Finished Tasks on Wallpaper</label><div class="chips">${[[0,"Hide"],[1,"1 Day"],[3,"3 Days"],[7,"7 Days"]].map(([d,l]) => `<button class="chip ${(wp.done_days ?? 3) === d ? "active" : ""}" data-wp-dd="${d}">${l}</button>`).join("")}</div></div>
          <div><label class="label">Text Scale</label><div class="chips">${[["compact","Compact"],["normal","Normal"],["large","Large"]].map(([k,l]) => `<button class="chip ${(wp.text_scale || "normal") === k ? "active" : ""}" data-wp-sc="${k}">${l}</button>`).join("")}</div></div>
          <div><label class="label">Visible Sections</label><div class="chips">${[["pending","Pending"],["future","Future / Exams"],["schedule","Timetable"],["pulse","Daily Pulse"]].map(([k,l]) => `<button class="chip ${sec[k] !== false ? "active" : ""}" data-wp-sec="${k}">${l}</button>`).join("")}</div></div>
          <div class="item-row"><div class="item-main"><div class="item-title">Auto-update wallpaper</div><div class="item-sub">On open, sync, task edits & every ${wp.interval_min || 15}m</div></div><button class="btn ${wp.enabled ? "btn-lime" : "btn-soft"}" id="wpAutoTog">${wp.enabled ? "ON" : "OFF"}</button></div>
          <div class="item-row"><div class="item-main"><div class="item-title">Auto-refresh on Windows login</div><div class="item-sub">Silent Startup task (zero admin prompt)</div></div><button class="btn ${wp.startup_enabled ? "btn-lime" : "btn-soft"}" id="wpStartupTog">${wp.startup_enabled ? "ENABLED" : "ENABLE"}</button></div>
        </div>
      </div>
    </div>`;

    c.querySelectorAll("[data-wpv]").forEach((b) => (b.onclick = () => { state.wpView = b.dataset.wpv; renderWallpaper(c); }));
    $("wpApplyBtn").onclick = () => refreshWpPreview(true);
    $("wpWidgetBtn").onclick = () => api("/api/widget/open", { method: "POST" }).then((r) => toast(r.message || "Widget launched!"));
    $("wpRestoreBtn").onclick = async () => { const r = await api("/api/wallpaper/restore", { method: "POST" }); toast(r.message || "Done"); if (r.status) state.wallpaper = r.status; renderWallpaper(c); };
    $("wpFolderBtn").onclick = () => api("/api/wallpaper/open-folder", { method: "POST" });
    $("wpPhoneExp").onclick = async () => { const r = await api("/api/wallpaper/phone-export", { method: "POST" }); toast(r.message || "Saved!"); state.wpView = "phone"; state.wpCacheBust = Date.now(); renderWallpaper(c); };
    c.querySelectorAll("[data-wp-th]").forEach((b) => (b.onclick = async () => { const r = await api("/api/config/save", { method: "POST", body: { wallpaper_theme: b.dataset.wpTh } }); state.wallpaper = r.wallpaper; refreshWpPreview(true); }));
    c.querySelectorAll("[data-wp-pre]").forEach((b) => (b.onclick = async () => {
      const [lp, rp] = b.dataset.wpPre.split(",").map(Number);
      const r = await api("/api/config/save", { method: "POST", body: { wallpaper_left_px: lp, wallpaper_right_px: rp } });
      state.wallpaper = r.wallpaper; refreshWpPreview(true);
    }));
    const bindMargin = (slId, lblId, key) => {
      const sl = $(slId); if (!sl) return;
      sl.oninput = () => { $(lblId).textContent = sl.value + "px"; };
      sl.onchange = async () => { const r = await api("/api/config/save", { method: "POST", body: { [key]: Number(sl.value) } }); state.wallpaper = r.wallpaper; refreshWpPreview(true); };
    };
    bindMargin("slL", "lblL", "wallpaper_left_px");
    bindMargin("slR", "lblR", "wallpaper_right_px");
    bindMargin("slT", "lblT", "wallpaper_top_px");
    bindMargin("slB", "lblB", "wallpaper_bottom_px");
    c.querySelectorAll("[data-wp-dd]").forEach((b) => (b.onclick = async () => { const r = await api("/api/config/save", { method: "POST", body: { wallpaper_done_days: Number(b.dataset.wpDd) } }); state.wallpaper = r.wallpaper; refreshWpPreview(true); }));
    c.querySelectorAll("[data-wp-sc]").forEach((b) => (b.onclick = async () => { const r = await api("/api/config/save", { method: "POST", body: { wallpaper_text_scale: b.dataset.wpSc } }); state.wallpaper = r.wallpaper; refreshWpPreview(true); }));
    c.querySelectorAll("[data-wp-sec]").forEach((b) => (b.onclick = async () => {
      const nextSec = Object.assign({}, sec, { [b.dataset.wpSec]: sec[b.dataset.wpSec] === false });
      const r = await api("/api/config/save", { method: "POST", body: { wallpaper_sections: nextSec } });
      state.wallpaper = r.wallpaper; refreshWpPreview(true);
    }));
    $("wpAutoTog").onclick = async () => { const r = await api("/api/config/save", { method: "POST", body: { auto_wallpaper: !wp.enabled } }); state.wallpaper = r.wallpaper; renderWallpaper(c); };
    $("wpStartupTog").onclick = async () => { const r = await api("/api/wallpaper/startup", { method: "POST", body: { enabled: !wp.startup_enabled } }); state.wallpaper = r.status; toast(r.message || "Updated"); renderWallpaper(c); };
  }

  // ---------------- 16. CLOUD SETTINGS & DIAGNOSTICS ----------------
  async function loadDiagnostics() {
    state.diagnostics = await api("/api/diagnostics");
    if (state.tab === "settings") renderSettings($("content"));
  }

  function renderSettings(c) {
    const p = state.profile || {};
    const d = state.diagnostics;
    c.innerHTML = `<div class="stack">
      <div class="grid-2">
        <div class="card">
          <h2>Profile & Cloud Sync</h2>
          <form id="profForm" class="form-stack" style="margin-top:10px">
            <input class="input" id="prName" placeholder="Full Name" value="${esc(p.full_name || "")}" />
            <div class="row-2"><input class="input" id="prUser" placeholder="@username" value="${esc(p.username || "")}" /><input class="input" id="prSec" placeholder="Section (e.g. B)" value="${esc(p.section || "")}" /></div>
            <div class="row-2"><input class="input" id="prPhone" placeholder="Phone" value="${esc(p.phone || "")}" /><input class="input" id="prUsn" placeholder="USN" value="${esc(p.usn || "")}" /></div>
            <input class="input" id="prCollege" placeholder="College" value="${esc(p.college || "")}" />
            <div class="row-2"><input class="input" id="prStream" placeholder="Stream (e.g. AIML)" value="${esc(p.stream || "")}" /><input class="input" id="prSem" type="number" min="1" max="8" value="${esc(p.semester || 3)}" /></div>
            <input class="input" id="prBio" placeholder="Short bio" value="${esc(p.bio || "")}" />
            <label class="row-flex"><input type="checkbox" id="prShare" ${p.share_progress !== false ? "checked" : ""} /> Share study progress on classmate leaderboard</label>
            <button class="btn btn-lime" type="submit">Save Profile to Cloud</button>
          </form>
        </div>
        <div class="card stack">
          <h2>Manual Cloud Sync Controls</h2>
          <div class="row-flex"><button class="btn btn-accent" id="sPullBtn">↓ Pull Cloud → Laptop</button><button class="btn btn-lime" id="sPushBtn">↑ Push Laptop → Cloud</button></div>
          <div class="muted">Conflict-safe bidirectional sync runs automatically (~4s). Press <b>Ctrl+K</b> anywhere for Quick Jump!</div>
          <div class="row-flex">
            <button class="btn btn-soft" id="sExportBtn">Export Backup JSON</button>
            <label class="btn btn-soft" style="cursor:pointer">Import Backup JSON<input id="sImportInp" type="file" accept=".json,application/json" class="hidden" /></label>
            <button class="btn btn-soft" id="sRunDiag">↻ Run Diagnostics</button>
          </div>
        </div>
      </div>

      <div class="card">
        <h2>System & Cloud Diagnostics</h2>
        ${d ? `<div class="diag-grid" style="margin-top:10px">
          <div class="diag-item"><div class="k">Supabase Cloud</div><div class="v" style="color:${d.supabase_reachable ? "var(--lime)" : "var(--coral)"}">${d.supabase_reachable ? "Reachable (HTTP 200) ✓" : "Unreachable (" + d.supabase_http + ")"}</div></div>
          <div class="diag-item"><div class="k">Monitor Resolution</div><div class="v">${d.wallpaper?.screen_width}×${d.wallpaper?.screen_height}</div></div>
          <div class="diag-item"><div class="k">Windows Wallpaper Mode</div><div class="v">${d.wallpaper?.is_spotlight ? "Spotlight (auto-fixed on apply)" : "Picture Mode ✓"}</div></div>
          <div class="diag-item"><div class="k">Login Auto-Refresh</div><div class="v">${d.wallpaper?.startup_enabled ? "Enabled ✓" : "Disabled"}</div></div>
          <div class="diag-item"><div class="k">Pythonw Runner</div><div class="v">${esc(d.wallpaper?.pythonw_path || "-")}</div></div>
          <div class="diag-item"><div class="k">App Shortcut Icon (.ico)</div><div class="v">${d.wallpaper?.ico_exists ? "Ready ✓" : "Missing"}</div></div>
        </div>` : `<div class="muted" style="margin-top:8px">Loading diagnostics…</div>`}
      </div>
    </div>`;

    $("profForm").onsubmit = async (e) => {
      e.preventDefault();
      const prof = {
        full_name: $("prName").value.trim(), username: $("prUser").value.trim().replace(/^@/, "").toLowerCase(),
        section: $("prSec").value.trim(), phone: $("prPhone").value.trim(), usn: $("prUsn").value.trim(),
        college: $("prCollege").value.trim(), stream: $("prStream").value.trim(),
        semester: Number($("prSem").value || 3), bio: $("prBio").value.trim(), share_progress: $("prShare").checked,
      };
      const r = await api("/api/profile/save", { method: "POST", body: { profile: prof } });
      if (r.ok) { state.profile = r.profile; toast("Profile saved!"); updateHeaderAndSidebar(); } else toast(r.message || "Failed");
    };
    $("sImportInp").onchange = async (e) => {
      const f = e.target.files?.[0]; if (!f) return;
      try {
        const parsed = JSON.parse(await f.text());
        await saveWorkspace(parsed);
        toast("Backup restored & syncing to cloud!");
      } catch (err) { toast("Invalid backup JSON."); }
    };
    $("sPullBtn").onclick = async () => { setSyncPill("Pulling…", "pill-amber"); const r = await api("/api/sync/pull", { method: "POST" }); if (r.ok && r.workspace) { state.workspace = r.workspace; state.profile = r.profile || state.profile; setSyncPill("Cloud synced ✓", "pill-lime"); } toast(r.message || "Done"); render(); };
    $("sPushBtn").onclick = async () => { setSyncPill("Pushing…", "pill-amber"); const r = await api("/api/sync/push", { method: "POST" }); if (r.ok) { state.workspace = r.workspace || state.workspace; setSyncPill("Cloud synced ✓", "pill-lime"); } toast(r.message || "Done"); render(); };
    $("sExportBtn").onclick = () => { const a = document.createElement("a"); a.href = URL.createObjectURL(new Blob([JSON.stringify(state.workspace, null, 2)], { type: "application/json" })); a.download = `semestra-backup-${todayIso()}.json`; a.click(); };
    $("sRunDiag").onclick = loadDiagnostics;
  }

  // ---------------- AUTH & BOOT ----------------
  function openAuth(mode = "login") {
    state.authMode = mode;
    state.otpSent = false;
    $("authTabLogin").classList.toggle("active", mode === "login");
    $("authTabOtp").classList.toggle("active", mode === "otp");
    $("authTabRegister").classList.toggle("active", mode === "register");
    $("regFields").classList.toggle("hidden", mode !== "register");
    $("authPassword").classList.toggle("hidden", mode === "otp");
    $("authPassword").required = mode !== "otp";
    $("authOtpCode").classList.add("hidden");
    $("authOtpCode").value = "";
    $("authTitle").textContent = mode === "login" ? "Sign in to Semestra" : (mode === "otp" ? "Sign in with Email OTP or Link" : "Create Semestra Account");
    $("authSubmitBtn").textContent = mode === "login" ? "Sign in & Sync" : (mode === "otp" ? "Send OTP / Login Link" : "Register Account");
    $("authError").classList.add("hidden"); $("authModal").classList.remove("hidden");
  }

  async function boot() {
    $("brandHome").onclick = () => switchTab("dashboard");
    document.querySelectorAll(".pnav-btn").forEach((b) => (b.onclick = () => {
      const grp = b.dataset.group;
      if (grp === "today") switchTab("dashboard");
      else if (NAV_GROUPS[grp] && NAV_GROUPS[grp].length) switchTab(NAV_GROUPS[grp][0][0]);
    }));
    $("fabAi").onclick = () => switchTab("ai");
    $("cmdTriggerBtn").onclick = openCmdPalette;
    $("cmdInput").oninput = (e) => renderCmdList(e.target.value);
    $("cmdModal").onclick = (e) => { if (e.target === $("cmdModal")) $("cmdModal").classList.add("hidden"); };
    document.addEventListener("keydown", (e) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") { e.preventDefault(); openCmdPalette(); }
      if (e.key === "Escape") { $("cmdModal").classList.add("hidden"); closeModal(); $("authModal").classList.add("hidden"); }
    });
    $("closeEditModalBtn").onclick = closeModal;
    $("closeAuthBtn").onclick = () => $("authModal").classList.add("hidden");
    $("authTabLogin").onclick = () => openAuth("login");
    $("authTabOtp").onclick = () => openAuth("otp");
    $("authTabRegister").onclick = () => openAuth("register");
    $("themeToggleBtn").onclick = () => {
      const next = document.documentElement.dataset.theme === "dark" ? "light" : "dark";
      document.documentElement.dataset.theme = next;
      api("/api/config/save", { method: "POST", body: { ui_theme: next } });
    };
    $("authActionBtn").onclick = async () => {
      if (state.signedIn) { await api("/api/auth/logout", { method: "POST" }); state.signedIn = false; state.user = { id: "", email: "" }; state.profile = {}; setSyncPill("Offline", "pill-muted"); updateHeaderAndSidebar(); render(); toast("Signed out."); }
      else openAuth("login");
    };
    $("syncNowBtn").onclick = async () => {
      if (!state.signedIn) { openAuth("login"); return; }
      setSyncPill("Syncing…", "pill-amber");
      const r = await api("/api/sync/smart", { method: "POST" });
      if (r.ok && r.workspace) { state.workspace = r.workspace; if (r.profile) state.profile = r.profile; setSyncPill("Cloud synced ✓", "pill-lime"); }
      else setSyncPill("Sync issue", "pill-coral");
      toast(r.message || "Synced"); render();
    };
    $("quickWpBtn").onclick = () => refreshWpPreview(true);
    const submitAuth = async (e) => {
      if (e) e.preventDefault();
      $("authError").classList.add("hidden");
      const btn = $("authSubmitBtn");
      const prevTxt = btn.textContent;
      btn.disabled = true;
      btn.textContent = state.authMode === "login" ? "Signing in & syncing…" : (state.authMode === "otp" ? (state.otpSent ? "Verifying OTP…" : "Sending OTP…") : "Creating account…");
      try {
        const email = $("authEmail").value.trim();
        if (state.authMode === "otp" && !state.otpSent) {
          const r = await api("/api/auth/otp-send", { method: "POST", body: { email } });
          if (!r.ok) { $("authError").textContent = r.message || "Failed to send OTP."; $("authError").classList.remove("hidden"); toast(r.message || "OTP error"); return; }
          state.otpSent = true;
          $("authOtpCode").classList.remove("hidden");
          $("authOtpCode").focus();
          toast(r.message || "OTP sent! Check your email.");
          return;
        }
        const endpoint = state.authMode === "login" ? "/api/auth/login" : (state.authMode === "otp" ? "/api/auth/otp-verify" : "/api/auth/register");
        const payload = state.authMode === "otp"
          ? { email, token: $("authOtpCode").value.trim() }
          : { email, password: $("authPassword").value, full_name: $("authName").value.trim(), phone: $("authPhone").value.trim(), college: $("authCollege").value.trim(), usn: $("authUsn").value.trim(), section: $("authSection").value.trim() };
        const r = await api(endpoint, { method: "POST", body: payload });
        if (!r.ok) {
          $("authError").textContent = r.message || "Auth failed.";
          $("authError").classList.remove("hidden");
          toast(r.message || "Sign in failed");
          return;
        }
        if (r.signed_in !== false) {
          state.signedIn = true; state.user = r.user || {}; if (r.profile) state.profile = r.profile; if (r.workspace) state.workspace = r.workspace; if (r.wallpaper) state.wallpaper = r.wallpaper;
          $("authModal").classList.add("hidden"); setSyncPill("Cloud synced ✓", "pill-lime"); updateHeaderAndSidebar(); render(); toast(r.message || "Signed in & synced!");
        } else {
          toast(r.message || "Verify your email, then sign in."); openAuth("login");
        }
      } catch (err) {
        const msg = "Connection error: " + (err?.message || "Please retry.");
        $("authError").textContent = msg; $("authError").classList.remove("hidden"); toast(msg);
      } finally {
        btn.disabled = false;
        btn.textContent = state.authMode === "login" ? "Sign in & Sync" : (state.authMode === "otp" ? (state.otpSent ? "Verify OTP / Link & Sign in" : "Send OTP / Login Link") : "Register Account");
      }
    };
    $("authForm").onsubmit = submitAuth;
    ["authEmail", "authPassword"].forEach((id) => $(id).addEventListener("keydown", (e) => {
      if (e.key === "Enter") { e.preventDefault(); submitAuth(); }
    }));

    const data = await api("/api/bootstrap");
    state.signedIn = !!data.signed_in; state.user = data.user || {}; state.profile = data.profile || {};
    state.workspace = data.workspace || {}; state.config = data.config || {}; state.wallpaper = data.wallpaper || {};
    if (state.config.ui_theme) document.documentElement.dataset.theme = state.config.ui_theme;
    const hashTab = (window.location.hash || "").replace(/^#/, "").trim();
    if (hashTab && TABS[hashTab]) state.tab = hashTab;
    updateHeaderAndSidebar(); render();

    if (state.signedIn && state.config.auto_sync_on_open !== false) {
      setSyncPill("Auto-syncing…", "pill-amber");
      const sr = await api("/api/sync/smart", { method: "POST" });
      if (sr.ok && sr.workspace) { state.workspace = sr.workspace; if (sr.profile) state.profile = sr.profile; setSyncPill("Cloud synced ✓", "pill-lime"); render(); }
      else setSyncPill("Offline cache", "pill-muted");
    }

    // Live 2.5-second watcher so changes from Desktop Widget, Phone, or expired task times appear automatically
    let lastLocalMtime = 0;
    let lastOverdueSig = (state.workspace.tasks_json || []).filter((t) => !t.done).map((t) => `${t.id}:${isTaskLate(t) ? 1 : 0}`).join(",");
    setInterval(async () => {
      try {
        const curSig = (state.workspace.tasks_json || []).filter((t) => !t.done).map((t) => `${t.id}:${isTaskLate(t) ? 1 : 0}`).join(",");
        if (curSig !== lastOverdueSig) {
          lastOverdueSig = curSig;
          if (state.tab === "dashboard" || state.tab === "planner") render();
        }
        const v = await api("/api/sync/version");
        if (!v.ok) return;
        const localChanged = v.local_mtime && lastLocalMtime && Math.abs(v.local_mtime - lastLocalMtime) > 0.001;
        if (v.local_mtime) lastLocalMtime = v.local_mtime;
        const cloudChanged = state.signedIn && v.cloud_updated_at && v.cloud_updated_at !== (state.workspace._cloud_updated_at || "") && !v.local_dirty;
        if (localChanged || cloudChanged) {
          const fresh = await api("/api/bootstrap");
          if (fresh.ok && fresh.workspace) {
            state.workspace = fresh.workspace;
            state.profile = fresh.profile || state.profile;
            state.wallpaper = fresh.wallpaper || state.wallpaper;
            lastOverdueSig = (state.workspace.tasks_json || []).filter((t) => !t.done).map((t) => `${t.id}:${isTaskLate(t) ? 1 : 0}`).join(",");
            if (cloudChanged) setSyncPill("Synced from phone ✓", "pill-lime");
            render();
          }
        }
      } catch (_) {}
    }, 2500);
  }
  boot();
})();
