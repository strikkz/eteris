# Now-playing probe: for every Lithuanian station, where can the current song be found?
import json, re, os, sys, socket, urllib.request, ssl, concurrent.futures as cf
UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Safari/537.36"
OUT = "tools/np"; os.makedirs(OUT + "/home", exist_ok=True)
ctx = ssl.create_default_context(); ctx.check_hostname = False; ctx.verify_mode = ssl.CERT_NONE
def req(url, headers=None, timeout=12):
    h = {"User-Agent": UA}; h.update(headers or {})
    return urllib.request.urlopen(urllib.request.Request(url, headers=h), timeout=timeout, context=ctx)
def norm(s): return re.sub(r"[^a-z0-9]", "", s.lower().translate(str.maketrans("ąčęėįšųūž", "aceeisuuz")))
import time
def rd(r, n, limit=20):
    t0 = time.time(); out = b""
    while len(out) < n and time.time() - t0 < limit:
        c = r.read(min(16384, n - len(out)))
        if not c: break
        out += c
    return out
def get(url, n=400000, headers=None):
    try:
        r = req(url, headers); return r.status, dict(r.headers), rd(r, n)
    except Exception as e: return None, {}, str(e).encode()
raw = None
for s in ["de1", "de2", "fi1", "at1", "nl1"]:
    st, _, b = get(f"https://{s}.api.radio-browser.info/json/stations/bycountrycodeexact/LT?hidebroken=true&order=clickcount&reverse=true&limit=400", 5_000_000)
    if st == 200: raw = json.loads(b); break
M1 = re.compile(r"m-1\.fm/([^/]+)/", re.I)
groups = {}
for o in raw:
    url = (o.get("url_resolved") or o.get("url") or "").strip()
    if not url.startswith("http"): continue
    m = M1.search(url); key = norm(m.group(1)) if m else norm(o["name"])
    g = groups.setdefault(key, {"key": key, "name": o["name"], "urls": [], "home": "", "clicks": 0})
    g["clicks"] += o.get("clickcount", 0)
    if url not in g["urls"]: g["urls"].append(url)
    if not g["home"] and (o.get("homepage") or "").startswith("http"): g["home"] = o["homepage"]

def icy(url):
    try:
        r = req(url, {"Icy-MetaData": "1"}, 15)
        h = {k.lower(): v for k, v in r.headers.items()}
        info = {"ctype": h.get("content-type", ""), "cors": h.get("access-control-allow-origin", ""), "server": h.get("server", "")}
        mi = int(h.get("icy-metaint", "0") or 0)
        if "mpegurl" in info["ctype"] or url.split("?")[0].endswith(".m3u8"):
            info["hls"] = True; info["hls_id3"] = hls_id3(url, rd(r, 200000).decode("utf-8", "replace")); return info
        if not mi: info["icy"] = None; return info
        titles = []
        for _ in range(2):
            rd(r, mi); ln = r.read(1)[0] * 16
            meta = r.read(ln) if ln else b""
            try: t = meta.decode("utf-8")
            except: t = meta.decode("cp1257", "replace")
            m = re.search(r"StreamTitle='(.*?)';", t, re.S); titles.append(m.group(1) if m else ("" if ln == 0 else t[:80]))
            if titles[-1]: break
        info["icy"] = titles[-1]; return info
    except Exception as e: return {"err": str(e)[:80]}
def hls_id3(url, body):
    try:
        base = url.rsplit("/", 1)[0] + "/"
        lines = [l for l in body.splitlines() if l and not l.startswith("#")]
        if not lines: return "empty"
        u = lines[0] if lines[0].startswith("http") else base + lines[0]
        if "#EXT-X-STREAM-INF" in body:
            b2 = rd(req(u), 200000).decode("utf-8", "replace"); base = u.rsplit("/", 1)[0] + "/"
            ls = [l for l in b2.splitlines() if l and not l.startswith("#")]
            if not ls: return "empty2"
            u = ls[-1] if ls[-1].startswith("http") else base + ls[-1]
        seg = rd(req(u), 400000)
        i = seg.find(b"TIT2"); j = seg.find(b"StreamTitle")
        if i >= 0: return "TIT2:" + seg[i+11:i+90].split(b"\x00")[0].decode("utf-8", "replace")
        if j >= 0: return "ST:" + seg[j:j+90].decode("utf-8", "replace")
        return "no-id3" + (" (ID3 hdr)" if b"ID3" in seg[:300] else "")
    except Exception as e: return "err " + str(e)[:60]
