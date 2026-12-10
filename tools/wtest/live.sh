W=https://banga-np.strikkz.workers.dev
for q in "src=powerhit" "src=powergold" "src=jazz" "url=https%3A%2F%2Fstream2.zipfm.lt%2Fzipfm128.mp3" "url=https%3A%2F%2Fstream.m-1.fm%2Flietus%2Fmp3" "url=http%3A%2F%2F217.20.120.23%3A8000%2Fstream" "url=https%3A%2F%2Fstream1.relaxfm.lt%2Frelaxfm128.mp3"; do
  echo "== $q"; curl -s -m 20 -D - -H "Origin: https://strikkz.github.io" "$W/?$q" | grep -i -E "^HTTP|access-control-allow-origin|^\{" ; echo
done
