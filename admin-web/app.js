const SUPABASE_URL = "https://mhoevzdipytoclepbiss.supabase.co";
const SUPABASE_ANON_KEY = "sb_publishable_Tuvu5bbCklSLeETv1-4bCw_Rt3ZvF1c";

const sb = window.supabase.createClient(SUPABASE_URL, SUPABASE_ANON_KEY);

let state = {
  session: null,
  profile: null,
  docs: [],
  users: [],
  comms: [],
  campusClubs: [],
  campusHelp: [],
  leaderboard: [],
  loginMode: "pwd",
  otpSent: false
};

const $ = (id) => document.getElementById(id);

function showError(msg) {
  const box = $("loginError");
  box.textContent = msg;
  box.classList.remove("hidden");
}

function fmtBytes(b) {
  const n = Number(b || 0);
  if (n >= 1024 * 1024) return (n / (1024 * 1024)).toFixed(2) + " MB";
  return Math.max(1, Math.round(n / 1024)) + " KB";
}

function esc(s) {
  return String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
}

async function verifyAdminAndBoot(session) {
  if (!session?.user) {
    $("appView").classList.add("hidden");
    $("loginView").classList.remove("hidden");
    return;
  }
  const { data: prof, error } = await sb
    .from("profiles")
    .select("*")
    .eq("id", session.user.id)
    .maybeSingle();

  if (error || !prof || prof.role !== "admin") {
    await sb.auth.signOut();
    showError("Access denied: This console is strictly for Semestra Admins (role = 'admin').");
    return;
  }

  state.session = session;
  state.profile = prof;
  $("adminBadge").textContent = `${prof.full_name || prof.email} (${prof.username ? "@" + prof.username : "admin"})`;
  $("loginView").classList.add("hidden");
  $("appView").classList.remove("hidden");
  await refreshAll();
}

function setLoginMode(mode) {
  state.loginMode = mode;
  state.otpSent = false;
  $("loginModePwd").className = mode === "pwd" ? "btn-primary" : "btn-soft";
  $("loginModeOtp").className = mode === "otp" ? "btn-primary" : "btn-soft";
  $("pwdWrap").classList.toggle("hidden", mode !== "pwd");
  $("loginPassword").required = mode === "pwd";
  $("otpWrap").classList.toggle("hidden", mode !== "otp");
  $("loginOtpCode").value = "";
  $("loginBtn").textContent = mode === "pwd" ? "Sign in to Admin Console" : "Send 6-Digit OTP";
  $("loginError").classList.add("hidden");
}
$("loginModePwd").addEventListener("click", () => setLoginMode("pwd"));
$("loginModeOtp").addEventListener("click", () => setLoginMode("otp"));

$("loginForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  $("loginError").classList.add("hidden");
  $("loginBtn").disabled = true;
  const email = $("loginEmail").value.trim();
  if (state.loginMode === "otp") {
    if (!state.otpSent) {
      const { error } = await sb.auth.signInWithOtp({ email, options: { shouldCreateUser: false } });
      $("loginBtn").disabled = false;
      if (error) { showError(error.message); return; }
      state.otpSent = true;
      $("loginBtn").textContent = "Verify OTP & Sign in";
      $("loginOtpCode").focus();
      return;
    }
    const token = $("loginOtpCode").value.trim();
    const { data, error } = await sb.auth.verifyOtp({ email, token, type: "email" });
    $("loginBtn").disabled = false;
    if (error) { showError(error.message); return; }
    await verifyAdminAndBoot(data.session);
    return;
  }
  const password = $("loginPassword").value;
  const { data, error } = await sb.auth.signInWithPassword({ email, password });
  $("loginBtn").disabled = false;
  if (error) { showError(error.message); return; }
  await verifyAdminAndBoot(data.session);
});

$("logoutBtn").addEventListener("click", async () => {
  await sb.auth.signOut();
  state.session = null;
  state.profile = null;
  $("appView").classList.add("hidden");
  $("loginView").classList.remove("hidden");
});

