import urllib.request, ssl, os, time
ctx = ssl.create_default_context(); ctx.check_hostname = False; ctx.verify_mode = ssl.CERT_NONE
out = open("tools/np/probe7.txt", "w")
U = ["https://powerhitradio.tv3.lt/Pwr/lastSong/", "https://powerhitradio.tv3.lt/Pwr/lastSong/?gold=1",
     "https://radio3.tv3.lt/metadata.php?station=power_hit_radio", "https://radio3.tv3.lt/metadata.php?station=power_gold", "https://radio3.tv3.lt/metadata.php?station=extra_fm",
     "https://radio3.tv3.lt/get_history.php?limit=3"]
for rnd in range(3):
    for u in U:
        try:
            r = urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "Eteris/1.0 (Android)", "X-Requested-With": "XMLHttpRequest", "Origin": "https://strikkz.github.io"}), timeout=12, context=ctx)
            out.write(f"{rnd} {u} {r.status} acao={r.headers.get('Access-Control-Allow-Origin')!r} {r.read(700).decode('utf-8','replace')}\n")
        except Exception as e: out.write(f"{rnd} {u} ERR {e}\n")
    out.flush(); time.sleep(90)
out.close(); os._exit(0)
