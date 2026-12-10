#!/usr/bin/env bash
# usage: test.sh <apk> <label> [full]
cd "$(dirname "$0")/.."
APK=$1; L=$2; FULL=$3
OUT=ci-out; mkdir -p $OUT/shots; R=$OUT/report.txt
PKG=br.sigil.epubeditor
say(){ echo "[$L] $*" | tee -a $R; }
shot(){ dismiss >/dev/null; adb exec-out screencap -p > "$OUT/shots/${L}_$1.png" 2>/dev/null; }
ev(){ node ci/cdp.js eval "$1" 2>&1 | tail -1; }
alive(){ adb shell pidof $PKG | tr -d '\r'; }
focus(){ adb shell dumpsys window | tr -d '\r' | grep -m1 mCurrentFocus | sed 's/.*{//;s/}.*//'; }
connect(){
  local P S; P=$(alive)
  if [ -z "$P" ]; then say "APP IS NOT RUNNING (it closed)"; return 1; fi
  S=$(adb shell cat /proc/net/unix | tr -d '\r' | grep -o "webview_devtools_remote_$P" | head -1)
  adb forward --remove-all >/dev/null 2>&1; adb forward tcp:9222 localabstract:$S >/dev/null
  ev 'window.__t=[];if(!window.__p){window.__p=1;const o=window.toast;if(o)window.toast=function(m,ms){window.__t.push(m);return o.apply(this,arguments)}};"patched"' >/dev/null
}
toasts(){ ev 'JSON.stringify(window.__t||[])'; }
state(){ ev 'JSON.stringify({sections:(typeof P!=="undefined"&&P&&P.items)?P.items.draft.kids.length:null,title:(typeof P!=="undefined"&&P&&P.meta)?P.meta.title:null})'; }
to_app(){ for i in 1 2 3 4; do focus | grep -q $PKG && return 0; adb shell input keyevent KEYCODE_BACK; sleep 1.3; done; }
dismiss(){ python3 ci/dismiss.py 2>&1 | sed "s/^/[$L] /" | tee -a $R; }
tap(){ dismiss >/dev/null; python3 ci/tap.py "$1" 2>&1 | sed "s/^/[$L] /" | tee -a $R; return ${PIPESTATUS[0]}; }
tap_or_click(){ tap "$1" || { say "   (could not touch it, using a script click instead)"; ev "document.querySelector(\"$1\").click();1" >/dev/null; }; }
menu_open(){
  tap_or_click "#bB"; sleep 1.2
  tap_or_click "[data-b=more]"; sleep 1.2
  shot "$1_menu"
  tap_or_click "#sc2 .mi"; sleep 3
}
pick_step(){  # $1 = name
  shot "$1_picker"
  if [ -z "$(alive)" ]; then say "$1: APP CLOSED right after tapping Open EPUB, before any picker"; return 1; fi
  say "$1: foreground after tap: $(focus)"
  if python3 ci/ui.py pick test.epub >> $OUT/${L}_ui.txt 2>&1; then say "$1: tapped test.epub in the picker"; else say "$1: could not find test.epub in the picker"; fi
  sleep 7
  if [ -z "$(alive)" ]; then say "$1: APP CLOSED after picking the file"; return 1; fi
  say "$1: foreground now: $(focus)"
  say "$1: toasts: $(toasts)"
  say "$1: project: $(state)"
  shot "$1_after"
}
cancel_step(){
  shot "$1_picker"
  if [ -z "$(alive)" ]; then say "$1: APP CLOSED right after tapping Open EPUB"; return 1; fi
  say "$1: foreground after tap: $(focus)"
  to_app; sleep 2
  if [ -z "$(alive)" ]; then say "$1: APP CLOSED after cancelling the picker"; return 1; fi
  say "$1: after cancel foreground: $(focus)"
  say "$1: toasts: $(toasts)"
}

