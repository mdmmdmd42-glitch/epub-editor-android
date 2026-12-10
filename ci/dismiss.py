import subprocess,re,time,xml.etree.ElementTree as ET
def sh(*a): return subprocess.run(['adb','shell']+list(a),capture_output=True,text=True).stdout
for _ in range(3):
    sh('uiautomator','dump','/sdcard/d.xml')
    x=subprocess.run(['adb','exec-out','cat','/sdcard/d.xml'],capture_output=True,text=True).stdout
    try: r=ET.fromstring(x[x.find('<'):])
    except Exception: break
    t=' '.join((n.get('text') or '') for n in r.iter('node'))
    if re.search(r"isn't responding|keeps stopping|has stopped",t):
        for n in r.iter('node'):
            if (n.get('text') or '') in ('Wait','OK','Close app'):
                a,b,c,d=map(int,re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]',n.get('bounds')).groups())
                sh('input','tap',str((a+c)//2),str((b+d)//2)); print('SYSTEM DIALOG dismissed: '+t[:90]); break
        time.sleep(2)
    else: break
