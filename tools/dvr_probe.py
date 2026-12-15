import re, urllib.request, ssl, os
UA="Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120 Safari/537.36"
ctx=ssl.create_default_context(); ctx.check_hostname=False; ctx.verify_mode=ssl.CERT_NONE
def get(u):
    r=urllib.request.urlopen(urllib.request.Request(u,headers={"User-Agent":UA,"Origin":"https://strikkz.github.io"}),timeout=20,context=ctx)
    return r.read(3_000_000).decode("utf-8","replace"), r.headers.get("Access-Control-Allow-Origin")
def window(u):
    try:
        t,cors=get(u); base=u.split("?")[0].rsplit("/",1)[0]+"/"
        q="?"+u.split("?",1)[1] if "?" in u else ""
        if "#EXT-X-STREAM-INF" in t:
            subs=[l for l in t.splitlines() if l and not l.startswith("#")]
            s=subs[0]; u2=s if s.startswith("http") else base+s
            t,_=get(u2)
        d=sum(float(m) for m in re.findall(r"#EXTINF:([\d.]+)",t))
        pdt="PDT" if "#EXT-X-PROGRAM-DATE-TIME" in t else ""
        return f"{d/60:7.1f} min segs={t.count('#EXTINF')} {pdt} cors={cors!r}"
    except Exception as e: return "ERR "+str(e)[:80]
C=[]
for n in "dance_audio.stream laluna_audio.stream lietus_audio.stream m-1_audio.stream m-1plius_audio.stream ".split(): C.append("https://video.m-1.fm/m-1_audio/%s/playlist.m3u8"%n)
C+=["https://video.m-1.fm/%s/smil:%s.smil/playlist.m3u8"%(n,n) for n in ["m-1","lietus","dance","laluna","m-1plius","m1plius","plius","m-1dance","laluna_lounge","lietus_lab","m1_hitai","hitai"]]
for s in []:
    C.append(f"https://stream-live.lrt.lt/{s}/master.m3u8")

with open("tools/np/dvr.txt","w") as f:
    for u in C:
        f.write(f"{u}\n   live: {window(u)}\n")
        for suf in (["?DVR"] if "lrt.lt" not in u else ["?DVR","?dvr=1"]):
            f.write(f"   {suf}: {window(u+suf)}\n")
os._exit(0)
