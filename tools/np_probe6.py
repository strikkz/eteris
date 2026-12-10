import json, ssl, asyncio, time, os, urllib.request
UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Safari/537.36"
ctx = ssl.create_default_context(); ctx.check_hostname = False; ctx.verify_mode = ssl.CERT_NONE
out = open("tools/np/probe6.txt", "w")
async def ws(origin):
    import websockets
    try:
        kw = {"origin": origin} if origin else {}
        async with websockets.connect("wss://meta.hostingradio.ru/emg/ws?format=native", user_agent_header=UA, ssl=ctx, **kw) as w:
            codes = ["europaplus", "eplus", "11", "ep_main", "europa", "europa_plus", "ep_top40", "eplusMsk", "main", "EP", "ep256", "europaplus256"]
            await w.send(json.dumps({"fetch": {"current": codes}}))
            t0 = time.time()
            while time.time() - t0 < 15:
                try: m = await asyncio.wait_for(w.recv(), 15 - (time.time() - t0))
                except asyncio.TimeoutError: break
                out.write(f"WS[{origin}] {str(m)[:2500]}\n")
    except Exception as e: out.write(f"WS[{origin}] ERR {e}\n")
asyncio.run(ws("https://europaplus.ru"))
for q in ["?channel=ep", "?channel_id=1", "?channel=1", "?code=ep", "?station=ep", "?channel_code=ep"]:
    try: out.write(f"PL {q} " + urllib.request.urlopen(urllib.request.Request("https://admin.europaplus.ru/api/playlist" + q, headers={"User-Agent": UA}), timeout=15, context=ctx).read(600).decode() + "\n")
    except Exception as e: out.write(f"PL {q} ERR {e}\n")
# channel list: codes
try:
    j = json.loads(urllib.request.urlopen(urllib.request.Request("https://admin.europaplus.ru/api/channels", headers={"User-Agent": UA}), timeout=15, context=ctx).read())
    for c in j["data"]: out.write(f"CH {c.get('code')} {c.get('comet_code')} {c.get('name')} {c.get('stream_url')}\n")
except Exception as e: out.write(f"CH ERR {e}\n")
out.close(); os._exit(0)
