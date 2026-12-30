const fs = require("fs");
const path = require("path");
const express=require('express'),cors=require('cors'),{RouterOSAPI}=require('node-routeros');
const app=express();app.use(cors());app.use(express.json());
app.get('/health',(req,res)=>res.json({ok:true,service:'mikrotik-relay'}));
// node-routeros timeout is in SECONDS (default 10s), NOT milliseconds.
const DEFAULT_ROS_TIMEOUT_SEC = 15;
const BATCH_ROS_TIMEOUT_SEC = 20;

const routerMutexes = new Map();
function withRouterLock(host, port, task) {
  const key = `${String(host || "").trim().toLowerCase()}:${Number(port) || 8728}`;
  const prev = routerMutexes.get(key) || Promise.resolve();
  const next = prev.catch(() => {}).then(task);
  const cleanup = next.finally(() => {
    if (routerMutexes.get(key) === cleanup) {
      routerMutexes.delete(key);
    }
  });
  routerMutexes.set(key, cleanup);
  return next;
}

async function closeQuietly(conn) {
  if (!conn) return;
  try { await conn.close(); } catch (_) {}
}

async function connRouter({ host, port = 8728, user, password, timeout = DEFAULT_ROS_TIMEOUT_SEC }) {
  const rawTimeout = Number(timeout);
  const timeoutSec = Number.isFinite(rawTimeout)
    ? Math.max(5, Math.min(60, Math.round(rawTimeout > 1000 ? rawTimeout / 1000 : rawTimeout)))
    : DEFAULT_ROS_TIMEOUT_SEC;
  const c = new RouterOSAPI({ host, user, password, port: Number(port), timeout: timeoutSec });
  await c.connect();
  return c;
}

app.post('/test-connection', async (req, res) => {
  const { host, port, username, user, password } = req.body || {};
  const u = username || user;
  if (!host || !u) return res.status(400).json({ ok: false, error: 'Missing host/user' });
  try {
    const result = await withRouterLock(host, port || 8728, async () => {
      let c;
      try {
        c = await connRouter({ host, port, user: u, password, timeout: DEFAULT_ROS_TIMEOUT_SEC });
        const id = await c.write('/system/identity/print');
        return { ok: true, identity: id[0]?.name || 'Connected' };
      } finally {
        await closeQuietly(c);
      }
    });
    res.json(result);
  } catch (e) {
    res.status(502).json({ ok: false, error: e.message || 'Failed' });
  }
});

app.post('/generate-voucher', async (req, res) => {
  const { host, port, username, user, password, server = 'all', profile, code, voucherPassword, comment = 'app-voucher' } = req.body || {};
  const u = username || user;
  if (!host || !u || !code) return res.status(400).json({ ok: false, error: 'Missing fields' });
  try {
    await withRouterLock(host, port || 8728, async () => {
      let c;
      try {
        c = await connRouter({ host, port, user: u, password, timeout: DEFAULT_ROS_TIMEOUT_SEC });
        const p = [`=server=${server}`, `=name=${code}`, `=password=${voucherPassword || code}`, `=comment=${comment}`];
        if (profile) p.push(`=profile=${profile}`);
        await c.write('/ip/hotspot/user/add', p);
      } finally {
        await closeQuietly(c);
      }
    });
    res.json({ ok: true, code });
  } catch (e) {
    res.status(502).json({ ok: false, error: e.message || 'Failed' });
  }
});
require('./reseller-auth')(app);
require('./reseller-tickets')(app);

const BARANGAYS_FILE = path.join(__dirname, "barangays.json");
const loadBarangays = () => {
  try { return JSON.parse(fs.readFileSync(BARANGAYS_FILE, "utf8")); }
  catch (_) { return []; }
};
const saveBarangays = (list) => {
  fs.writeFileSync(BARANGAYS_FILE, JSON.stringify(list, null, 2));
};


    const parseRosLimitUptime = (input) => {
      if (input === undefined || input === null) return "";
      let raw = String(input).trim().toLowerCase();
      if (!raw || raw === "0" || raw === "unlimited" || raw === "none") return "";
      raw = raw.replace(/\s+/g, "");
      if (/^\d+(?:w|d|h|m|s)(?:\d+(?:w|d|h|m|s))*$/.test(raw)) return raw;
      const hm = raw.match(/^(\d+):(\d{1,2})(?::(\d{1,2}))?$/);
      if (hm) {
        const h = Number(hm[1]), m = Number(hm[2]), sec = Number(hm[3] || 0);
        const out = (h ? h + "h" : "") + (m ? m + "m" : "") + (sec ? sec + "s" : "");
        return out;
      }
      if (/^\d+$/.test(raw)) {
        const mins = Number(raw);
        if (mins <= 0) return "";
        return mins >= 60 && mins % 60 === 0 ? (mins / 60) + "h" : mins + "m";
      }
      const wordMatch = raw.match(/^(\d+)(mins?|minutes?|hrs?|hours?|days?|wks?|weeks?|secs?|seconds?)$/);
      if (wordMatch) {
        const n = Number(wordMatch[1]);
        const u = wordMatch[2][0];
        if (n <= 0) return "";
        return n + u;
      }
      return "";
    };
