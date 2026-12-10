import net from "node:net"; import tls from "node:tls"; import fs from "node:fs";
import { Readable, Writable } from "node:stream";
globalThis.__connect = ({hostname, port}, {secureTransport}) => {
  const s = secureTransport === "on" ? tls.connect({host: hostname, port, servername: hostname, rejectUnauthorized: false}) : net.connect({host: hostname, port});
  return { readable: Readable.toWeb(s), writable: Writable.toWeb(s), close(){ s.destroy(); } };
};
let src = fs.readFileSync(new URL("./np-worker.js", import.meta.url), "utf8").replace('import { connect } from "cloudflare:sockets";', "const connect = globalThis.__connect;");
src = src.replace("export default {", "export const W = {") + "\nexport { icy, site };";
fs.writeFileSync(new URL("./w.mjs", import.meta.url), src);
const { icy, site } = await import("./w.mjs");
const urls = ["https://radio.m-1.fm/m1/MP3320", "https://stream.zipfm.lt/zipfm128.mp3", "http://netradio.ziniur.lt:8000/ziniur.mp3",
  "http://ep256.hostingradio.ru:8052/europaplus256.mp3", "http://185.8.60.5:8000/;"];
const j = JSON.parse(fs.readFileSync("tools/np/np_probe.json", "utf8"));
for (const x of j.filter(x => x.found).slice(0, 12)) urls.push(x.streams[0].url);
const out = [];
for (const u of urls) { const t0 = Date.now(); let r; try { r = await Promise.race([icy(u), new Promise(r => setTimeout(() => r("TIMEOUT"), 10000))]); } catch (e) { r = "ERR " + e.message; } out.push(`${u} -> ${JSON.stringify(r)} ${Date.now() - t0}ms`); }
for (const s of ["powerhit", "powergold", "jazz"]) { try { out.push(`${s} -> ${JSON.stringify(await site(s))}`); } catch (e) { out.push(`${s} ERR ${e.message}`); } }
fs.writeFileSync("tools/wtest/result.txt", out.join("\n") + "\n"); process.exit(0);
