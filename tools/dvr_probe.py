import urllib.request, ssl, os
ctx=ssl.create_default_context(); ctx.check_hostname=False; ctx.verify_mode=ssl.CERT_NONE
out=open("tools/np/dvr2.txt","w")
for u in ["https://video.m-1.fm/lietus/smil:lietus.smil/playlist.m3u8?DVR","https://video.m-1.fm/m-1_audio/m-1_audio.stream/playlist.m3u8?DVR","https://video.m-1.fm/m-1/smil:m-1.smil/playlist.m3u8?DVR","https://stream-live.lrt.lt/radijas/master.m3u8"]:
    t=urllib.request.urlopen(urllib.request.Request(u,headers={"User-Agent":"Mozilla/5.0"}),timeout=20,context=ctx).read(5000).decode()
    out.write(u+"\n"+t+"\n\n")
out.close(); os._exit(0)