app.post("/api/hotspot/voucher", async (req, res) => {
  try {
    const b = req.body || {};
    const tObj = (b.ticket && typeof b.ticket === "object") ? b.ticket
      : (b.promo && typeof b.promo === "object") ? b.promo
      : (b.voucher && typeof b.voucher === "object") ? b.voucher
      : (Array.isArray(b.tickets) && b.tickets[0] && typeof b.tickets[0] === "object") ? b.tickets[0]
      : {};
    const rawPromoLimit =
      tObj.limitUptime ?? tObj["limit-uptime"] ?? tObj.timeLimit ?? tObj.duration ?? tObj.durationText ?? tObj.validityTime ?? tObj.minutes ?? tObj.hours ??
      b.limitUptime ?? b["limit-uptime"] ?? b.timeLimit ?? b.promoLimit ?? b.duration ?? b.durationText ?? b.minutes ?? b.hours ?? "";
    const limitUptime = parseRosLimitUptime(rawPromoLimit);
    // Safe metadata log only — never log passwords or full request bodies.
    let brList = [];
    try { brList = JSON.parse(fs.readFileSync("/opt/mikrotik-relay/barangays.json", "utf8")); } catch (_) {}
    const br = Array.isArray(brList)
      ? (brList.find(x => [x.id, x.code, x.name, x.slug, x.host, x.routerHost].filter(Boolean).includes(b.barangayId || b.barangay || b.routerId || b.host || b.routerHost)) || brList[0] || {})
      : {};
    const rawHp = String(b.remoteHostPort || br.remoteHostPort || "");
    const [hpHost, hpPort] = rawHp.includes(":") ? rawHp.split(":") : [rawHp, ""];
    const host = b.host || b.routerHost || b.routerIp || b.ip || hpHost || br.host || br.routerHost || br.ip || br.routerIp || "";
    const port = Number(b.port || b.routerPort || hpPort || br.port || br.routerPort || 8728);
    const user = b.username || b.user || b.apiUser || br.apiUsername || br.username || br.user || br.apiUser || "";
    const password = b.password || b.apiPassword || br.apiPassword || br.password || "";
    const server = b.server || b.hotspotServer || br.hotspotServer || "all";
    const code = b.code || b.voucherCode || b.name || b.ticketCode || "";
    const voucherPassword = b.voucherPassword || b.passwordVoucher || code;
    const profile = b.profile || b.profileName || "";
    const comment = b.comment || "app-voucher";
    // duplicate limitUptime removed
    if (!host || !user || !code) {
      return res.status(400).json({ ok: false, error: "Missing fields", debug: { hasHost: !!host, hasUser: !!user, hasCode: !!code } });
    }
    try {
      const startedAt = Date.now();
      let connectMs = 0;
      let addMs = 0;
      const fallbackLimit = (() => {
        if (limitUptime) return limitUptime;
        const mProf = String(profile || "").match(/(\d+)\s*([wdhms])\b/i);
        if (mProf) return mProf[1] + mProf[2].toLowerCase();
        const mCom = String(comment || "").match(/\b(\d+[wdhms])\b/i);
        if (mCom) return mCom[1].toLowerCase();
        return "";
      })();
      await withRouterLock(host, port, async () => {
        let c;
        try {
          const tConn = Date.now();
          c = await connRouter({ host, port, user, password, timeout: DEFAULT_ROS_TIMEOUT_SEC });
          connectMs = Date.now() - tConn;
          const params = ["=server=" + server, "=name=" + code, "=password=" + voucherPassword, "=comment=" + comment];
          if (profile) params.push("=profile=" + profile);
          if (fallbackLimit) params.push("=limit-uptime=" + fallbackLimit);
          const tAdd = Date.now();
          await c.write("/ip/hotspot/user/add", params);
          addMs = Date.now() - tAdd;
        } finally {
          await closeQuietly(c);
        }
      });
      console.log("ROS_ADD_USER", JSON.stringify({ code, profile, comment, connectMs, addMs, totalMs: Date.now() - startedAt }));
      return res.json({ ok: true, code });
    } catch (e) {
      return res.status(502).json({ ok: false, error: e.message || "Router failed" });
    }
  } catch (err) {
    console.error("VOUCHER_FATAL", err);
    return res.status(500).json({ ok: false, error: err.message || "Server error" });
  }
});