window.switchTab = function(tab) {
  document.querySelectorAll(".nav-item").forEach((b) => b.classList.toggle("active", b.dataset.tab === tab));
  document.querySelectorAll(".tab-panel").forEach((p) => p.classList.toggle("hidden", p.id !== "tab-" + tab));
  const titles = {
    overview: ["Overview", "Supabase + Tigris live administration"],
    documents: ["Documents & PDFs", "Upload, approve student contributions, edit or delete"],
    users: ["Users & Profiles", "Inspect and edit any student or admin profile"],
    communities: ["Communities & Groups", "Create communities & channels, inspect invite codes, and moderate"],
    campus: ["Campus & Help Desk", "Manage clubs, campus events, and student help requests"],
    leaderboard: ["Study Leaderboard", "Classmate progress & streaks"]
  };
  $("pageTitle").textContent = titles[tab][0];
  $("pageSub").textContent = titles[tab][1];
};

document.querySelectorAll(".nav-item").forEach((btn) => {
  btn.addEventListener("click", () => switchTab(btn.dataset.tab));
});

$("refreshAllBtn").addEventListener("click", refreshAll);

async function refreshAll() {
  const [docsRes, usersRes, commsRes, lbRes, clubsRes, helpRes] = await Promise.all([
    sb.from("documents").select("*").order("created_at", { ascending: false }).limit(500),
    sb.from("profiles").select("*").order("updated_at", { ascending: false }).limit(500),
    sb.from("communities").select("*").order("created_at", { ascending: false }).limit(200),
    sb.from("study_leaderboard").select("*").order("focus_week", { ascending: false }).limit(100),
    sb.from("campus_clubs_events").select("*").order("created_at", { ascending: false }).limit(150),
    sb.from("campus_help_requests").select("*").order("created_at", { ascending: false }).limit(150)
  ]);

  state.docs = docsRes.data || [];
  state.users = usersRes.data || [];
  state.comms = commsRes.data || [];
  state.leaderboard = lbRes.data || [];
  state.campusClubs = clubsRes.data || [];
  state.campusHelp = helpRes.data || [];

  $("kpiDocs").textContent = state.docs.length;
  $("kpiPending").textContent = state.docs.filter((d) => d.status === "pending_review").length;
  $("kpiUsers").textContent = state.users.length;
  $("kpiComms").textContent = state.comms.length;

  renderDocs();
  renderUsers();
  renderComms();
  renderCampus();
  renderLeaderboard();
}

// ---------------------------------------------------------------------------
// Documents
// ---------------------------------------------------------------------------

window.filterDocs = function(statusVal) {
  $("docFilter").value = statusVal;
  renderDocs();
};

$("docSearch").addEventListener("input", renderDocs);
$("docFilter").addEventListener("change", renderDocs);

function renderDocs() {
  const q = $("docSearch").value.trim().toLowerCase();
  const f = $("docFilter").value;
  const rows = state.docs.filter((d) => {
    if (f !== "all" && d.status !== f) return false;
    if (q && !`${d.title} ${d.subject} ${d.description}`.toLowerCase().includes(q)) return false;
    return true;
  });

  $("docsTbody").innerHTML = rows.map((d) => {
    const pillClass = d.status === "published" ? "pill-green" : d.status === "pending_review" ? "pill-amber" : d.status === "rejected" ? "pill-red" : "pill-soft";
    const statusLabel = d.status === "published" ? "SHARED" : d.status === "pending_review" ? "PENDING" : d.status.toUpperCase();
    return `<tr>
      <td><strong>${esc(d.title)}</strong><div class="muted">${esc(d.description || "")}</div></td>
      <td>${esc(d.subject || "General")}</td>
      <td><span class="pill ${pillClass}">${statusLabel}</span></td>
      <td>${fmtBytes(d.file_size)}</td>
      <td>${esc((d.created_at || "").slice(0, 10))}</td>
      <td>
        <div class="act-row">
          <button class="btn-soft btn-sm" onclick="downloadDoc('${d.id}')">Open</button>
          ${d.status === "pending_review" ? `<button class="btn-success" onclick="reviewDoc('${d.id}', true)">Approve</button><button class="btn-danger" onclick="reviewDoc('${d.id}', false)">Reject</button>` : ""}
          <button class="btn-soft btn-sm" onclick="openEditDoc('${d.id}')">Edit</button>
          <button class="btn-danger" onclick="deleteDoc('${d.id}', '${esc(d.title)}')">Delete</button>
        </div>
      </td>
    </tr>`;
  }).join("") || `<tr><td colspan="6" class="muted">No matching documents.</td></tr>`;
}

