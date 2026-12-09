import subprocess,sys,re,time,xml.etree.ElementTree as ET
def sh(*a): return subprocess.run(['adb','shell']+list(a),capture_output=True,text=True).stdout
def dump():
    sh('uiautomator','dump','/sdcard/ui.xml')
    x=subprocess.run(['adb','exec-out','cat','/sdcard/ui.xml'],capture_output=True,text=True).stdout
    try: return ET.fromstring(x[x.find('<'):])
    except Exception: return None
def center(b):
    x1,y1,x2,y2=map(int,re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]',b).groups()); return (x1+x2)//2,(y1+y2)//2
def tap(root,pat):
    for n in root.iter('node'):
        t=(n.get('text') or '')+'|'+(n.get('content-desc') or '')
        if any(re.search(pat,p,re.I) for p in t.split('|') if p):
            x,y=center(n.get('bounds')); sh('input','tap',str(x),str(y)); print('  tapped',repr(t),x,y); return True
    return False
def pick(name):
    for i in range(18):
        root=dump()
        if root is None: time.sleep(1.5); continue
        pk={n.get('package') for n in root.iter('node')}
        txt=' / '.join(((n.get('text') or '')+' '+(n.get('content-desc') or '')).strip() for n in root.iter('node') if (n.get('text') or n.get('content-desc')))
        print(i,sorted(p for p in pk if p),txt[:300])
        if tap(root,re.escape(name)): return True
        if any('documentsui' in (p or '') for p in pk):
            if tap(root,r'^Downloads$'): time.sleep(1.8); continue
            if tap(root,r'Show roots|Open drawer|Navigate up'): time.sleep(1.8); continue
        elif tap(root,r'^(Files|Documents)$'): time.sleep(2); continue
        time.sleep(1.5)
    return False
if __name__=='__main__':
    sys.exit(0 if pick(sys.argv[2]) else 1) if sys.argv[1]=='pick' else None