app.post("/api/hotspot/users", async (req, res) => {
  const startedAt = Date.now();
  try {
    const b = req.body || {};
    const cfg = resolveRouterConfig(b);
    if (!cfg.host || !cfg.user) {
      return res.status(400).json({ ok: false, error: "Missing host/user" });
    }
    const commentFilter = String(b.comment || b.mikrotikComment || "").trim();
    const namesFilter = Array.isArray(b.names)
      ? b.names.map(x => String(x || "").trim()).filter(Boolean)
      : (String(b.name || "").trim() ? [String(b.name).trim()] : []);
    const requestedProplist = String(b.proplist || "").trim();
    const safeProplist = requestedProplist && /^[a-z0-9,._-]+$/i.test(requestedProplist)
      ? requestedProplist
      : (commentFilter || namesFilter.length > 0
          ? ".id,name,comment,profile,uptime,limit-uptime,disabled"
          : ".id,name,uptime,limit-uptime,profile,comment,disabled");
    const timeoutSec = Number(b.timeoutSec || b.timeout || BATCH_ROS_TIMEOUT_SEC);

    let connectMs = 0;
    let checkMs = 0;
    try {
      const rows = await withRouterLock(cfg.host, cfg.port, async () => {
        let c;
        try {
          const tConn = Date.now();
          c = await connRouter({ host: cfg.host, port: cfg.port, user: cfg.user, password: cfg.password, timeout: timeoutSec });
          connectMs = Date.now() - tConn;
          const tCheck = Date.now();
          let out = [];
          if (commentFilter) {
            const found = await c.write("/ip/hotspot/user/print", [
              `?comment=${commentFilter}`,
              `=.proplist=${safeProplist}`
            ]);
            out = Array.isArray(found) ? found : [];
          } else if (namesFilter.length > 0) {
            const seen = new Set();
            for (const name of namesFilter) {
              const found = await c.write("/ip/hotspot/user/print", [
                `?name=${name}`,
                `=.proplist=${safeProplist}`
              ]);
              for (const row of (Array.isArray(found) ? found : [])) {
                const key = String(row.name || "").trim();
                if (!key || seen.has(key)) continue;
                seen.add(key);
                out.push(row);
              }
            }
          } else {
            // Unfiltered fetch is only for explicit usage sync and uses a restricted proplist to shrink payload.
            const found = await c.write("/ip/hotspot/user/print", [
              `=.proplist=${safeProplist}`
            ]);
            out = Array.isArray(found) ? found : [];
          }
          checkMs = Date.now() - tCheck;
          return out;
        } finally {
          await closeQuietly(c);
        }
      });
      const users = rows.map(u => ({
        id: u[".id"] || "",
        name: u.name || "",
        uptime: u.uptime || "0s",
        limitUptime: u["limit-uptime"] || "",
        profile: u.profile || "",
        comment: u.comment || "",
        disabled: u.disabled === "true" || u.disabled === true
      }));
      console.log("HOTSPOT_USERS_TIMING", JSON.stringify({
        host: cfg.host,
        filtered: Boolean(commentFilter || namesFilter.length > 0),
        comment: commentFilter || undefined,
        namesCount: namesFilter.length || undefined,
        returned: users.length,
        connectMs,
        checkMs,
        totalMs: Date.now() - startedAt
      }));
      return res.json({ ok: true, users });
    } catch (e) {
      return res.status(502).json({ ok: false, error: e.message || "Router offline or timed out" });
    }
  } catch (err) {
    return res.status(500).json({ ok: false, error: err.message || "Server error" });
  }
});

const TICKETS_FILE = path.join(__dirname, "tickets.json");

const loadTicketsSafe = () => {
  try {
    const raw = fs.readFileSync(TICKETS_FILE, "utf8");
    const parsed = JSON.parse(raw);
    if (Array.isArray(parsed)) return { container: null, list: parsed };
    if (parsed && Array.isArray(parsed.tickets)) return { container: parsed, list: parsed.tickets };
    return { container: null, list: [] };
  } catch (_) {
    return null;
  }
};

const saveTicketsAtomic = (state) => {
  const payload = state.container ? { ...state.container, tickets: state.list } : state.list;
  const tmpFile = `${TICKETS_FILE}.tmp.${process.pid}.${Date.now()}`;
  // Compact JSON reduces tickets.json size and synchronous event-loop serialization cost.
  fs.writeFileSync(tmpFile, JSON.stringify(payload));
  fs.renameSync(tmpFile, TICKETS_FILE);
};

const isValidCode = (raw) => {
  const code = String(raw ?? "").trim();
  if (!code) return false;
  const lower = code.toLowerCase();
  return lower !== "undefined" && lower !== "null" && lower !== "nan";
};

const normalizeCodeList = (input) => {
  const arr = Array.isArray(input)
    ? input
    : (typeof input === "string" ? input.split(/[\r\n,]+/) : []);
  const seen = new Set();
  const out = [];
  for (const item of arr) {
    const rawCode = (item && typeof item === "object") ? (item.code ?? item.name ?? "") : (item ?? "");
    const code = String(rawCode).trim();
    if (!isValidCode(code) || seen.has(code)) continue;
    seen.add(code);
    out.push(code);
  }
  return out;
};

const profilesMatch = (expectedProfile, actualProfile) => {
  const exp = String(expectedProfile || "").trim().toLowerCase();
  if (!exp) return true;
  const act = String(actualProfile || "").trim().toLowerCase();
  return act === exp;
};

