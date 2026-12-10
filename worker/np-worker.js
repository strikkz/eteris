// BANGA "now playing" helper for the web version (Cloudflare Worker).
// Browsers may not read the song from radio streams or from some station websites (CORS),
// so this small worker reads it on the server side and gives it to the site.
//   /?url=<stream address>   -> {"title": "Artist - Title"}   (ICY "StreamTitle" from the stream)
//   /?src=powerhit|powergold|jazz -> {"title": "..."}        (station websites)
import { connect } from "cloudflare:sockets";

const ALLOWED = ["https://strikkz.github.io", "http://localhost", "http://127.0.0.1"];
const SOURCES = {
  powerhit: ["https://powerhitradio.tv3.lt/Pwr/lastSong/", j => j.artistName && j.songTitle ? `${j.artistName} - ${j.songTitle}` : (j.song || "")],
  powergold: ["https://powerhitradio.tv3.lt/Pwr/lastSong/?gold=1", j => j.artistName && j.songTitle ? `${j.artistName} - ${j.songTitle}` : (j.song || "")],
  jazz: ["https://jazzfm.lt/wp-admin/admin-ajax.php?action=get_laidos", j => (j.current && j.current.title) || ""],
};

export default {
  async fetch(req, env, ctx) {
    const origin = req.headers.get("Origin") || "";
    const cors = {
      "Access-Control-Allow-Origin": ALLOWED.some(a => origin.startsWith(a)) ? origin : ALLOWED[0],
      "Access-Control-Allow-Methods": "GET",
      "Vary": "Origin",
    };
    if (req.method === "OPTIONS") return new Response(null, { headers: cors });
    const q = new URL(req.url).searchParams;
    const key = new Request("https://np.cache/" + (q.get("src") || "") + "|" + (q.get("url") || ""));
    const cache = caches.default;
    let res = await cache.match(key);
    if (!res) {
      let title = null;
      try {
        if (q.get("src") && SOURCES[q.get("src")]) title = await site(q.get("src"));
        else if (q.get("url")) title = await withTimeout(icy(q.get("url")), 9000);
      } catch (e) { title = null; }
      res = new Response(JSON.stringify({ title }), {
        headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "max-age=15" },
      });
      ctx.waitUntil(cache.put(key, res.clone()));
    }
    const out = new Response(res.body, res);
    for (const [k, v] of Object.entries(cors)) out.headers.set(k, v);
    return out;
  },
};

function withTimeout(p, ms) {
  return Promise.race([p, new Promise(r => setTimeout(() => r(null), ms))]);
}

async function site(name) {
  const [url, pick] = SOURCES[name];
  const r = await fetch(url, { headers: { "User-Agent": "Mozilla/5.0 BANGA", "X-Requested-With": "XMLHttpRequest" } });
  if (!r.ok) return null;
  const t = pick(await r.json());
  return t.replace(/&#(\d+);/g, (_, n) => String.fromCharCode(+n)).replace(/&amp;/g, "&").trim();
}

/** Reads the first song title from an Icecast/Shoutcast stream over a raw connection (any port, "ICY 200 OK" too). */
async function icy(address, hops = 0) {
  const u = new URL(address);
  if (!/^https?:$/.test(u.protocol) || hops > 3) return null;
  const tls = u.protocol === "https:";
  const sock = connect({ hostname: u.hostname, port: +(u.port || (tls ? 443 : 80)) }, { secureTransport: tls ? "on" : "off", allowHalfOpen: false });
  try {
    const w = sock.writable.getWriter();
    await w.write(new TextEncoder().encode(
      `GET ${u.pathname}${u.search} HTTP/1.0\r\nHost: ${u.host}\r\nUser-Agent: Mozilla/5.0 BANGA\r\nIcy-MetaData: 1\r\nAccept: */*\r\nConnection: close\r\n\r\n`));
    const rd = sock.readable.getReader();
    let buf = new Uint8Array(0);
    const more = async () => {
      const { value, done } = await rd.read();
      if (done) throw new Error("eof");
      const n = new Uint8Array(buf.length + value.length); n.set(buf); n.set(value, buf.length); buf = n;
    };
    // headers
    let end;
    while ((end = find(buf, [13, 10, 13, 10])) < 0) { await more(); if (buf.length > 16384) return null; }
    const head = new TextDecoder("latin1").decode(buf.slice(0, end));
    buf = buf.slice(end + 4);
    const status = +(head.split(" ")[1] || 0);
    const hv = name => { const m = new RegExp("^" + name + ":\\s*(.*)$", "im").exec(head); return m ? m[1].trim() : ""; };
    if (status >= 300 && status < 400 && hv("location")) return icy(new URL(hv("location"), address).href, hops + 1);
    const mi = parseInt(hv("icy-metaint"), 10);
    if (status !== 200 || !mi) return null;
    while (buf.length < mi + 1) await more();
    const len = buf[mi] * 16;
    if (len === 0) return "";
    while (buf.length < mi + 1 + len) await more();
    const meta = buf.slice(mi + 1, mi + 1 + len);
    let txt;
    try { txt = new TextDecoder("utf-8", { fatal: true, ignoreBOM: false }).decode(meta); } catch { txt = new TextDecoder("windows-1257").decode(meta); }
    const m = /StreamTitle='([\s\S]*?)';/.exec(txt);
    return m ? m[1] : "";
  } finally {
    try { sock.close(); } catch {}
  }
}

function find(a, pat) {
  outer: for (let i = 0; i + pat.length <= a.length; i++) {
    for (let j = 0; j < pat.length; j++) if (a[i + j] !== pat[j]) continue outer;
    return i;
  }
  return -1;
}