async function callFn(name, body) {
  const token = (await sb.auth.getSession()).data.session?.access_token;
  const res = await fetch(`${SUPABASE_URL}/functions/v1/${name}`, {
    method: "POST",
    headers: { apikey: SUPABASE_ANON_KEY, Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify(body)
  });
  const json = await res.json();
  if (!res.ok) throw new Error(json.error || json.message || `HTTP ${res.status}`);
  return json;
}

$("uploadForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  const file = $("upFile").files[0];
  if (!file) return;
  if (file.size > 10 * 1024 * 1024) { alert("Max PDF size is 10 MB."); return; }

  const btn = $("upSubmitBtn");
  const wrap = $("upProgressWrap");
  const bar = $("upProgressBar");
  const txt = $("upProgressText");
  btn.disabled = true;
  wrap.classList.remove("hidden");
  bar.style.width = "10%";
  txt.textContent = "10% · Requesting upload URL…";

  try {
    const vis = $("upVisibility").value;
    const up = await callFn("create-upload", {
      file_name: file.name,
      content_type: "application/pdf",
      file_size: file.size,
      visibility: vis
    });

    await new Promise((resolve, reject) => {
      const xhr = new XMLHttpRequest();
      xhr.open("PUT", up.upload_url, true);
      xhr.setRequestHeader("Content-Type", "application/pdf");
      xhr.upload.onprogress = (ev) => {
        if (ev.lengthComputable) {
          const pct = Math.min(85, 15 + Math.round((ev.loaded / ev.total) * 70));
          bar.style.width = pct + "%";
          txt.textContent = `${pct}% · Uploading to Tigris…`;
        }
      };
      xhr.onload = () => (xhr.status >= 200 && xhr.status < 300 ? resolve() : reject(new Error(`Tigris HTTP ${xhr.status}`)));
      xhr.onerror = () => reject(new Error("Network error uploading to Tigris"));
      xhr.send(file);
    });

    bar.style.width = "92%";
    txt.textContent = "92% · Finalizing metadata…";
    const desc = `[${$("upCategory").value}]` + ($("upDesc").value.trim() ? " " + $("upDesc").value.trim() : "");
    await callFn("complete-upload", {
      file_key: up.file_key,
      title: $("upTitle").value.trim(),
      description: desc,
      subject: $("upSubject").value.trim(),
      visibility: vis
    });

    bar.style.width = "100%";
    txt.textContent = "100% · Uploaded!";
    $("uploadForm").reset();
    await refreshAll();
  } catch (err) {
    alert("Upload failed: " + err.message);
  } finally {
    btn.disabled = false;
    setTimeout(() => wrap.classList.add("hidden"), 1500);
  }
});

window.downloadDoc = async function(id) {
  try {
    const res = await callFn("download-document", { document_id: id });
    window.open(res.download_url, "_blank", "noopener");
  } catch (err) { alert("Download error: " + err.message); }
};

window.reviewDoc = async function(id, approve) {
  const { error } = await sb.from("documents").update({
    visibility: approve ? "shared" : "private",
    status: approve ? "published" : "rejected"
  }).eq("id", id);
  if (error) alert(error.message);
  else await refreshAll();
};

window.deleteDoc = async function(id, title) {
  if (!confirm(`Delete "${title}" from Tigris and Supabase?`)) return;
  try {
    await callFn("delete-document", { document_id: id });
    await refreshAll();
  } catch (err) { alert("Delete failed: " + err.message); }
};

window.openEditDoc = function(id) {
  const d = state.docs.find((x) => x.id === id);
  if (!d) return;
  openModal("Edit Document", `
    <label>Title</label><input id="edTitle" value="${esc(d.title)}" />
    <label>Subject</label><input id="edSub" value="${esc(d.subject)}" />
    <label>Description</label><input id="edDesc" value="${esc(d.description)}" />
    <label>Status</label>
    <select id="edStatus">
      <option value="published" ${d.status === "published" ? "selected" : ""}>Shared & Published</option>
      <option value="private" ${d.status === "private" ? "selected" : ""}>Private</option>
      <option value="pending_review" ${d.status === "pending_review" ? "selected" : ""}>Pending Review</option>
      <option value="rejected" ${d.status === "rejected" ? "selected" : ""}>Rejected</option>
    </select>
    <button id="edSaveBtn" class="btn-primary full">Save Changes</button>
  `, async () => {
    const st = $("edStatus").value;
    const { error } = await sb.from("documents").update({
      title: $("edTitle").value.trim(),
      subject: $("edSub").value.trim(),
      description: $("edDesc").value.trim(),
      visibility: st === "published" ? "shared" : "private",
      status: st
    }).eq("id", id);
    if (error) alert(error.message);
    else { closeModal(); await refreshAll(); }
  });
};