const buildSanitizedDetail = ({ code, raw, fallbackPromo, fallbackProfile, fallbackPrice, prev }) => {
  const cleanCode = String(code || "").trim();
  if (!isValidCode(cleanCode)) return null;
  const resolvedPriceNum = Number(
    (raw && (raw.price ?? raw.unitPrice)) ??
    (prev && (prev.price ?? prev.unitPrice)) ??
    fallbackPrice ??
    0
  );
  const price = Number.isFinite(resolvedPriceNum) && resolvedPriceNum >= 0 ? resolvedPriceNum : 0;
  const resolvedPromo = String(
    (raw && (raw.promoTitle || raw.promoName || raw.promo)) ||
    (prev && (prev.promoTitle || prev.promoName || prev.promo)) ||
    fallbackPromo ||
    ""
  ).trim();
  const resolvedProfile = String(
    (raw && (raw.mikrotikProfile || raw.profile)) ||
    (prev && (prev.mikrotikProfile || prev.profile)) ||
    fallbackProfile ||
    ""
  ).trim();
  return {
    ...(prev || {}),
    code: cleanCode,
    profile: resolvedProfile,
    mikrotikProfile: resolvedProfile,
    promo: resolvedPromo,
    promoTitle: resolvedPromo,
    price,
    used: (prev && prev.used === true) || (raw && raw.used === true) || false,
    sold: (prev && prev.sold === true) || (raw && raw.sold === true) || false,
    status: (prev && prev.status) || (raw && raw.status) || "unsold"
  };
};

const appendAuditEntry = (ticket, entry) => {
  const existing = Array.isArray(ticket.auditLog) ? ticket.auditLog : [];
  const next = [...existing, { ts: Date.now(), ...entry }];
  ticket.auditLog = next.slice(-25);
};

const mergeTicketVoucherProgress = ({
  ticketId,
  orderId,
  comment,
  newCodes,
  requestedQty,
  promo,
  unitPrice,
  profile,
  batchItemsJson,
  voucherDetails,
  statusHint = "",
  auditEvent = null,
  markApprovedWhenComplete = false
}) => {
  const state = loadTicketsSafe();
  if (!state) return { persisted: false, status: "" };
  const targetId = String(ticketId || "").trim();
  const targetOrderId = orderId ? String(orderId).trim() : "";
  const targetComment = String(comment || "").trim();
  const baseCommentPrefix = targetComment ? targetComment.replace(/-p\d+-.*$/, "") : "";

  const idx = state.list.findIndex((t) => {
    const idStr = String(t.id ?? t._id ?? t.remoteId ?? "").trim();
    if (targetId && idStr === targetId) return true;
    if (targetOrderId && idStr === targetOrderId) return true;
    const savedComment = String(t.mikrotikComment || t.comment || "").trim();
    if (targetComment && savedComment && (savedComment === targetComment || savedComment === baseCommentPrefix)) return true;
    return false;
  });
  if (idx < 0) return { persisted: false, status: "" };

  const ticket = { ...state.list[idx] };
  const existingCodes = normalizeCodeList(ticket.vouchers || ticket.generatedCodes || ticket.codes);
  const incomingCodes = normalizeCodeList(newCodes);
  const mergedCodes = normalizeCodeList([...existingCodes, ...incomingCodes]);

  const fallbackPromo = String(promo || ticket.promoTitle || ticket.promoName || "").trim();
  const fallbackProfile = String(profile || ticket.mikrotikProfile || ticket.profile || "").trim();
  const fallbackPrice = Number(unitPrice ?? ticket.unitPrice ?? 0) || 0;

  // Sanitize existing voucherDetails — drop any blank/undefined placeholder entries.
  const existingDetails = Array.isArray(ticket.voucherDetails) ? ticket.voucherDetails : [];
  const detailsByCode = new Map();
  for (const d of existingDetails) {
    if (!d || typeof d !== "object") continue;
    const c = String(d.code ?? d.name ?? "").trim();
    if (!isValidCode(c)) continue;
    const sanitized = buildSanitizedDetail({
      code: c,
      raw: d,
      fallbackPromo,
      fallbackProfile,
      fallbackPrice,
      prev: detailsByCode.get(c)
    });
    if (sanitized) detailsByCode.set(c, sanitized);
  }

  // Merge incoming voucherDetails strictly for valid non-empty codes, guarding against profile overwrite.
  if (Array.isArray(voucherDetails)) {
    for (const d of voucherDetails) {
      if (!d || typeof d !== "object") continue;
      const c = String(d.code ?? d.name ?? "").trim();
      if (!isValidCode(c)) continue;
      const prev = detailsByCode.get(c);
      const prevProfile = prev ? String(prev.mikrotikProfile || prev.profile || "").trim() : "";
      const incomingProfile = String(d.mikrotikProfile || d.profile || "").trim();
      if (prevProfile && incomingProfile && !profilesMatch(prevProfile, incomingProfile)) {
        // Never overwrite an already-attached voucher with a mismatched profile.
        appendAuditEntry(ticket, {
          type: "PROFILE_MISMATCH_IGNORED",
          code: c,
          existingProfile: prevProfile,
          incomingProfile
        });
        continue;
      }
      const sanitized = buildSanitizedDetail({
        code: c,
        raw: d,
        fallbackPromo,
        fallbackProfile,
        fallbackPrice,
        prev
      });
      if (sanitized) detailsByCode.set(c, sanitized);
    }
  }

  // Strictly align voucherDetails 1-to-1 with mergedCodes: length === mergedCodes.length, zero emptyCodes.
  const alignedDetails = [];
  for (const c of mergedCodes) {
    const existingDetail = detailsByCode.get(c);
    const sanitized = existingDetail || buildSanitizedDetail({
      code: c,
      raw: null,
      fallbackPromo,
      fallbackProfile,
      fallbackPrice,
      prev: null
    });
    if (sanitized) alignedDetails.push(sanitized);
  }

  const reqQty = Math.max(
    Number(requestedQty || 0) || 0,
    Number(ticket.qty || ticket.quantity || 0) || 0,
    mergedCodes.length
  );
  const remainingQty = Math.max(0, reqQty - mergedCodes.length);
  const allDetailsValid = alignedDetails.length === mergedCodes.length &&
    alignedDetails.every((d) => isValidCode(d.code) && Boolean(d.profile) && Boolean(d.mikrotikProfile) && Boolean(d.promoTitle));
  const readyForApprove = markApprovedWhenComplete &&
    reqQty > 0 &&
    mergedCodes.length === reqQty &&
    alignedDetails.length === reqQty &&
    allDetailsValid;

  const currentStatusUpper = String(ticket.status || "").toUpperCase();
  const alreadyFinal = ["APPROVED", "COMPLETED", "PAID", "REJECTED"].includes(currentStatusUpper);
  // Never downgrade APPROVED/final or mark partial/failed chunks as APPROVED.
  let nextStatus;
  if (alreadyFinal) {
    nextStatus = ticket.status;
  } else if (readyForApprove) {
    nextStatus = "APPROVED";
  } else if (statusHint === "PARTIAL" || statusHint === "FAILED") {
    nextStatus = statusHint;
  } else {
    nextStatus = "PROCESSING";
  }

  ticket.vouchers = mergedCodes;
  ticket.generatedCodes = mergedCodes.join("\n");
  ticket.voucherDetails = alignedDetails;
  ticket.generatedCount = mergedCodes.length;
  ticket.remainingQty = remainingQty;
  if (targetComment && !ticket.mikrotikComment) ticket.mikrotikComment = targetComment;
  if (typeof batchItemsJson === "string" && batchItemsJson.trim()) {
    ticket.batchItemsJson = batchItemsJson;
  }
  if (auditEvent && typeof auditEvent === "object") {
    appendAuditEntry(ticket, auditEvent);
  }
  ticket.status = nextStatus;
  if (nextStatus === "APPROVED" && !ticket.approvedAt) {
    ticket.approvedAt = Date.now();
  }
  ticket.updatedAt = Date.now();

  state.list[idx] = ticket;
  saveTicketsAtomic(state);
  return { persisted: true, status: nextStatus, ticket };
};

