import zipfile,sys,struct,zlib
out=sys.argv[1]
def png(w=64,h=64,rgb=(120,140,170)):
    raw=b''.join(b'\x00'+bytes(rgb)*w for _ in range(h))
    def ch(t,d):
        c=struct.pack('>I',len(d))+t+d
        return c+struct.pack('>I',zlib.crc32(t+d)&0xffffffff)
    return b'\x89PNG\r\n\x1a\n'+ch(b'IHDR',struct.pack('>IIBBBBB',w,h,8,2,0,0,0))+ch(b'IDAT',zlib.compress(raw))+ch(b'IEND',b'')
CSS='body{font-family:Georgia,serif;line-height:1.6;margin:5%}h1,h2{text-align:center;color:#444}p{text-indent:1.4em;margin:0;text-align:justify}.note{font-style:italic;text-indent:0}'
def page(t,body):
    return ('<?xml version="1.0" encoding="utf-8"?>\n<!DOCTYPE html>\n<html xmlns="http://www.w3.org/1999/xhtml"><head><title>%s</title>'
            '<link rel="stylesheet" type="text/css" href="../Styles/style.css"/></head><body class="ch"><h1>%s</h1>%s</body></html>')%(t,t,body)
lorem='<p>O conselheiro Geyrenhoff atravessou a pra\u00e7a devagar, sem pressa alguma, e olhou para as janelas fechadas.</p><p>Era um dia comum, e ningu\u00e9m imaginava o que viria depois.</p><p class="note">Nota do autor: este texto \u00e9 s\u00f3 um teste.</p><p><img src="../Images/pic.png" alt="pic"/></p>'
ch=[('Cap\u00edtulo 1',lorem),('Cap\u00edtulo 2',lorem),('Cap\u00edtulo 3',lorem)]
opf='''<?xml version="1.0" encoding="utf-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="uid">urn:uuid:11111111-2222-3333-4444-555555555555</dc:identifier><dc:title>CI Test Book</dc:title><dc:creator>Test Author</dc:creator><dc:language>pt-BR</dc:language><meta property="dcterms:modified">2026-01-01T00:00:00Z</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="css" href="Styles/style.css" media-type="text/css"/><item id="pic" href="Images/pic.png" media-type="image/png"/>%s</manifest><spine>%s</spine></package>'''%(''.join('<item id="c%d" href="Text/c%d.xhtml" media-type="application/xhtml+xml"/>'%(i+1,i+1) for i in range(3)),''.join('<itemref idref="c%d"/>'%(i+1) for i in range(3)))
nav='<?xml version="1.0" encoding="utf-8"?>\n<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><ol>%s</ol></nav></body></html>'%''.join('<li><a href="Text/c%d.xhtml">%s</a></li>'%(i+1,c[0]) for i,c in enumerate(ch))
z=zipfile.ZipFile(out,'w')
z.writestr(zipfile.ZipInfo('mimetype'),'application/epub+zip',compress_type=zipfile.ZIP_STORED)
D=zipfile.ZIP_DEFLATED
z.writestr('META-INF/container.xml','<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>',compress_type=D)
z.writestr('OEBPS/content.opf',opf,compress_type=D)
z.writestr('OEBPS/nav.xhtml',nav,compress_type=D)
z.writestr('OEBPS/Styles/style.css',CSS,compress_type=D)
z.writestr('OEBPS/Images/pic.png',png(),compress_type=D)
for i,(t,b) in enumerate(ch): z.writestr('OEBPS/Text/c%d.xhtml'%(i+1),page(t,b),compress_type=D)
z.close();print('wrote',out)
