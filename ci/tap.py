import subprocess,sys,re,json,xml.etree.ElementTree as ET
sel=sys.argv[1]
def run(*a): return subprocess.run(list(a),capture_output=True,text=True).stdout
js='(()=>{const e=document.querySelector(%s);if(!e)return "none";const b=e.getBoundingClientRect(),v=window.visualViewport;return [b.x,b.y,b.width,b.height,devicePixelRatio,v.height,v.width].join(" ")})()'%json.dumps(sel)
lines=run('node','ci/cdp.js','eval',js).strip().splitlines()
out=(lines[-1] if lines else '').strip('"')
if out=='none' or out.startswith(('CDP-ERROR','JS-ERROR')) or not out: print('NOT FOUND',sel,out); sys.exit(2)
x,y,w,h,dpr,vh,vw=map(float,out.split())
run('adb','shell','uiautomator','dump','/sdcard/w.xml')
xm=run('adb','exec-out','cat','/sdcard/w.xml')
left=top=0
try:
    for n in ET.fromstring(xm[xm.find('<'):]).iter('node'):
        if n.get('class')=='android.webkit.WebView':
            left,top=map(int,re.match(r'\[(\d+),(\d+)\]',n.get('bounds')).groups()); break
except Exception as e: print('no ui dump',e)
cx,cy=x+w/2,y+h/2
if not(0<=cx<=vw and 0<=cy<=vh):
    print('OFFSCREEN: %s is at (%.0f,%.0f) but the visible area is only %.0fx%.0f css px'%(sel,cx,cy,vw,vh)); sys.exit(3)
px,py=int(left+cx*dpr),int(top+cy*dpr)
run('adb','shell','input','tap',str(px),str(py)); print('TAPPED %s at screen (%d,%d)'%(sel,px,py))