const sleepMs = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

const resolveRouterConfig = (b) => {
  let brList = [];
  try { brList = JSON.parse(fs.readFileSync(BARANGAYS_FILE, "utf8")); } catch (_) {}
  const br = Array.isArray(brList)
    ? (brList.find(x => [x.id, x.code, x.name, x.slug, x.host, x.routerHost].filter(Boolean).includes(b.barangayId || b.barangay || b.routerId || b.host || b.routerHost)) || {})
    : {};
  const rawHp = String(b.remoteHostPort || b.routerHostPort || b.hostPort || br.remoteHostPort || "");
  const [hpHost, hpPort] = rawHp.includes(":") ? rawHp.split(":") : [rawHp, ""];
  return {
    host: b.host || b.routerHost || b.routerIp || b.ip || hpHost || br.host || br.routerHost || br.ip || br.routerIp || "",
    port: Number(b.port || b.routerPort || hpPort || br.port || br.routerPort || 8728),
    user: b.username || b.user || b.apiUser || br.apiUsername || br.username || br.user || br.apiUser || "",
    password: b.password || b.apiPassword || br.apiPassword || br.password || "",
    server: b.server || b.hotspotServer || br.hotspotServer || "all"
  };
};

// Idempotent batch generation endpoint:
// - Filtered ?comment=<comment> / ?name=<code> queries with =.proplist=.id,name,comment,profile
// - Strict profile & comment guard: never attaches mismatched profile or cross-batch code
// - Pre-finalize verification of actual /ip/hotspot/user profile on the target router
// - Single persistent RouterOSAPI connection per batch guarded by a per-router mutex
// - 25-pcs chunking with 60ms micro-delay inside chunk and 400ms pause between sub-chunks
// - Compact atomic tickets.json persistence with sanitized voucherDetails & auditLog
app.post("/api/generate-vouchers-batch", async (req, res) => {
  const startedAt = Date.now();
  const b = req.body || {};
  const cfg = resolveRouterConfig(b);
  const profile = String(b.profile || b.mikrotikProfile || b.profileName || "").trim();
  const promoTitle = String(b.promoTitle || b.promoName || b.promo || "").trim();
  const unitPrice = Number(b.unitPrice ?? b.price ?? 0) || 0;
  const comment = String(b.comment || b.mikrotikComment || "app-voucher").trim();
  const timeoutSec = Number(b.timeoutSec || b.timeout || BATCH_ROS_TIMEOUT_SEC);
  const limitUptime = parseRosLimitUptime(b.limitUptime ?? b["limit-uptime"] ?? "");
  const fallbackLimit = (() => {
    if (limitUptime) return limitUptime;
    const mProf = profile.match(/(\d+)\s*([wdhms])\b/i);
    if (mProf) return mProf[1] + mProf[2].toLowerCase();
    const mCom = comment.match(/\b(\d+[wdhms])\b/i);
    if (mCom) return mCom[1].toLowerCase();
    return "";
  })();
  const codes = normalizeCodeList(b.codes || b.vouchers);
  if (!cfg.host || !cfg.user || codes.length === 0) {
    return res.status(400).json({ ok: false, error: "Missing host, user, or codes array" });
  }

  const MAX_CHUNK_SIZE = 25;
  const PER_ADD_MICRO_DELAY_MS = 60;
  const BETWEEN_CHUNK_DELAY_MS = 400;

  const subChunks = [];
  for (let i = 0; i < codes.length; i += MAX_CHUNK_SIZE) {
    subChunks.push(codes.slice(i, i + MAX_CHUNK_SIZE));
  }

  let createdCodes = [];
  let existingCodes = [];
  const collidedCodes = [];
  const mismatchedCodes = [];
  const failedCodes = [];
  let totalForComment = 0;
  let connectMs = 0;
  let checkMs = 0;
  let addLoopMs = 0;
  let persistMs = 0;
  let retriesUsed = 0;
  let lastError = null;

  const isTransient = (err) => {
    const msg = String((err && err.message) || err || "").toLowerCase();
    return msg.includes("timeout") || msg.includes("timed out") || msg.includes("disconnect") ||
      msg.includes("econnreset") || msg.includes("epipe") || msg.includes("closed");
  };

  const queryExistingForComment = async (conn) => {
    const tCheck = Date.now();
    const rows = await conn.write("/ip/hotspot/user/print", [
      `?comment=${comment}`,
      "=.proplist=.id,name,comment,profile"
    ]);
    checkMs += Date.now() - tCheck;
    const list = Array.isArray(rows) ? rows : [];
    const userMap = new Map();
    for (const r of list) {
      const n = String(r.name || "").trim();
      if (!isValidCode(n)) continue;
      userMap.set(n, {
        comment: String(r.comment || "").trim(),
        profile: String(r.profile || "").trim()
      });
    }
    return userMap;
  };

  const queryUserByName = async (conn, code) => {
    const tCheck = Date.now();
    const rows = await conn.write("/ip/hotspot/user/print", [
      `?name=${code}`,
      "=.proplist=.id,name,comment,profile"
    ]);
    checkMs += Date.now() - tCheck;
    const list = Array.isArray(rows) ? rows : [];
    if (list.length === 0) return null;
    return {
      comment: String(list[0].comment || "").trim(),
      profile: String(list[0].profile || "").trim()
    };
  };

  const buildConfirmedDetails = (confirmed) => confirmed.map((c) => ({
    code: c,
    profile,
    mikrotikProfile: profile,
    promo: promoTitle,
    promoTitle,
    price: unitPrice
  }));

  const persistProgressNow = (statusHint = "", auditEvent = null) => {
    const tPersist = Date.now();
    const confirmed = normalizeCodeList([...existingCodes, ...createdCodes]);
    const persisted = mergeTicketVoucherProgress({
      ticketId: b.ticketId,
      orderId: b.orderId,
      comment,
      newCodes: confirmed,
      voucherDetails: buildConfirmedDetails(confirmed),
      requestedQty: b.requestedQty,
      promo: promoTitle,
      unitPrice,
      profile,
      statusHint,
      auditEvent,
      markApprovedWhenComplete: false
    });
    persistMs += Date.now() - tPersist;
    return persisted;
  };

  // Lock ticket in PROCESSING immediately before writing to MikroTik (never fire-and-forget).
  if (b.ticketId || b.orderId) {
    const tPersist = Date.now();
    mergeTicketVoucherProgress({
      ticketId: b.ticketId,
      orderId: b.orderId,
      comment,
      newCodes: [],
      requestedQty: b.requestedQty,
      promo: promoTitle,
      unitPrice,
      profile,
      auditEvent: {
        type: "BATCH_STARTED",
        comment,
        profile,
        requested: codes.length
      },
      markApprovedWhenComplete: false
    });
    persistMs += Date.now() - tPersist;
  }

  let unresolvedCount = 0;

  await withRouterLock(cfg.host, cfg.port, async () => {
    let conn = null;
    let existingForComment = new Map();
    const maxAttempts = 3; // 1 initial + up to 2 retries on broken socket (single retry layer)

    try {
      for (let chunkIdx = 0; chunkIdx < subChunks.length; chunkIdx++) {
        let pending = [...subChunks[chunkIdx]];

        for (let attempt = 0; attempt < maxAttempts && pending.length > 0; attempt++) {
          if (attempt > 0) {
            retriesUsed++;
            await sleepMs(1000 * attempt);
          }
          try {
            if (!conn) {
              const tConn = Date.now();
              conn = await connRouter({
                host: cfg.host,
                port: cfg.port,
                user: cfg.user,
                password: cfg.password,
                timeout: timeoutSec
              });
              connectMs += Date.now() - tConn;
              existingForComment = await queryExistingForComment(conn);
              totalForComment = existingForComment.size;
            }

            const tAddStart = Date.now();
            const nextPending = [];
            let socketBroken = false;

            for (let i = 0; i < pending.length; i++) {
              const code = pending[i];
              const existingMeta = existingForComment.get(code);
              if (existingMeta) {
                if (profilesMatch(profile, existingMeta.profile)) {
                  if (!existingCodes.includes(code) && !createdCodes.includes(code)) {
                    existingCodes.push(code);
                  }
                } else {
                  if (!mismatchedCodes.includes(code)) mismatchedCodes.push(code);
                }
                continue;
              }
              if (socketBroken) {
                nextPending.push(code);
                continue;
              }
              const params = [
                `=server=${cfg.server}`,
                `=name=${code}`,
                `=password=${code}`,
                `=comment=${comment}`
              ];
              if (profile) params.push(`=profile=${profile}`);
              if (fallbackLimit) params.push(`=limit-uptime=${fallbackLimit}`);
              try {
                await conn.write("/ip/hotspot/user/add", params);
                createdCodes.push(code);
                existingForComment.set(code, { comment, profile });
                totalForComment = existingForComment.size;
                if (i < pending.length - 1) {
                  await sleepMs(PER_ADD_MICRO_DELAY_MS);
                }
              } catch (addErr) {
                const addMsg = String((addErr && addErr.message) || addErr || "").toLowerCase();
                if (addMsg.includes("already have user") || addMsg.includes("already exists")) {
                  let ownerMeta = null;
                  try {
                    ownerMeta = await queryUserByName(conn, code);
                  } catch (lookupErr) {
                    if (isTransient(lookupErr)) {
                      lastError = lookupErr;
                      nextPending.push(code);
                      socketBroken = true;
                      continue;
                    }
                  }
                  if (ownerMeta && ownerMeta.comment.toLowerCase() === comment.toLowerCase()) {
                    if (profilesMatch(profile, ownerMeta.profile)) {
                      if (!existingCodes.includes(code) && !createdCodes.includes(code)) existingCodes.push(code);
                      existingForComment.set(code, ownerMeta);
                      totalForComment = existingForComment.size;
                    } else {
                      if (!mismatchedCodes.includes(code)) mismatchedCodes.push(code);
                    }
                  } else {
                    if (!collidedCodes.includes(code)) collidedCodes.push(code);
                  }
                } else if (isTransient(addErr)) {
                  lastError = addErr;
                  nextPending.push(code);
                  socketBroken = true;
                } else {
                  lastError = addErr;
                  if (!failedCodes.includes(code)) failedCodes.push(code);
                }
              }
            }
            addLoopMs += Date.now() - tAddStart;

            pending = nextPending;
            if (socketBroken) {
              await closeQuietly(conn);
              conn = null;
            }
          } catch (connErr) {
            await closeQuietly(conn);
            conn = null;
            lastError = connErr;
            if (!isTransient(connErr)) break;
          }
        }

        if (pending.length > 0) {
          unresolvedCount += pending.length;
          for (const code of pending) {
            if (!failedCodes.includes(code) && !collidedCodes.includes(code) && !mismatchedCodes.includes(code)) {
              failedCodes.push(code);
            }
          }
        }

        // Persist confirmed progress after every 25-pc sub-chunk.
        if (chunkIdx < subChunks.length - 1) {
          persistProgressNow(pending.length > 0 ? "PARTIAL" : "PROCESSING");
          await sleepMs(BETWEEN_CHUNK_DELAY_MS);
        }
      }

      // Pre-finalize verification: confirm actual /ip/hotspot/user profile on the target router for this batch.
      if (conn && (createdCodes.length > 0 || existingCodes.length > 0)) {
        try {
          const verifiedMap = await queryExistingForComment(conn);
          totalForComment = verifiedMap.size;
          const keepValid = (list) => list.filter((code) => {
            const meta = verifiedMap.get(code);
            if (!meta || !profilesMatch(profile, meta.profile)) {
              if (!mismatchedCodes.includes(code)) mismatchedCodes.push(code);
              return false;
            }
            return true;
          });
          createdCodes = keepValid(createdCodes);
          existingCodes = keepValid(existingCodes);
        } catch (verifyErr) {
          lastError = verifyErr;
          if (isTransient(verifyErr)) {
            // Do not blindly mark unverified codes as approved if verification socket dropped.
            await closeQuietly(conn);
            conn = null;
          }
        }
      }
    } finally {
      await closeQuietly(conn);
    }
  });

  const hasIssues = failedCodes.length > 0 || collidedCodes.length > 0 || mismatchedCodes.length > 0;
  const statusHint = unresolvedCount > 0 || failedCodes.length > 0 ? "PARTIAL" : "PROCESSING";
  const auditEvent = hasIssues
    ? {
        type: "BATCH_PARTIAL_OR_GUARDED",
        comment,
        profile,
        created: createdCodes.length,
        existing: existingCodes.length,
        collided: collidedCodes.length,
        mismatched: mismatchedCodes.length,
        failed: failedCodes.length,
        error: lastError ? String(lastError.message || lastError).slice(0, 160) : ""
      }
    : {
        type: "BATCH_CONFIRMED",
        comment,
        profile,
        created: createdCodes.length,
        existing: existingCodes.length
      };

  const persisted = persistProgressNow(statusHint, auditEvent);
  const totalMs = Date.now() - startedAt;

  console.log("BATCH_TIMING", JSON.stringify({
    ticketId: b.ticketId || "",
    orderId: b.orderId || 0,
    comment,
    profile,
    requested: codes.length,
    created: createdCodes.length,
    existing: existingCodes.length,
    collided: collidedCodes.length,
    mismatched: mismatchedCodes.length,
    failed: failedCodes.length,
    retriesUsed,
    connectMs,
    checkMs,
    addLoopMs,
    persistMs,
    totalMs
  }));

  if (failedCodes.length > 0 && unresolvedCount > 0) {
    return res.status(502).json({
      ok: false,
      error: (lastError && lastError.message) || "Router batch error",
      createdCodes,
      existingCodes,
      collidedCodes,
      mismatchedCodes,
      failedCodes,
      totalForComment,
      persistedToTicket: persisted.persisted,
      status: persisted.status,
      timings: { connectMs, checkMs, addLoopMs, persistMs, totalMs, retriesUsed }
    });
  }

  return res.json({
    ok: !hasIssues,
    createdCodes,
    existingCodes,
    collidedCodes,
    mismatchedCodes,
    failedCodes,
    totalForComment,
    persistedToTicket: persisted.persisted,
    status: persisted.status,
    timings: { connectMs, checkMs, addLoopMs, persistMs, totalMs, retriesUsed }
  });
});

