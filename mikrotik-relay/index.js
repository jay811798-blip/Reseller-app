const fs = require("fs");
const path = require("path");
const express=require('express'),cors=require('cors'),{RouterOSAPI}=require('node-routeros');
const app=express();app.use(cors());app.use(express.json());
app.get('/health',(req,res)=>res.json({ok:true,service:'mikrotik-relay'}));
async function connRouter({host,port=8728,user,password}){const c=new RouterOSAPI({host,user,password,port:Number(port),timeout:8000});await c.connect();return c;}
app.post('/test-connection',async(req,res)=>{const{host,port,username,user,password}=req.body||{};const u=username||user;if(!host||!u)return res.status(400).json({ok:false,error:'Missing host/user'});let c;try{c=await connRouter({host,port,user:u,password});const id=await c.write('/system/identity/print');await c.close();res.json({ok:true,identity:id[0]?.name||'Connected'});}catch(e){if(c)try{await c.close();}catch(_){}res.status(502).json({ok:false,error:e.message||'Failed'});}});
app.post('/generate-voucher',async(req,res)=>{const{host,port,username,user,password,server='all',profile,code,voucherPassword,comment='app-voucher'}=req.body||{};const u=username||user;if(!host||!u||!code)return res.status(400).json({ok:false,error:'Missing fields'});let c;try{c=await connRouter({host,port,user:u,password});const p=[`=server=${server}`,`=name=${code}`,`=password=${voucherPassword||code}`,`=comment=${comment}`];if(profile)p.push(`=profile=${profile}`);await c.write('/ip/hotspot/user/add',p);await c.close();res.json({ok:true,code});}catch(e){if(c)try{await c.close();}catch(_){}res.status(502).json({ok:false,error:e.message||'Failed'});}});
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
    console.log("VOUCHER_KEYS", JSON.stringify({ keys: Object.keys(b), body: b }));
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
    let c;
    try {
      c = await connRouter({ host, port, user, password });
      const params = ["=server=" + server, "=name=" + code, "=password=" + voucherPassword, "=comment=" + comment];
      if (profile) params.push("=profile=" + profile);
      const fallbackLimit = (() => {
      if (limitUptime) return limitUptime;
      const mProf = String(profile || "").match(/(\d+)\s*([wdhms])\b/i);
      if (mProf) return mProf[1] + mProf[2].toLowerCase();
      const mCom = String(comment || "").match(/\b(\d+[wdhms])\b/i);
      if (mCom) return mCom[1].toLowerCase();
      return "";
    })();
    if (fallbackLimit) params.push("=limit-uptime=" + fallbackLimit);
    console.log("ROS_ADD_USER", JSON.stringify({ code, profile, limitUptime, fallbackLimit, params }));
      await c.write("/ip/hotspot/user/add", params);
      await c.close();
      return res.json({ ok: true, code });
    } catch (e) {
      if (c) try { await c.close(); } catch (_) {}
      return res.status(502).json({ ok: false, error: e.message || "Router failed" });
    }
  } catch (err) {
    console.error("VOUCHER_FATAL", err);
    return res.status(500).json({ ok: false, error: err.message || "Server error" });
  }
});

