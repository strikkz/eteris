import json, re, os, urllib.request, ssl, asyncio, time
from urllib.parse import urljoin
UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Safari/537.36"
ctx = ssl.create_default_context(); ctx.check_hostname = False; ctx.verify_mode = ssl.CERT_NONE
out = open("tools/np/probe5.txt", "w")
def get(url, n=6_000_000):
    r = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": UA}), timeout=15, context=ctx); return r.read(n)
b = get("https://europaplus.ru/")
for s in sorted(set(re.findall(rb'(/_nuxt/[A-Za-z0-9_\-\.]+\.js)', b))):
    u = urljoin("https://europaplus.ru/", s.decode())
    try: js = get(u)
    except Exception: continue
    for m in re.finditer(rb"(?i)socketUrl|WebSocket|comet_code|cometCode|\.send\(JSON", js):
        out.write(f"JS {s.decode()}: {js[max(0,m.start()-500):m.end()+700].decode('utf-8','replace')}\n\n")
# HLS ID3
for pl in ["https://hls-02-europaplus.emgsound.ru/11/192/playlist.m3u8", "https://hls-02-europaplus.emgsound.ru/11/playlist.m3u8"]:
    try:
        t = get(pl).decode(); out.write(f"\nPL {pl}\n{t[:600]}\n")
        base = pl.rsplit("/", 1)[0] + "/"
        ls = [l for l in t.splitlines() if l and not l.startswith("#")]
        u = ls[-1] if ls[-1].startswith("http") else base + ls[-1]
        if u.endswith(".m3u8"):
            t2 = get(u).decode(); out.write(f"  sub {u}\n{t2[:500]}\n"); base = u.rsplit("/", 1)[0] + "/"
            ls = [l for l in t2.splitlines() if l and not l.startswith("#")]; u = ls[-1] if ls[-1].startswith("http") else base + ls[-1]
        seg = get(u, 2_000_000); out.write(f"  seg {u} len={len(seg)} head={seg[:16]!r}\n")
        for k in (b"TIT2", b"TPE1", b"PRIV", b"TXXX", b"StreamTitle", b"ID3"):
            i = seg.find(k)
            if i >= 0: out.write(f"   {k}: {seg[i:i+200]!r}\n")
    except Exception as e: out.write(f"ERR {pl} {e}\n")
async def ws():
    import websockets
    try:
        async with websockets.connect("wss://meta.hostingradio.ru/emg/ws?format=native", origin="https://europaplus.ru", user_agent_header=UA, ssl=ctx) as w:
            for msg in [json.dumps({"subscribe": "ep"}), json.dumps({"action": "subscribe", "channel": "ep"}), json.dumps({"type": "subscribe", "channels": ["ep"]})]:
                pass
            t0 = time.time()
            while time.time() - t0 < 25:
                try: m = await asyncio.wait_for(w.recv(), 25 - (time.time() - t0))
                except asyncio.TimeoutError: break
                out.write(f"WS {str(m)[:1500]}\n")
    except Exception as e: out.write(f"WS ERR {e}\n")
asyncio.run(ws())
out.close(); os._exit(0)