// ---------------------------------------------------------------------------
// Users & Profiles
// ---------------------------------------------------------------------------

$("userSearch").addEventListener("input", renderUsers);

function renderUsers() {
  const q = $("userSearch").value.trim().toLowerCase();
  const rows = state.users.filter((u) => !q || `${u.full_name} ${u.username} ${u.email} ${u.usn} ${u.college}`.toLowerCase().includes(q));
  $("usersTbody").innerHTML = rows.map((u) => `<tr>
    <td><strong>${esc(u.full_name || "—")}</strong></td>
    <td>${u.username ? `<code>@${esc(u.username)}</code>` : `<span class="muted">not set</span>`}</td>
    <td>${esc(u.email || "")}</td>
    <td>${esc(u.college || "—")}<div class="muted">${esc(u.usn || "")}</div></td>
    <td>Sem ${esc(u.semester || 1)} · ${esc(u.section || "—")}</td>
    <td><span class="pill ${u.role === "admin" ? "pill-green" : "pill-soft"}">${esc(u.role)}</span></td>
    <td><button class="btn-soft btn-sm" onclick="openEditUser('${u.id}')">Edit Profile</button></td>
  </tr>`).join("") || `<tr><td colspan="7" class="muted">No matching users.</td></tr>`;
}

window.openEditUser = function(id) {
  const u = state.users.find((x) => x.id === id);
  if (!u) return;
  openModal("Edit User Profile", `
    <label>Full Name</label><input id="euName" value="${esc(u.full_name || "")}" />
    <label>Unique @Username (lowercase a-z, 0-9, _)</label><input id="euUser" value="${esc(u.username || "")}" />
    <label>Phone</label><input id="euPhone" value="${esc(u.phone || "")}" />
    <label>College</label><input id="euCollege" value="${esc(u.college || "")}" />
    <label>USN</label><input id="euUsn" value="${esc(u.usn || "")}" />
    <label>Stream</label><input id="euStream" value="${esc(u.stream || "")}" />
    <label>Semester</label><input id="euSem" type="number" min="1" max="8" value="${esc(u.semester || 3)}" />
    <label>Section</label><input id="euSec" value="${esc(u.section || "")}" />
    <label>Role</label>
    <select id="euRole">
      <option value="student" ${u.role === "student" ? "selected" : ""}>student</option>
      <option value="admin" ${u.role === "admin" ? "selected" : ""}>admin</option>
    </select>
    <button id="edSaveBtn" class="btn-primary full">Save Profile</button>
  `, async () => {
    const uname = $("euUser").value.trim().replace(/^@+/, "").toLowerCase();
    const { error } = await sb.from("profiles").update({
      full_name: $("euName").value.trim(),
      username: uname || null,
      phone: $("euPhone").value.trim(),
      college: $("euCollege").value.trim(),
      usn: $("euUsn").value.trim().toUpperCase(),
      stream: $("euStream").value.trim(),
      semester: Number($("euSem").value || 3),
      section: $("euSec").value.trim().toUpperCase(),
      role: $("euRole").value
    }).eq("id", id);
    if (error) alert(error.message);
    else { closeModal(); await refreshAll(); }
  });
};

// ---------------------------------------------------------------------------
// Communities & Leaderboard
// ---------------------------------------------------------------------------

$("commForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  const code = "SEM" + Math.random().toString(36).substring(2, 7).toUpperCase();
  const isBroadcast = $("commBroadcast").value === "true";
  const { data, error } = await sb.from("communities").insert({
    name: $("commName").value.trim(),
    description: $("commDesc").value.trim(),
    kind: isBroadcast ? "channel" : "community",
    is_broadcast: isBroadcast,
    invite_code: code,
    is_public: $("commPublic").value === "true",
    college: $("commCollege").value.trim(),
    created_by: state.session.user.id
  }).select("*").single();
  if (error) { alert(error.message); return; }
  await sb.from("community_members").insert({ community_id: data.id, user_id: state.session.user.id, role: "owner" });
  $("commForm").reset();
  await refreshAll();
});

