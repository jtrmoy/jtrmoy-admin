/*
 * jtrmoy Admin Panel (serverless, GitHub Pages)
 *
 * The user list lives in users.json next to this page. Passwords are never
 * stored: each user has only a salted PBKDF2-SHA-256 hash (100,000 iterations).
 * Changes are committed to the repository through the GitHub Contents API with
 * a fine-grained token that stays in this browser's localStorage only.
 */
(function () {
  "use strict";

  const ITERATIONS = 100000;
  const SALT_BYTES = 16;
  const MIN_PASSWORD_LENGTH = 6;
  const LS_KEY = "jtrmoy.admin.github";
  const SESSION_KEY = "jtrmoy.admin.signedIn";

  const $ = (id) => document.getElementById(id);
  const enc = new TextEncoder();

  let data = { version: 1, updatedAt: null, users: [] };
  let editingId = null; // loginId being edited, null when adding
  let dirty = false;    // unsaved changes (only possible without a token)

  // ------------------------------------------------------------------
  // Crypto helpers
  // ------------------------------------------------------------------
  function bytesToBase64(bytes) {
    let s = "";
    for (const b of bytes) s += String.fromCharCode(b);
    return btoa(s);
  }

  function base64ToBytes(str) {
    const s = atob(String(str || "").replace(/\s+/g, ""));
    const out = new Uint8Array(s.length);
    for (let i = 0; i < s.length; i++) out[i] = s.charCodeAt(i);
    return out;
  }

  function utf8ToBase64(str) {
    return bytesToBase64(enc.encode(str));
  }

  function base64ToUtf8(b64) {
    return new TextDecoder().decode(base64ToBytes(b64));
  }

  async function deriveHash(password, saltBytes, iterations) {
    const key = await crypto.subtle.importKey("raw", enc.encode(String(password)), { name: "PBKDF2" }, false, ["deriveBits"]);
    const bits = await crypto.subtle.deriveBits(
      { name: "PBKDF2", salt: saltBytes, iterations: iterations || ITERATIONS, hash: "SHA-256" },
      key,
      256
    );
    return new Uint8Array(bits);
  }

  async function hashPassword(password) {
    const salt = new Uint8Array(SALT_BYTES);
    crypto.getRandomValues(salt);
    const hash = await deriveHash(password, salt, ITERATIONS);
    return { salt: bytesToBase64(salt), hash: bytesToBase64(hash), iterations: ITERATIONS };
  }

  function safeEqual(a, b) {
    if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
    let diff = 0;
    for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
    return diff === 0;
  }

  async function passwordMatches(user, password) {
    if (!user || !user.salt || !user.hash || typeof password !== "string") return false;
    try {
      const h = await deriveHash(password, base64ToBytes(user.salt), user.iterations || ITERATIONS);
      return safeEqual(bytesToBase64(h), user.hash);
    } catch (e) {
      return false;
    }
  }

  // ------------------------------------------------------------------
  // User helpers
  // ------------------------------------------------------------------
  const norm = (id) => String(id == null ? "" : id).trim();
  const sameId = (a, b) => norm(a).toLowerCase() === norm(b).toLowerCase();

  function isExpired(u, now) {
    if (!u.expiresAt) return false;
    const t = new Date(u.expiresAt).getTime();
    return isNaN(t) || t <= (now || Date.now());
  }

  function isUsable(u) {
    return u.active === true && !isExpired(u);
  }

  function findUser(loginId) {
    return data.users.find((u) => sameId(u.loginId, loginId)) || null;
  }

  function activeAdmins(except) {
    return data.users.filter((u) => u.role === "admin" && u.active === true && !isExpired(u) && !(except && sameId(u.loginId, except)));
  }

  function normalizeData(obj) {
    if (!obj || typeof obj !== "object" || !Array.isArray(obj.users)) throw new Error("users.json has an unexpected format.");
    obj.users = obj.users.filter((u) => u && typeof u === "object" && norm(u.loginId));
    return obj;
  }

  async function loadUsers() {
    const res = await fetch("./users.json?t=" + Date.now(), { cache: "no-store" });
    if (!res.ok) throw new Error("Could not load users.json (HTTP " + res.status + ").");
    data = normalizeData(await res.json());
    dirty = false;
    return data;
  }

  function serialize() {
    data.version = data.version || 1;
    data.updatedAt = new Date().toISOString();
    return JSON.stringify(data, null, 2) + "\n";
  }

  // ------------------------------------------------------------------
  // GitHub connection
  // ------------------------------------------------------------------
  function detectRepo() {
    const host = location.hostname;
    const m = /^([^.]+)\.github\.io$/i.exec(host);
    if (!m) return null;
    const seg = location.pathname.split("/").filter(Boolean);
    // Project page: /<repo>/...   User page: <owner>.github.io/ served from <owner>.github.io repo
    if (seg.length && !/\.(html?)$/i.test(seg[0])) return { owner: m[1], repo: seg[0] };
    return { owner: m[1], repo: m[1] + ".github.io" };
  }

  function readConn() {
    let saved = {};
    try { saved = JSON.parse(localStorage.getItem(LS_KEY) || "{}") || {}; } catch (e) { saved = {}; }
    const det = detectRepo() || {};
    return {
      owner: saved.owner || det.owner || "",
      repo: saved.repo || det.repo || "jtrmoy-admin",
      branch: saved.branch || "main",
      path: saved.path || "users.json",
      token: saved.token || ""
    };
  }

  function fillConnForm() {
    const c = readConn();
    $("ghOwner").value = c.owner;
    $("ghRepo").value = c.repo;
    $("ghBranch").value = c.branch;
    $("ghPath").value = c.path;
    $("ghToken").value = c.token;
  }

  function formConn() {
    return {
      owner: $("ghOwner").value.trim(),
      repo: $("ghRepo").value.trim(),
      branch: $("ghBranch").value.trim() || "main",
      path: ($("ghPath").value.trim() || "users.json").replace(/^\/+/, ""),
      token: $("ghToken").value.trim()
    };
  }

  function ghHeaders(c) {
    const h = { Accept: "application/vnd.github+json", "X-GitHub-Api-Version": "2022-11-28" };
    if (c.token) h.Authorization = "Bearer " + c.token;
    return h;
  }

  function contentsUrl(c) {
    const path = c.path.split("/").map(encodeURIComponent).join("/");
    return "https://api.github.com/repos/" + encodeURIComponent(c.owner) + "/" + encodeURIComponent(c.repo) + "/contents/" + path;
  }

  async function ghGetFile(c) {
    const res = await fetch(contentsUrl(c) + "?ref=" + encodeURIComponent(c.branch) + "&t=" + Date.now(), {
      headers: ghHeaders(c),
      cache: "no-store"
    });
    let body = null;
    try { body = await res.json(); } catch (e) { body = null; }
    return { status: res.status, ok: res.ok, body: body || {} };
  }

  function ghError(status, body) {
    const msg = body && body.message ? body.message : "";
    if (status === 401) return "GitHub rejected the token (401). Check that it was copied completely and has not expired.";
    if (status === 403) return "GitHub refused access (403). The token needs Contents: Read and write on this repository.";
    if (status === 404) return "Repository or users.json not found (404). Check owner, repository, branch and path, and that the token can access this repository.";
    if (status === 409 || status === 422) return "GitHub reported a conflict (" + status + "). Reload users.json and try again. " + msg;
    return "GitHub error " + status + (msg ? ": " + msg : "");
  }

  // Commit the current in-memory data. Returns true on success.
  async function commitToGitHub(message) {
    const c = readConn();
    if (!c.token || !c.owner || !c.repo) return null; // no token: manual mode
    const cur = await ghGetFile(c);
    if (!cur.ok) throw new Error(ghError(cur.status, cur.body));
    const payload = {
      message: message || "Update users.json via jtrmoy Admin Panel",
      content: utf8ToBase64(serialize()),
      sha: cur.body.sha,
      branch: c.branch
    };
    const res = await fetch(contentsUrl(c), {
      method: "PUT",
      headers: Object.assign({ "Content-Type": "application/json" }, ghHeaders(c)),
      body: JSON.stringify(payload)
    });
    let body = null;
    try { body = await res.json(); } catch (e) { body = null; }
    if (!res.ok) throw new Error(ghError(res.status, body));
    dirty = false;
    return true;
  }

  // Apply a mutation, then save it to GitHub (or mark it unsaved in manual mode).
  async function applyChange(mutate, message) {
    const before = JSON.stringify(data);
    try {
      mutate();
    } catch (e) {
      data = JSON.parse(before);
      setMsg("saveMsg", e.message, "error");
      return false;
    }
    render();
    setMsg("saveMsg", "Saving\u2026");
    try {
      const r = await commitToGitHub(message);
      if (r) {
        setMsg("saveMsg", "Saved to GitHub (live in ~30\u201360s).", "ok");
      } else {
        dirty = true;
        setMsg("saveMsg", "Change applied in this browser only. No GitHub token is set, so click \"Download users.json\" and upload it to the repository.", "error");
      }
      return true;
    } catch (e) {
      data = JSON.parse(before);
      render();
      setMsg("saveMsg", "Not saved: " + e.message, "error");
      return false;
    }
  }

  // ------------------------------------------------------------------
  // Rendering
  // ------------------------------------------------------------------
  function setMsg(id, text, kind) {
    const el = $(id);
    el.textContent = text || "";
    el.classList.toggle("error", kind === "error");
    el.classList.toggle("ok", kind === "ok");
  }

  function fmtDate(iso) {
    if (!iso) return "No expiry";
    const d = new Date(iso);
    return isNaN(d) ? String(iso) : d.toISOString().slice(0, 10);
  }

  function esc(s) {
    return String(s == null ? "" : s).replace(/[&<>"']/g, (ch) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[ch]));
  }

  function render() {
    const total = data.users.length;
    const active = data.users.filter(isUsable).length;
    $("statTotal").textContent = total;
    $("statActive").textContent = active;
    $("statInactive").textContent = total - active;

    const rows = $("userRows");
    rows.innerHTML = "";
    for (const u of data.users) {
      const tr = document.createElement("tr");
      let status;
      if (u.active !== true) status = '<span class="pill off">Disabled</span>';
      else if (isExpired(u)) status = '<span class="pill exp">Expired</span>';
      else status = '<span class="pill on">Active</span>';
      tr.innerHTML =
        "<td>" + esc(u.loginId) + "</td>" +
        "<td>" + esc(u.name || "") + "</td>" +
        "<td>" + esc(u.role === "admin" ? "Admin" : "User") + "</td>" +
        "<td>" + status + "</td>" +
        "<td>" + esc(fmtDate(u.expiresAt)) + "</td>" +
        "<td>" + esc(u.createdAt ? String(u.createdAt).slice(0, 10) : "") + "</td>" +
        '<td><div class="row">' +
        '<button class="btn secondary small-btn" data-act="toggle">' + (u.active === true ? "Disable" : "Enable") + "</button>" +
        '<button class="btn secondary small-btn" data-act="edit">Edit / Reset password</button>' +
        '<button class="btn danger small-btn" data-act="delete">Delete</button>' +
        "</div></td>";
      tr.dataset.id = u.loginId;
      rows.appendChild(tr);
    }
  }

  function showApp(on) {
    $("loginView").classList.toggle("hidden", on);
    $("appView").classList.toggle("hidden", !on);
    $("signOutBtn").classList.toggle("hidden", !on);
  }

  // ------------------------------------------------------------------
  // Login
  // ------------------------------------------------------------------
  $("loginForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    setMsg("loginMsg", "");
    const id = $("loginId").value;
    const pw = $("loginPw").value;
    $("loginPw").value = "";
    try {
      await loadUsers();
    } catch (err) {
      setMsg("loginMsg", err.message, "error");
      return;
    }
    const u = findUser(id);
    const ok = u && (await passwordMatches(u, pw));
    if (!ok) { setMsg("loginMsg", "Incorrect Login ID or Password.", "error"); return; }
    if (u.role !== "admin") { setMsg("loginMsg", "This account is not an administrator.", "error"); return; }
    if (u.active !== true) { setMsg("loginMsg", "This administrator account is disabled.", "error"); return; }
    if (isExpired(u)) { setMsg("loginMsg", "This administrator account has expired.", "error"); return; }
    try { sessionStorage.setItem(SESSION_KEY, u.loginId); } catch (err) { /* ignore */ }
    $("loginId").value = "";
    fillConnForm();
    showApp(true);
    render();
  });

  $("signOutBtn").addEventListener("click", () => {
    try { sessionStorage.removeItem(SESSION_KEY); } catch (e) { /* ignore */ }
    showApp(false);
  });

  async function restoreSession() {
    let id = null;
    try { id = sessionStorage.getItem(SESSION_KEY); } catch (e) { id = null; }
    try {
      await loadUsers();
    } catch (err) {
      showApp(false);
      setMsg("loginMsg", err.message, "error");
      return;
    }
    const u = id ? findUser(id) : null;
    if (u && u.role === "admin" && u.active === true && !isExpired(u)) {
      fillConnForm();
      showApp(true);
      render();
    } else {
      showApp(false);
    }
  }

  // ------------------------------------------------------------------
  // GitHub connection buttons
  // ------------------------------------------------------------------
  $("ghSaveBtn").addEventListener("click", () => {
    const c = formConn();
    try {
      localStorage.setItem(LS_KEY, JSON.stringify(c));
      setMsg("ghMsg", "Connection saved in this browser.", "ok");
    } catch (e) {
      setMsg("ghMsg", "Could not save to localStorage: " + e.message, "error");
    }
  });

  $("ghForgetBtn").addEventListener("click", () => {
    const c = formConn();
    c.token = "";
    $("ghToken").value = "";
    try { localStorage.setItem(LS_KEY, JSON.stringify(c)); } catch (e) { /* ignore */ }
    setMsg("ghMsg", "Token removed from this browser.", "ok");
  });

  $("ghTestBtn").addEventListener("click", async () => {
    const c = formConn();
    if (!c.owner || !c.repo) { setMsg("ghMsg", "Enter the owner and repository.", "error"); return; }
    setMsg("ghMsg", "Testing\u2026");
    try {
      const r = await ghGetFile(c);
      if (!r.ok) { setMsg("ghMsg", ghError(r.status, r.body), "error"); return; }
      let perms = "";
      try {
        const repoRes = await fetch("https://api.github.com/repos/" + encodeURIComponent(c.owner) + "/" + encodeURIComponent(c.repo), { headers: ghHeaders(c) });
        const repo = await repoRes.json();
        if (repo && repo.permissions) perms = repo.permissions.push ? " Write access confirmed." : " Note: this token does not appear to have write access.";
      } catch (e) { /* optional check */ }
      setMsg("ghMsg", "Connected: " + c.owner + "/" + c.repo + " (" + c.branch + "), " + c.path + " found." + (c.token ? perms : " No token entered, so saving will be manual."), c.token ? "ok" : "");
    } catch (e) {
      setMsg("ghMsg", "Could not reach GitHub: " + e.message, "error");
    }
  });

  // ------------------------------------------------------------------
  // Users table actions
  // ------------------------------------------------------------------
  $("userRows").addEventListener("click", async (e) => {
    const btn = e.target.closest("button[data-act]");
    if (!btn) return;
    const id = btn.closest("tr").dataset.id;
    const u = findUser(id);
    if (!u) return;
    const act = btn.dataset.act;

    if (act === "edit") { openDialog(u); return; }

    if (act === "toggle") {
      if (u.active === true && u.role === "admin" && activeAdmins(u.loginId).length === 0) {
        setMsg("saveMsg", "You cannot disable the last active admin.", "error");
        return;
      }
      await applyChange(() => { u.active = u.active !== true; }, (u.active ? "Enable" : "Disable") + " user " + u.loginId);
      return;
    }

    if (act === "delete") {
      if (u.role === "admin" && u.active === true && activeAdmins(u.loginId).length === 0) {
        setMsg("saveMsg", "You cannot delete the last active admin.", "error");
        return;
      }
      if (!confirm("Delete user " + u.loginId + "? They will be locked out of the extension.")) return;
      await applyChange(() => { data.users = data.users.filter((x) => !sameId(x.loginId, u.loginId)); }, "Delete user " + u.loginId);
    }
  });

  $("reloadBtn").addEventListener("click", async () => {
    if (dirty && !confirm("There are changes that were not saved to GitHub. Reload and lose them?")) return;
    try {
      await loadUsers();
      render();
      setMsg("saveMsg", "Reloaded users.json.", "ok");
    } catch (err) {
      setMsg("saveMsg", err.message, "error");
    }
  });

  $("downloadBtn").addEventListener("click", () => {
    const blob = new Blob([serialize()], { type: "application/json" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "users.json";
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  });

  window.addEventListener("beforeunload", (e) => {
    if (dirty) { e.preventDefault(); e.returnValue = ""; }
  });

  // ------------------------------------------------------------------
  // Add / edit dialog
  // ------------------------------------------------------------------
  function openDialog(user) {
    editingId = user ? user.loginId : null;
    $("dialogTitle").textContent = user ? "Edit user " + user.loginId : "Add user";
    $("fLoginId").value = user ? user.loginId : "";
    $("fLoginId").readOnly = !!user;
    $("fName").value = user ? user.name || "" : "";
    $("fRole").value = user && user.role === "admin" ? "admin" : "user";
    $("fPw").value = "";
    $("fPw2").value = "";
    $("fPw").required = !user;
    $("pwHint").textContent = user ? "(leave empty to keep the current password)" : "(at least " + MIN_PASSWORD_LENGTH + " characters)";
    $("fExpiry").value = user && user.expiresAt ? fmtDate(user.expiresAt) : "";
    $("fActive").checked = user ? user.active === true : true;
    setMsg("dialogMsg", "");
    $("userDialog").showModal();
  }

  $("addBtn").addEventListener("click", () => openDialog(null));
  $("dialogCancel").addEventListener("click", () => $("userDialog").close());

  function expiryFromInput(v) {
    if (!v) return null;
    if (!/^\d{4}-\d{2}-\d{2}$/.test(v)) throw new Error("Invalid expiry date.");
    return v + "T23:59:59.999Z";
  }

  $("userForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    setMsg("dialogMsg", "");
    const loginId = norm($("fLoginId").value);
    const name = $("fName").value.trim();
    const role = $("fRole").value === "admin" ? "admin" : "user";
    const pw = $("fPw").value;
    const pw2 = $("fPw2").value;
    const active = $("fActive").checked;
    let expiresAt;
    try {
      expiresAt = expiryFromInput($("fExpiry").value);
    } catch (err) {
      setMsg("dialogMsg", err.message, "error");
      return;
    }
    if (!loginId) { setMsg("dialogMsg", "Please enter a Login ID.", "error"); return; }
    if (!editingId && findUser(loginId)) { setMsg("dialogMsg", "A user with this Login ID already exists.", "error"); return; }
    if (!editingId || pw || pw2) {
      if (pw.length < MIN_PASSWORD_LENGTH) { setMsg("dialogMsg", "Password must be at least " + MIN_PASSWORD_LENGTH + " characters.", "error"); return; }
      if (pw !== pw2) { setMsg("dialogMsg", "Passwords do not match.", "error"); return; }
    }

    const existing = editingId ? findUser(editingId) : null;
    if (editingId && !existing) { setMsg("dialogMsg", "This user no longer exists.", "error"); return; }

    // Protect the last active admin from being demoted, disabled or expired.
    if (existing && existing.role === "admin" && existing.active === true && !isExpired(existing)) {
      const stillAdmin = role === "admin" && active && !(expiresAt && new Date(expiresAt).getTime() <= Date.now());
      if (!stillAdmin && activeAdmins(existing.loginId).length === 0) {
        setMsg("dialogMsg", "This is the last active admin. Add another admin first.", "error");
        return;
      }
    }

    const hashed = pw ? await hashPassword(pw) : null;
    $("fPw").value = "";
    $("fPw2").value = "";

    const ok = await applyChange(() => {
      if (existing) {
        existing.name = name;
        existing.role = role;
        existing.active = active;
        existing.expiresAt = expiresAt;
        if (hashed) Object.assign(existing, hashed);
        existing.updatedAt = new Date().toISOString();
      } else {
        data.users.push({
          loginId,
          name,
          role,
          active,
          expiresAt,
          salt: hashed.salt,
          hash: hashed.hash,
          iterations: hashed.iterations,
          createdAt: new Date().toISOString()
        });
      }
    }, (existing ? "Update" : "Add") + " user " + loginId);
    if (ok) $("userDialog").close();
  });

  restoreSession();

  // Exposed for automated tests only.
  globalThis.JtrmoyAdminInternals = { hashPassword, passwordMatches, utf8ToBase64, base64ToUtf8, isExpired, detectRepo };
})();