app.post("/api/hotspot/users", async (req, res) => {
  try {
    const b = req.body || {};
    let brList = [];
    try { brList = JSON.parse(fs.readFileSync(BARANGAYS_FILE, "utf8")); } catch (_) {}
    const br = Array.isArray(brList)
      ? (brList.find(x => [x.id, x.code, x.name, x.slug, x.host, x.routerHost].filter(Boolean).includes(b.barangayId || b.barangay || b.routerId || b.host || b.routerHost)) || {})
      : {};
    const rawHp = String(b.routerHostPort || b.hostPort || br.remoteHostPort || "");
    const [hpHost, hpPort] = rawHp.includes(":") ? rawHp.split(":") : [rawHp, ""];
    const host = b.host || b.routerHost || b.routerIp || b.ip || hpHost || br.host || br.routerHost || br.ip || br.routerIp || "";
    const port = Number(b.port || b.routerPort || hpPort || br.port || br.routerPort || 8728);
    const user = b.username || b.user || b.apiUser || br.apiUsername || br.username || br.user || br.apiUser || "";
    const password = b.password || b.apiPassword || br.apiPassword || br.password || "";
    if (!host || !user) {
      return res.status(400).json({ ok: false, error: "Missing host/user" });
    }
    let c;
    try {
      c = await connRouter({ host, port, user, password });
      const rows = await c.write("/ip/hotspot/user/print");
      await c.close();
      const users = (Array.isArray(rows) ? rows : []).map(u => ({
        name: u.name || "",
        uptime: u.uptime || "0s",
        limitUptime: u["limit-uptime"] || "",
        profile: u.profile || "",
        comment: u.comment || "",
        disabled: u.disabled === "true" || u.disabled === true
      }));
      return res.json({ ok: true, users });
    } catch (e) {
      if (c) try { await c.close(); } catch (_) {}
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
  fs.writeFileSync(tmpFile, JSON.stringify(payload, null, 2));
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
  const alreadyFinal = ["APPROVED", "COMPLETED", "PAID", "REJECTED"].includes(String(ticket.status || "").toUpperCase());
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

// Idempotent batch generation endpoint (chunks of up to 25, single RouterOS connection per chunk, atomic tickets.json persistence)
app.post("/api/generate-vouchers-batch", async (req, res) => {
  const b = req.body || {};
  const cfg = resolveRouterConfig(b);
  const profile = String(b.profile || b.profileName || "").trim();
  const comment = String(b.comment || b.mikrotikComment || "app-voucher").trim();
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
  const chunkLimit = 25;
  const subChunks = [];
  for (let i = 0; i < codes.length; i += chunkLimit) {
    subChunks.push(codes.slice(i, i + chunkLimit));
  }

  const createdCodes = [];
  const existingCodes = [];
  const failedCodes = [];
  let totalForComment = null;

  const isTransient = (err) => {
    const msg = String((err && err.message) || err || "").toLowerCase();
    return msg.includes("timeout") || msg.includes("timed out") || msg.includes("disconnect") ||
      msg.includes("econnreset") || msg.includes("epipe") || msg.includes("closed");
  };

  for (let chunkIdx = 0; chunkIdx < subChunks.length; chunkIdx++) {
    const chunk = subChunks[chunkIdx];
    let pending = [...chunk];
    let lastError = null;

    for (let attempt = 0; attempt <= 2 && pending.length > 0; attempt++) {
      let c;
      try {
        c = await connRouter(cfg);
        const rows = await c.write("/ip/hotspot/user/print");
        const allUsers = Array.isArray(rows) ? rows : [];
        const existingNames = new Set(allUsers.map(u => String(u.name || "").trim()).filter(Boolean));
        totalForComment = allUsers.filter(u => String(u.comment || "").trim() === comment).length;

        const nextPending = [];
        for (const code of pending) {
          if (existingNames.has(code)) {
            if (!existingCodes.includes(code) && !createdCodes.includes(code)) {
              existingCodes.push(code);
            }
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
            await c.write("/ip/hotspot/user/add", params);
            createdCodes.push(code);
            existingNames.add(code);
            totalForComment = (totalForComment || 0) + 1;
          } catch (addErr) {
            const addMsg = String((addErr && addErr.message) || addErr || "").toLowerCase();
            if (addMsg.includes("already have user") || addMsg.includes("already exists")) {
              if (!existingCodes.includes(code) && !createdCodes.includes(code)) existingCodes.push(code);
            } else if (isTransient(addErr)) {
              lastError = addErr;
              nextPending.push(code);
            } else {
              lastError = addErr;
              failedCodes.push(code);
            }
          }
        }
        try { await c.close(); } catch (_) {}
        pending = nextPending;
        if (pending.length > 0 && attempt < 2) {
          await sleepMs(1000 * (attempt + 1));
        }
      } catch (connErr) {
        if (c) try { await c.close(); } catch (_) {}
        lastError = connErr;
        if (attempt < 2 && isTransient(connErr)) {
          await sleepMs(1000 * (attempt + 1));
          continue;
        }
        break;
      }
    }

    if (pending.length > 0) {
      for (const code of pending) {
        if (!failedCodes.includes(code)) failedCodes.push(code);
      }
      const persisted = mergeTicketVoucherProgress({
        ticketId: b.ticketId,
        orderId: b.orderId,
        comment,
        newCodes: [...existingCodes, ...createdCodes],
        requestedQty: b.requestedQty,
        promo: b.promo,
        unitPrice: b.unitPrice,
        profile,
        markApprovedWhenComplete: false
      });
      return res.status(502).json({
        ok: false,
        error: (lastError && lastError.message) || "Router batch error",
        createdCodes,
        existingCodes,
        failedCodes,
        totalForComment,
        persistedToTicket: persisted.persisted,
        status: persisted.status
      });
    }

    if (chunkIdx < subChunks.length - 1) {
      await sleepMs(1200);
    }
  }

  const persisted = mergeTicketVoucherProgress({
    ticketId: b.ticketId,
    orderId: b.orderId,
    comment,
    newCodes: [...existingCodes, ...createdCodes],
    requestedQty: b.requestedQty,
    promo: b.promo,
    unitPrice: b.unitPrice,
    profile,
    markApprovedWhenComplete: false
  });

  return res.json({
    ok: failedCodes.length === 0,
    createdCodes,
    existingCodes,
    failedCodes,
    totalForComment,
    persistedToTicket: persisted.persisted,
    status: persisted.status
  });
});

app.post("/api/tickets/:id/progress", (req, res) => {
  const b = req.body || {};
  const persisted = mergeTicketVoucherProgress({
    ticketId: req.params.id,
    orderId: b.orderId,
    comment: b.mikrotikComment || b.comment,
    newCodes: b.vouchers || b.generatedCodes || b.codes,
    requestedQty: b.qty || b.quantity || b.requestedQty,
    promo: b.promoName || b.promoTitle || b.promo,
    unitPrice: b.unitPrice,
    profile: b.profile || b.mikrotikProfile,
    batchItemsJson: b.batchItemsJson,
    voucherDetails: b.voucherDetails,
    markApprovedWhenComplete: false
  });
  if (!persisted.persisted) {
    return res.status(404).json({ ok: false, error: "Ticket not found or tickets.json unavailable" });
  }
  return res.json({ ok: true, status: persisted.status, ticket: persisted.ticket });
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
