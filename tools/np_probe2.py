# Find "now playing" endpoints in station websites' JavaScript.
import re, os, json, urllib.request, ssl, time, concurrent.futures as cf
from urllib.parse import urljoin, urlparse
UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Safari/537.36"
ctx = ssl.create_default_context(); ctx.check_hostname = False; ctx.verify_mode = ssl.CERT_NONE
OUT = "tools/np/js"; os.makedirs(OUT, exist_ok=True)
def get(url, n=3_000_000, h=None):
    try:
        hh = {"User-Agent": UA}; hh.update(h or {})
        r = urllib.request.urlopen(urllib.request.Request(url, headers=hh), timeout=15, context=ctx)
        t0 = time.time(); out = b""
        while len(out) < n and time.time() - t0 < 20:
            c = r.read(65536)
            if not c: break
            out += c
        return r.status, out, dict(r.headers)
    except Exception as e: return None, str(e).encode(), {}
SITES = {
 "powerhit": "https://powerhitradio.tv3.lt/", "radio3": "https://radio3.tv3.lt/", "marijos": "https://www.marijosradijas.lt/",
 "ziniu": "https://www.ziniuradijas.lt/", "easyfm": "https://www.ziniuradijas.lt/easy-fm/", "jazzfm": "https://jazzfm.lt/",
 "lrtopus": "https://www.lrt.lt/mediateka/tiesiogiai/lrt-opus", "laluna": "https://www.laluna.lt/", "lietus": "https://www.lietus.fm/",
 "m1": "https://www.m-1.fm/", "pukas": "https://www.pukas.lt/", "kelyje": "https://www.kelyje.lt/",
 "europaplus_ru": "https://europaplus.ru/", "europaplus_lt": "https://www.europaplus.lt/",
}
# world: Europa Plus entries in radio-browser
for s in ["de1", "fi1", "nl1"]:
    st, b, _ = get(f"https://{s}.api.radio-browser.info/json/stations/byname/europa%20plus?limit=40&order=clickcount&reverse=true")
    if st == 200:
        ep = json.loads(b); open(f"{OUT}/europaplus_rb.json", "w").write(json.dumps([{k: o.get(k) for k in ("name", "country", "url_resolved", "homepage", "clickcount", "hls", "codec")} for o in ep], ensure_ascii=False, indent=1)); break
KEY = re.compile(rb"""["'`]([^"'`\s]{0,200}(?:now.?playing|nowplay|current.?song|current.?track|currentsong|song.?info|track.?info|onair|on.?air|eteryje|liveTrack|trackHistory|playlist|metadata|revma|/api/|ajax|graphql|\.json|\.php)[^"'`\s]{0,200})["'`]""", re.I)
def site(name, url):
  try: return site0(name, url)
  except Exception as e: return name, {"err": str(e)}
def site0(name, url):
    st, html, _ = get(url)
    open(f"{OUT}/{name}.html", "wb").write(html)
    srcs = re.findall(rb"""<script[^>]*src=["']([^"']+)["']""", html, re.I)
    hits = set(m.group(1).decode("utf-8", "replace") for m in KEY.finditer(html))
    host = urlparse(url).netloc.split(".")[-2]
    for s in srcs[:60]:
        u = urljoin(url, s.decode())
        if any(x in u for x in ("google", "doubleclick", "facebook", "gstatic", "cmp", "jquery", "bootstrap", "swiper", "hls.js", "stpd.cloud", "imasdk")): continue
        if host not in urlparse(u).netloc and not urlparse(u).netloc.endswith("lrt.lt"): continue
        st2, js, _ = get(u, 6_000_000)
        if st2 != 200: continue
        for m in KEY.finditer(js):
            v = m.group(1).decode("utf-8", "replace")
            if re.search(r"\.(png|jpe?g|svg|webp|gif|css|woff2?)(\?|$)", v): continue
            hits.add(v)
        # context around strong words
        for m in re.finditer(rb"(?i)(now.?playing|currentsong|current_?track|liveTrackInfo|trackHistory|revma|eteryje|songtitle)", js):
            hits.add("CTX " + js[max(0, m.start() - 160): m.end() + 160].decode("utf-8", "replace").replace("\n", " "))
    return name, {"status": st, "scripts": [s.decode() for s in srcs], "hits": sorted(hits)[:400]}
res = {}
with cf.ThreadPoolExecutor(8) as ex:
    for n, r in ex.map(lambda kv: site(*kv), SITES.items()): res[n] = r
json.dump(res, open(f"{OUT}/hits.json", "w"), ensure_ascii=False, indent=1)
print("done"); os._exit(0)
