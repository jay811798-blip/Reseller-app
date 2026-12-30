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

const normalizeCodeList = (input) => {
  const arr = Array.isArray(input)
    ? input
    : (typeof input === "string" ? input.split(/[\r\n,]+/) : []);
  const seen = new Set();
  const out = [];
  for (const item of arr) {
    const code = String((item && typeof item === "object") ? (item.code || item.name || "") : (item || "")).trim();
    if (!code || seen.has(code)) continue;
    seen.add(code);
    out.push(code);
  }
  return out;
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
  markApprovedWhenComplete = false
}) => {
  const state = loadTicketsSafe();
  if (!state) return { persisted: false, status: "" };
  const targetId = String(ticketId || "").trim();
  const targetOrderId = orderId ? String(orderId).trim() : "";
  const targetComment = String(comment || "").trim();

  const idx = state.list.findIndex((t) => {
    const idStr = String(t.id ?? t._id ?? t.remoteId ?? "").trim();
    if (targetId && idStr === targetId) return true;
    if (targetOrderId && idStr === targetOrderId) return true;
    if (targetComment && String(t.mikrotikComment || t.comment || "").trim() === targetComment) return true;
    return false;
  });
  if (idx < 0) return { persisted: false, status: "" };

  const ticket = { ...state.list[idx] };
  const existingCodes = normalizeCodeList(ticket.vouchers || ticket.generatedCodes || ticket.codes);
  const incomingCodes = normalizeCodeList(newCodes);
  const mergedCodes = normalizeCodeList([...existingCodes, ...incomingCodes]);

  const existingDetails = Array.isArray(ticket.voucherDetails) ? ticket.voucherDetails : [];
  const detailsByCode = new Map();
  for (const d of existingDetails) {
    if (d && typeof d === "object") {
      const c = String(d.code || d.name || "").trim();
      if (c) detailsByCode.set(c, d);
    }
  }
  if (Array.isArray(voucherDetails)) {
    for (const d of voucherDetails) {
      if (d && typeof d === "object") {
        const c = String(d.code || d.name || "").trim();
        if (c) {
          const prev = detailsByCode.get(c) || {};
          detailsByCode.set(c, {
            ...prev,
            code: c,
            price: Number(d.price ?? d.unitPrice ?? prev.price ?? unitPrice ?? 0) || 0,
            promo: String(d.promo || d.promoName || d.promoTitle || prev.promo || promo || "").trim(),
            profile: String(d.profile || d.mikrotikProfile || prev.profile || profile || "").trim(),
            used: prev.used === true,
            sold: prev.sold === true,
            status: prev.status || "unsold"
          });
        }
      }
    }
  }
  for (const c of mergedCodes) {
    if (!detailsByCode.has(c)) {
      detailsByCode.set(c, {
        code: c,
        price: Number(unitPrice ?? ticket.unitPrice ?? 0) || 0,
        promo: String(promo || ticket.promoName || ticket.promoTitle || "").trim(),
        profile: String(profile || ticket.mikrotikProfile || ticket.profile || "").trim(),
        used: false,
        sold: false,
        status: "unsold"
      });
    }
  }

  const reqQty = Math.max(
    Number(requestedQty || 0) || 0,
    Number(ticket.qty || ticket.quantity || 0) || 0,
    mergedCodes.length
  );
  const remainingQty = Math.max(0, reqQty - mergedCodes.length);
  const currentStatusUpper = String(ticket.status || "").toUpperCase();
  const alreadyFinal = ["APPROVED", "COMPLETED", "PAID", "REJECTED"].includes(currentStatusUpper);
  // Never downgrade APPROVED/final or revert PROCESSING back to PENDING on progress/timeout updates.
  const nextStatus = alreadyFinal
    ? ticket.status
    : (markApprovedWhenComplete && reqQty > 0 && mergedCodes.length >= reqQty ? "APPROVED" : "PROCESSING");

  ticket.vouchers = mergedCodes;
  ticket.generatedCodes = mergedCodes.join("\n");
  ticket.voucherDetails = Array.from(detailsByCode.values());
  ticket.generatedCount = mergedCodes.length;
  ticket.remainingQty = remainingQty;
  if (targetComment) ticket.mikrotikComment = targetComment;
  if (typeof batchItemsJson === "string" && batchItemsJson.trim()) {
    ticket.batchItemsJson = batchItemsJson;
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
// - Filtered ?comment=<comment> / ?name=<code> queries with =.proplist=.id,name,comment (NEVER dumps all 3,000+ users)
// - Single persistent RouterOSAPI connection per batch guarded by a per-router mutex
// - Single retry layer (relay only) with reconnect only on broken socket
// - Compact atomic tickets.json persistence & per-step timing logs (no passwords/bodies logged)
app.post("/api/generate-vouchers-batch", async (req, res) => {
  const startedAt = Date.now();
  const b = req.body || {};
  const cfg = resolveRouterConfig(b);
  const profile = String(b.profile || b.profileName || "").trim();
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

  const createdCodes = [];
  const existingCodes = [];
  const collidedCodes = [];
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
      "=.proplist=.id,name,comment"
    ]);
    checkMs += Date.now() - tCheck;
    const list = Array.isArray(rows) ? rows : [];
    const nameSet = new Set();
    for (const r of list) {
      const n = String(r.name || "").trim();
      if (n) nameSet.add(n);
    }
    return nameSet;
  };

  const queryOwnerCommentByName = async (conn, code) => {
    const tCheck = Date.now();
    const rows = await conn.write("/ip/hotspot/user/print", [
      `?name=${code}`,
      "=.proplist=.id,name,comment"
    ]);
    checkMs += Date.now() - tCheck;
    const list = Array.isArray(rows) ? rows : [];
    if (list.length === 0) return null;
    return String(list[0].comment || "").trim();
  };

  const persistProgressNow = () => {
    const tPersist = Date.now();
    const confirmed = normalizeCodeList([...existingCodes, ...createdCodes]);
    const persisted = mergeTicketVoucherProgress({
      ticketId: b.ticketId,
      orderId: b.orderId,
      comment,
      newCodes: confirmed,
      requestedQty: b.requestedQty,
      promo: b.promo,
      unitPrice: b.unitPrice,
      profile,
      markApprovedWhenComplete: false
    });
    persistMs += Date.now() - tPersist;
    return persisted;
  };

  // Mark order PROCESSING and attach comment immediately before writing to MikroTik.
  if (b.ticketId || b.orderId) {
    const tPersist = Date.now();
    mergeTicketVoucherProgress({
      ticketId: b.ticketId,
      orderId: b.orderId,
      comment,
      newCodes: [],
      requestedQty: b.requestedQty,
      promo: b.promo,
      unitPrice: b.unitPrice,
      profile,
      markApprovedWhenComplete: false
    });
    persistMs += Date.now() - tPersist;
  }

  let pending = [...codes];

  await withRouterLock(cfg.host, cfg.port, async () => {
    let conn = null;
    let existingForComment = new Set();
    const maxAttempts = 3; // 1 initial + up to 2 retries on broken socket (single retry layer)

    try {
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
            if (existingForComment.has(code)) {
              if (!existingCodes.includes(code) && !createdCodes.includes(code)) {
                existingCodes.push(code);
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
              existingForComment.add(code);
              totalForComment = existingForComment.size;
            } catch (addErr) {
              const addMsg = String((addErr && addErr.message) || addErr || "").toLowerCase();
              if (addMsg.includes("already have user") || addMsg.includes("already exists")) {
                let ownerComment = null;
                try {
                  ownerComment = await queryOwnerCommentByName(conn, code);
                } catch (lookupErr) {
                  if (isTransient(lookupErr)) {
                    lastError = lookupErr;
                    nextPending.push(code);
                    socketBroken = true;
                    continue;
                  }
                }
                if (ownerComment !== null && ownerComment.toLowerCase() === comment.toLowerCase()) {
                  if (!existingCodes.includes(code) && !createdCodes.includes(code)) existingCodes.push(code);
                  existingForComment.add(code);
                  totalForComment = existingForComment.size;
                } else {
                  collidedCodes.push(code);
                }
              } else if (isTransient(addErr)) {
                lastError = addErr;
                nextPending.push(code);
                socketBroken = true;
              } else {
                lastError = addErr;
                failedCodes.push(code);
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
    } finally {
      await closeQuietly(conn);
    }
  });

  if (pending.length > 0) {
    for (const code of pending) {
      if (!failedCodes.includes(code) && !collidedCodes.includes(code)) failedCodes.push(code);
    }
  }

  const persisted = persistProgressNow();
  const totalMs = Date.now() - startedAt;

  console.log("BATCH_TIMING", JSON.stringify({
    ticketId: b.ticketId || "",
    orderId: b.orderId || 0,
    comment,
    requested: codes.length,
    created: createdCodes.length,
    existing: existingCodes.length,
    collided: collidedCodes.length,
    failed: failedCodes.length,
    retriesUsed,
    connectMs,
    checkMs,
    addLoopMs,
    persistMs,
    totalMs
  }));

  if (failedCodes.length > 0 && pending.length > 0) {
    return res.status(502).json({
      ok: false,
      error: (lastError && lastError.message) || "Router batch error",
      createdCodes,
      existingCodes,
      collidedCodes,
      failedCodes,
      totalForComment,
      persistedToTicket: persisted.persisted,
      status: persisted.status,
      timings: { connectMs, checkMs, addLoopMs, persistMs, totalMs, retriesUsed }
    });
  }

  return res.json({
    ok: failedCodes.length === 0,
    createdCodes,
    existingCodes,
    collidedCodes,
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
  const persisted = mergeTicketVoucherProgress({
    ticketId: req.params.id,
    orderId: b.orderId,
    comment: b.mikrotikComment || b.comment,
    newCodes: incomingCodes,
    requestedQty: b.qty || b.quantity || b.requestedQty,
    promo: b.promoName || b.promoTitle || b.promo,
    unitPrice: b.unitPrice,
    profile: b.profile || b.mikrotikProfile,
    batchItemsJson: b.batchItemsJson,
    voucherDetails: incomingDetails,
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