function renderComms() {
  $("commsTbody").innerHTML = state.comms.map((c) => `<tr>
    <td><strong>${esc(c.name)}</strong><div class="muted">${esc(c.description || "")}</div></td>
    <td><span class="pill pill-soft">${esc(c.kind.toUpperCase())}</span></td>
    <td><code>${esc(c.invite_code)}</code></td>
    <td>${c.is_public ? "Public" : "Private"}</td>
    <td>${esc(c.college || "—")}</td>
    <td>
      <div class="act-row">
        <button class="btn-primary btn-sm" onclick="openCommRoom('${c.id}')">Open</button>
        <button class="btn-soft btn-sm" onclick="toggleCommVis('${c.id}', ${!c.is_public})">${c.is_public ? "Make Private" : "Make Public"}</button>
        <button class="btn-danger" onclick="deleteComm('${c.id}', '${esc(c.name)}')">Delete</button>
      </div>
    </td>
  </tr>`).join("") || `<tr><td colspan="6" class="muted">No communities yet.</td></tr>`;
}

window.openCommRoom = async function(id) {
  const c = state.comms.find((x) => x.id === id);
  if (!c) return;
  openModal(`${c.name} (${c.invite_code})`, `<div class="muted">Loading messages &amp; members…</div><button id="edSaveBtn" class="btn-soft full">Close</button>`, () => closeModal());

  const [msgRes, memRes] = await Promise.all([
    sb.from("community_messages").select("*").eq("community_id", id).order("created_at", { ascending: true }).limit(80),
    sb.rpc("get_community_members", { p_community_id: id })
  ]);
  const msgs = msgRes.data || [];
  const mems = memRes.data || [];

  const memHtml = mems.length
    ? mems.map((m) => `<span class="pill pill-soft">${esc(m.username ? "@" + m.username : m.full_name || "Member")} (${esc(m.role)})</span>`).join(" ")
    : `<span class="muted">No members yet</span>`;

  const msgHtml = msgs.length
    ? msgs.map((m) => `
      <div style="border:1px solid var(--border);border-radius:10px;padding:8px 10px;margin-bottom:8px;background:${m.is_pinned ? "#fffbeb" : "#f8fafc"}">
        <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
          <strong>${esc(m.sender_name || "Student")} ${m.is_pinned ? "📌" : ""}</strong>
          <div class="act-row">
            <button class="btn-soft btn-sm" onclick="adminPinMsg('${m.id}', ${!m.is_pinned}, '${id}')">${m.is_pinned ? "Unpin" : "Pin"}</button>
            <button class="btn-danger" onclick="adminDelMsg('${m.id}', '${id}')">Delete</button>
          </div>
        </div>
        <div style="margin-top:4px;font-size:13px;">${esc(m.body)}</div>
      </div>`).join("")
    : `<div class="muted" style="margin-bottom:10px;">No messages yet.</div>`;

  $("modalBody").innerHTML = `
    <div style="margin-bottom:10px;"><strong>Members (${mems.length}):</strong><div style="margin-top:6px;display:flex;flex-wrap:wrap;gap:6px;">${memHtml}</div></div>
    <div style="max-height:260px;overflow-y:auto;margin-bottom:10px;">${msgHtml}</div>
    <div style="display:flex;gap:8px;">
      <input id="adminMsgIn" type="text" placeholder="Send announcement as Admin…" />
      <button id="adminSendBtn" class="btn-primary">Send</button>
    </div>
    <button id="edSaveBtn" class="btn-soft full">Close</button>
  `;
  $("edSaveBtn").onclick = () => closeModal();
  $("adminSendBtn").onclick = async () => {
    const body = $("adminMsgIn").value.trim();
    if (!body) return;
    const sender = state.profile?.username ? "@" + state.profile.username : (state.profile?.full_name || "Semestra Admin");
    const { error } = await sb.from("community_messages").insert({
      community_id: id,
      sender_id: state.session.user.id,
      sender_name: sender,
      body
    });
    if (error) alert(error.message);
    else await openCommRoom(id);
  };
};

window.adminPinMsg = async function(msgId, pin, commId) {
  const { error } = await sb.from("community_messages").update({ is_pinned: pin }).eq("id", msgId);
  if (error) alert(error.message); else await openCommRoom(commId);
};

window.adminDelMsg = async function(msgId, commId) {
  const { error } = await sb.from("community_messages").delete().eq("id", msgId);
  if (error) alert(error.message); else await openCommRoom(commId);
};

