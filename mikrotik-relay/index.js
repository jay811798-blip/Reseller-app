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
