import sys,re
s=open(sys.argv[1],encoding='utf-8').read()
t=re.sub(r'/\*#web\*/.*?/\*#endweb\*/','',s,flags=re.S)
if t==s: sys.exit('web-only markers not found')
open(sys.argv[2],'w',encoding='utf-8').write(t)
print('stripped web-only code:',len(s)-len(t),'bytes')
