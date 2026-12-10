import json, re, os, urllib.request, ssl
from urllib.parse import urljoin
UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Safari/537.36"
ctx = ssl.create_default_context(); ctx.check_hostname = False; ctx.verify_mode = ssl.CERT_NONE
out = open("tools/np/probe4.txt", "w")
def get(url, n=4_000_000, h=None):
    hh = {"User-Agent": UA, "Origin": "https://strikkz.github.io"}; hh.update(h or {})
    r = urllib.request.urlopen(urllib.request.Request(url, headers=hh), timeout=15, context=ctx)
    return r.read(n), {k.lower(): v for k, v in r.headers.items()}
seen = set()
for page in ["https://europaplus.ru/", "https://europaplus.ru/playlist", "https://europaplus.ru/live"]:
    try: b, _ = get(page)
    except Exception as e: out.write(f"{page} ERR {e}\n"); continue
    for m in re.finditer(rb"(?i).{0,160}(meta\.hostingradio|hostingradio\.ru/[a-z]|emgsound|now_?playing|current_?track|/api/[a-z\-/]*(?:air|play|track|song|channel|stream)[a-z\-/]*).{0,160}", b):
        s = m.group(0).decode("utf-8", "replace")
        if s not in seen: seen.add(s); out.write(f"PAGE {page}: {s}\n")
    for s in set(re.findall(rb'(/_nuxt/[A-Za-z0-9_\-\.]+\.js)', b)):
        u = urljoin(page, s.decode())
        if u in seen: continue
        seen.add(u)
        try: js, _ = get(u)
        except Exception: continue
        for m in re.finditer(rb"(?i).{0,200}(hostingradio|emgsound|nowplay|now_play|current_?track|/air|playlist\?|channels|track/|tracks\b).{0,200}", js):
            t = m.group(0).decode("utf-8", "replace")
            if "svg" in t or t in seen: continue
            seen.add(t); out.write(f"JS {u.rsplit('/',1)[-1]}: {t}\n")
for u in ["https://admin.europaplus.ru/api/channels", "https://admin.europaplus.ru/api/playlist", "https://admin.europaplus.ru/api/playlist?limit=3",
          "https://admin.europaplus.ru/api/channels-by-brand", "https://admin.europaplus.ru/api/brands", "https://admin.europaplus.ru/api/air",
          "https://admin.europaplus.ru/api/songs/current", "https://admin.europaplus.ru/api/live"]:
    try: b, h = get(u, 3000); out.write(f"\nURL {u} acao={h.get('access-control-allow-origin','')!r}\n  {b[:1500].decode('utf-8','replace')}\n")
    except Exception as e: out.write(f"\nURL {u} ERR {e}\n")
out.close(); os._exit(0)