app.post("/api/tickets/:id/progress", (req, res) => {
  const startedAt = Date.now();
  const b = req.body || {};
  // Prefer delta-only arrays (deltaCodes / newCodes); fall back to vouchers / generatedCodes / codes.
  const incomingCodes = (b.deltaCodes !== undefined || b.newCodes !== undefined)
    ? (b.deltaCodes ?? b.newCodes)
    : (b.vouchers || b.generatedCodes || b.codes);
  const incomingDetails = (b.deltaVoucherDetails !== undefined)
    ? b.deltaVoucherDetails
    : b.voucherDetails;
  const statusHint = String(b.status || "").toUpperCase();
  const persisted = mergeTicketVoucherProgress({
    ticketId: req.params.id,
    orderId: b.orderId,
    comment: b.mikrotikComment || b.comment,
    newCodes: incomingCodes,
    requestedQty: b.qty || b.quantity || b.requestedQty,
    promo: b.promoTitle || b.promoName || b.promo,
    unitPrice: b.unitPrice,
    profile: b.mikrotikProfile || b.profile,
    batchItemsJson: b.batchItemsJson,
    voucherDetails: incomingDetails,
    statusHint: (statusHint === "PARTIAL" || statusHint === "FAILED") ? statusHint : "",
    markApprovedWhenComplete: false
  });
  const persistMs = Date.now() - startedAt;
  if (!persisted.persisted) {
    return res.status(404).json({ ok: false, error: "Ticket not found or tickets.json unavailable" });
  }
  console.log("PROGRESS_TIMING", JSON.stringify({
    ticketId: req.params.id,
    orderId: b.orderId || 0,
    deltaCount: normalizeCodeList(incomingCodes).length,
    generatedCount: persisted.ticket.generatedCount || 0,
    remainingQty: persisted.ticket.remainingQty || 0,
    emptyCodes: (persisted.ticket.voucherDetails || []).filter((d) => !d || !isValidCode(d.code)).length,
    status: persisted.status,
    persistMs
  }));
  return res.json({
    ok: true,
    status: persisted.status,
    generatedCount: persisted.ticket.generatedCount || 0,
    remainingQty: persisted.ticket.remainingQty || 0,
    ticket: persisted.ticket
  });
});

