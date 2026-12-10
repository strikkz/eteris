import json, re, os, urllib.request, ssl, time
UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Safari/537.36"
ctx = ssl.create_default_context(); ctx.check_hostname = False; ctx.verify_mode = ssl.CERT_NONE
out = open("tools/np/probe3.txt", "w")
def get(url, h=None, n=6000):
    try:
        hh = {"User-Agent": UA, "Origin": "https://strikkz.github.io"}; hh.update(h or {})
        r = urllib.request.urlopen(urllib.request.Request(url, headers=hh), timeout=12, context=ctx)
        b = r.read(n); H = {k.lower(): v for k, v in r.headers.items()}
        return f"{r.status} ct={H.get('content-type','')} acao={H.get('access-control-allow-origin','')!r} metaint={H.get('icy-metaint','')}\n      {b[:700].decode('utf-8','replace')!r}"
    except Exception as e: return "ERR " + str(e)[:120]
def icy(url):
    try:
        r = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": UA, "Icy-MetaData": "1"}), timeout=12, context=ctx)
        mi = int(r.headers.get("icy-metaint") or 0)
        if not mi: return "no metaint " + str(dict(r.headers))[:300]
        r.read(mi); n = r.read(1)[0] * 16; return repr(r.read(n))
    except Exception as e: return "ERR " + str(e)[:120]
T = []
for s in ["power_hit_radio", "power_gold", "extra_fm"]: T.append(f"https://radio3.tv3.lt/metadata.php?station={s}")
for s in ["opus", "Opus", "klasika", "Klasika", "radijas", "LR", "lr", "lrt-opus", "lrt-radijas", "lrt-klasika", "LRT_OPUS"]: T.append(f"https://www.lrt.lt/api/json/rds?station={s}")
T += ["https://europaplus.ru/online/air/1.json", "https://www.europaplus.ru/online/air/1.json", "https://admin.europaplus.ru/api/main", "https://europaplus.ru/api/onair",
      "https://admin.europaplus.ru/api/programs", "https://ep256.hostingradio.ru:8052/status-json.xsl", "http://ep256.hostingradio.ru:8052/status-json.xsl",
      "https://rcs.revma.com/api/stations/f31w7e0fveuvv/now_playing/", "https://www.revma.com/api/stations/f31w7e0fveuvv/now_playing/",
      "https://jazzfm.lt/wp-admin/admin-ajax.php?action=get_laidos"]
for u in T: out.write(f"\n{u}\n   {get(u)}\n")
for u in ["http://ep256.hostingradio.ru:8052/europaplus256.mp3", "https://ep128.hostingradio.ru:8030/ep128", "https://stream.rcs.revma.com/f31w7e0fveuvv", "https://ep256.hostingradio.ru:8052/europaplus256.mp3"]:
    out.write(f"\nICY {u}\n   {icy(u)}\n")
# Europa Plus site html: look for air/now strings
try:
    b = urllib.request.urlopen(urllib.request.Request("https://europaplus.ru/", headers={"User-Agent": UA}), timeout=15, context=ctx).read(3_000_000)
    for m in re.finditer(rb"(?i).{0,200}(onair|on_air|nowplay|now_play|current_?track|playlist|/air/).{0,200}", b): out.write("EP " + m.group(0).decode("utf-8", "replace")[:420] + "\n")
except Exception as e: out.write("EP err " + str(e))
out.close(); os._exit(0)