window.toggleCommVis = async function(id, isPublic) {
  const { error } = await sb.from("communities").update({ is_public: isPublic }).eq("id", id);
  if (error) alert(error.message); else await refreshAll();
};

window.deleteComm = async function(id, name) {
  if (!confirm(`Delete community "${name}" and all its messages?`)) return;
  const { error } = await sb.from("communities").delete().eq("id", id);
  if (error) alert(error.message); else await refreshAll();
};

// Campus & Help Desk
// ---------------------------------------------------------------------------

$("campusEventForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  const { error } = await sb.from("campus_clubs_events").insert({
    title: $("ceTitle").value.trim(),
    category: $("ceCategory").value.trim() || "Event",
    college: $("ceCollege").value.trim() || "VTU",
    event_date: $("ceDate").value || null,
    description: $("ceDesc").value.trim(),
    created_by: state.session.user.id
  });
  if (error) { alert(error.message); return; }
  $("campusEventForm").reset();
  await refreshAll();
});

function renderCampus() {
  $("campusClubsTbody").innerHTML = state.campusClubs.map((c) => `<tr>
    <td><strong>${esc(c.title)}</strong><div class="muted">${esc(c.description || "")}</div></td>
    <td><span class="pill pill-soft">${esc(c.category || "Event")}</span></td>
    <td>${esc(c.college || "—")}</td>
    <td>${esc(c.event_date || "—")}</td>
    <td class="actions-cell"><button class="btn-danger" onclick="delCampusClub('${c.id}')">Delete</button></td>
  </tr>`).join("") || `<tr><td colspan="5" class="muted">No campus clubs or events yet.</td></tr>`;

  $("campusHelpTbody").innerHTML = state.campusHelp.map((h) => `<tr>
    <td><strong>${esc(h.title || "Help Request")}</strong><div class="muted">${esc(h.body || "")}</div></td>
    <td>${esc(h.subject || "General")}</td>
    <td><span class="pill ${h.status === "resolved" ? "pill-green" : "pill-amber"}">${esc(h.status || "open")}</span></td>
    <td>${(h.created_at || "").slice(0, 10)}</td>
    <td class="actions-cell">
      <button class="btn-soft" onclick="toggleHelpStatus('${h.id}','${h.status === "resolved" ? "open" : "resolved"}')">${h.status === "resolved" ? "Reopen" : "Resolve"}</button>
      <button class="btn-danger" onclick="delCampusHelp('${h.id}')">Delete</button>
    </td>
  </tr>`).join("") || `<tr><td colspan="5" class="muted">No student help requests yet.</td></tr>`;
}

window.delCampusClub = async function(id) {
  if (!confirm("Delete this club/event?")) return;
  const { error } = await sb.from("campus_clubs_events").delete().eq("id", id);
  if (error) alert(error.message); else await refreshAll();
};

window.toggleHelpStatus = async function(id, nextStatus) {
  const { error } = await sb.from("campus_help_requests").update({ status: nextStatus }).eq("id", id);
  if (error) alert(error.message); else await refreshAll();
};

window.delCampusHelp = async function(id) {
  if (!confirm("Delete this help request?")) return;
  const { error } = await sb.from("campus_help_requests").delete().eq("id", id);
  if (error) alert(error.message); else await refreshAll();
};

function renderLeaderboard() {
  $("lbTbody").innerHTML = state.leaderboard.map((l) => `<tr>
    <td><strong>${esc(l.display_name || "Student")}</strong></td>
    <td>${esc(l.college || "—")}</td>
    <td>${esc(l.stream || "")} Sem ${esc(l.semester || "")}</td>
    <td>${esc(l.focus_week || 0)} min</td>
    <td>${esc(l.streak_days || 0)}d</td>
    <td>${esc(l.readiness_score || 0)}/100</td>
  </tr>`).join("") || `<tr><td colspan="6" class="muted">No leaderboard entries yet.</td></tr>`;
}

// Modal Helpers
function openModal(title, html, onSave) {
  $("modalTitle").textContent = title;
  $("modalBody").innerHTML = html;
  $("modalBackdrop").classList.remove("hidden");
  $("edSaveBtn").onclick = onSave;
}
function closeModal() { $("modalBackdrop").classList.add("hidden"); }
$("modalClose").onclick = closeModal;

// Auto-restore existing session
sb.auth.getSession().then(({ data }) => {
  if (data?.session) verifyAdminAndBoot(data.session);
});