def status_pages(url):
    from urllib.parse import urlparse
    p = urlparse(url); o = f"{p.scheme}://{p.netloc}"; res = {}
    st, h, b = get(o + "/status-json.xsl", 300000)
    if st == 200 and b.strip().startswith(b"{"):
        try:
            src = json.loads(b)["icestats"].get("source"); src = src if isinstance(src, list) else [src]
            res["icecast"] = [(s.get("listenurl", "").rsplit("/", 1)[-1], s.get("title") or s.get("yp_currently_playing")) for s in src if s][:6]
            res["icecast_cors"] = h.get("Access-Control-Allow-Origin", "")
        except Exception as e: res["icecast"] = "bad " + str(e)[:40]
    st, h, b = get(o + "/stats?sid=1&json=1", 100000)
    if st == 200 and b.strip().startswith(b"{"):
        try: res["shoutcast"] = json.loads(b).get("songtitle")
        except: pass
    return res
PAT = re.compile(rb"""["'(]([^"'()\s<>]*(?:now.?playing|nowplay|current.?song|currentsong|current.?track|song.?info|playlist|onair|on.?air|eteryje|grojarastis|track|meta|api)[^"'()\s<>]*)["')]""", re.I)
def home(g):
    if not g["home"]: return {}
    st, h, b = get(g["home"], 1_500_000)
    if st is None: return {"home_err": b.decode()[:60]}
    open(f"{OUT}/home/{g['key']}.html", "wb").write(b)
    hits = sorted({m.group(1).decode("utf-8", "replace")[:150] for m in PAT.finditer(b)})
    hits = [x for x in hits if not re.search(r"\.(png|jpe?g|svg|webp|gif|css|woff2?)(\?|$)|facebook|google|twitter|instagram|schema\.org|og:|wp-json/oembed", x, re.I)]
    return {"home_hits": hits[:40]}
def probe(g):
    r = {"key": g["key"], "name": g["name"], "clicks": g["clicks"], "home": g["home"], "streams": []}
    for u in g["urls"][:4]:
        i = icy(u); i["url"] = u
        if not i.get("hls"): i.update(status_pages(u))
        r["streams"].append(i)
    found = any((s.get("icy") or "").strip() or str(s.get("hls_id3", "")).startswith(("TIT2", "ST")) for s in r["streams"])
    r["found"] = found
    r.update(home(g))
    return r
ex = cf.ThreadPoolExecutor(24); fut = [ex.submit(probe, g) for g in groups.values()]
res = []
deadline = time.time() + 600
for f, g in zip(fut, groups.values()):
    try: res.append(f.result(timeout=max(1, deadline - time.time())))
    except Exception as e: res.append({"key": g["key"], "name": g["name"], "clicks": g["clicks"], "home": g["home"], "streams": [{"url": u, "err": "timeout"} for u in g["urls"]], "found": False})
res.sort(key=lambda r: -r["clicks"])
json.dump(res, open(f"{OUT}/np_probe.json", "w"), ensure_ascii=False, indent=1)
with open(f"{OUT}/np_summary.txt", "w") as f:
    for r in res:
        f.write(f"\n{'OK ' if r['found'] else '-- '} {r['name']} [{r['key']}] clicks={r['clicks']} home={r['home']}\n")
        for s in r["streams"]:
            f.write(f"     {s.get('url')} ct={s.get('ctype','')} cors={s.get('cors','')!r} icy={s.get('icy')!r} hls={s.get('hls_id3','')} ice={s.get('icecast','')} sc={s.get('shoutcast','')} err={s.get('err','')}\n")
        if not r["found"]:
            for x in r.get("home_hits", []): f.write(f"        > {x}\n")
print("done", len(res), sum(r["found"] for r in res)); sys.stdout.flush(); os._exit(0)