python3 ci/make_epub.py /tmp/test.epub >/dev/null
adb push /tmp/test.epub /sdcard/Download/test.epub >/dev/null
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/test.epub >/dev/null 2>&1; sleep 12
adb uninstall $PKG >/dev/null 2>&1
say "install: $(adb install -r "$APK" 2>&1 | tail -1)"
adb logcat -c; adb logcat -v time > $OUT/${L}_logcat.txt 2>&1 & LC=$!
adb shell am start -W -n $PKG/.MainActivity >/dev/null; sleep 8
shot 01_launch
connect || { kill $LC; exit 0; }
say "webview: $(adb shell dumpsys webviewupdate | tr -d '\r' | grep -m1 'Current WebView package' )"

if [ "$FULL" = full ]; then
  say "start screen visible: $(ev 'JSON.stringify({start:!document.getElementById("start").hidden,text:document.getElementById("start").innerText.slice(0,200)})')"
  tap_or_click "#sOpen"; sleep 3
  pick_step start_open
  connect
else
  :
fi
for n in 1 2 3; do
  connect || break
  if [ "$n" = 2 ]; then menu_open menu_$n; cancel_step menu_${n}_cancel; else menu_open menu_$n; pick_step menu_$n; fi
done

if [ "$FULL" = full ]; then
  connect
  ev 'document.getElementById("app").classList.remove("sb","si");1' >/dev/null; sleep 1
  ev '(async()=>{go(P.items.draft.kids[0]);await new Promise(x=>setTimeout(x,700));const s=document.querySelector("#ed .sec"),p=s.querySelector("p")||s,rg2=document.createRange();rg2.selectNodeContents(p);const g=getSelection();g.removeAllRanges();g.addRange(rg2);await new Promise(x=>setTimeout(x,600));return "selected"})()' >/dev/null
  tap_or_click "[data-c=bold]"; sleep 1
  say "bold: $(ev 'JSON.stringify((()=>{const s=document.querySelector("#ed .sec");return {boldInEditor:/<(b|strong)[ >]/.test(s.innerHTML),boldSavedInModel:/<(b|strong)[ >]/.test(P.items[s.dataset.id].html),sample:s.innerHTML.slice(0,140)}})())')"
  ev 'document.getElementById("app").classList.remove("sb","si");1' >/dev/null; sleep 1; shot 10_editor
  ev 'go("draft");document.querySelector("[data-m=c]").click();1' >/dev/null; sleep 1.5; shot 11_corkboard
  ev 'document.querySelector("[data-m=o]").click();1' >/dev/null; sleep 1; shot 12_outline
  ev 'document.querySelector("[data-m=d]").click();go(P.items.draft.kids[0]);document.getElementById("bF").click();const q=document.getElementById("fq");q.value="conselheiro";q.dispatchEvent(new Event("input",{bubbles:true}));1' >/dev/null; sleep 1.5; shot 13_find
  say "find highlight css: $(ev 'JSON.stringify(Array.from(document.styleSheets).flatMap(s=>Array.from(s.cssRules)).filter(r=>/highlight/.test(r.cssText)).map(r=>r.cssText))')"
  ev 'document.getElementById("fcl").click();document.getElementById("bB").click();1' >/dev/null; sleep 1; shot 14_binder
  say "save ok: $(ev 'window.Android.save("ci-test.epub","UEsDBA==")')"
  say "save null: $(ev 'window.Android.save(null,null)')"
  say "save bad base64: $(ev 'window.Android.save("bad.epub","***")')"
  ev 'window.__t=[];1' >/dev/null
  say "compile result: $(ev '(async()=>{await doCompile();await new Promise(x=>setTimeout(x,3000));return JSON.stringify(window.__t)})()')"
  say "Downloads folder: $(adb shell ls /sdcard/Download | tr '\n' ' ')"
  say "page errors in console: $(grep -c 'Script error\|Uncaught' $OUT/${L}_logcat.txt)"
fi
sleep 1; kill $LC 2>/dev/null
say "alive at the end: $( [ -n "$(alive)" ] && echo yes || echo NO )"
if grep -q "FATAL EXCEPTION" $OUT/${L}_logcat.txt; then say "CRASH IN LOGCAT:"; grep -m1 -A16 "FATAL EXCEPTION" $OUT/${L}_logcat.txt | sed 's/^/    /' | tee -a $R; fi
grep -E "EpubStudio" $OUT/${L}_logcat.txt | cut -c1-240 > $OUT/${L}_app.log