app.get("/api/barangays", (req, res) => {
  res.json({ ok: true, barangays: loadBarangays() });
});
app.post("/api/barangays", (req, res) => {
  const b = req.body || {};
  const name = String(b.name || "").trim();
  if (!name) return res.status(400).json({ ok: false, error: "Missing barangay name" });
  const list = loadBarangays();
  const record = {
    id: String(b.id || name.toLowerCase()),
    name,
    remoteHostPort: String(b.remoteHostPort || ""),
    apiMode: String(b.apiMode || "api"),
    apiUsername: String(b.apiUsername || ""),
    apiPassword: String(b.apiPassword || ""),
    hotspotServer: String(b.hotspotServer || "Vendo-Hotspot"),
    hotspotHeaderName: String(b.hotspotHeaderName || "R_WIFI"),
    voucherCodeLength: Number(b.voucherCodeLength || 6),
    updatedAt: new Date().toISOString()
  };
  const idx = list.findIndex(x =>
    String(x.id).toLowerCase() === record.id.toLowerCase() ||
    String(x.name).toLowerCase() === name.toLowerCase()
  );
  if (idx >= 0) list[idx] = { ...list[idx], ...record };
  else list.push(record);
  saveBarangays(list);
  res.json({ ok: true, barangay: record });
});

app.listen(3001,'0.0.0.0',()=>console.log('MikroTik Relay running on port 3001'));
