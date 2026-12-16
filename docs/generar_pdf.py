# Genera el HTML de un documento de docs/ para convertirlo a PDF con LibreOffice.
# Uso (requiere: pip install markdown, y LibreOffice):
#   python docs/generar_pdf.py docs/Documentacion_Tecnica.md /tmp/DSY1105_002D_Equipo03_Documentacion_Tecnica.html
#   soffice --headless --infilter="HTML (StarWriter)" --convert-to pdf:writer_pdf_Export --outdir docs /tmp/DSY1105_002D_Equipo03_Documentacion_Tecnica.html
# Las figuras se escriben ![Figura N: título](capturas/archivo.png){w=ancho}; varias en una línea quedan lado a lado.
import sys, re, base64, markdown, pathlib
src = pathlib.Path(sys.argv[1]).resolve(); out = pathlib.Path(sys.argv[2])
FIG = re.compile(r'!\[([^\]]*)\]\(([^)]+)\)(?:\{w=(\d+)\})?')
def cell(m):
    cap, path, w = m.group(1), m.group(2), m.group(3) or "190"
    data = base64.b64encode((src.parent / path).read_bytes()).decode()
    return f'<img src="data:image/png;base64,{data}" width="{w}"><br><i><font size="2">{cap}</font></i>'
lines = []
for line in src.read_text(encoding="utf-8").splitlines():
    figs = list(FIG.finditer(line))
    if figs:
        tds = "".join(f'<td align="center" valign="top">{cell(m)}</td>' for m in figs)
        lines.append(f'<table border="0" width="100%" cellpadding="6"><tr>{tds}</tr></table>')
    else:
        lines.append(line)
md = "\n".join(lines).replace("\\pagebreak", '<p style="page-break-before: always"></p>')
body = markdown.markdown(md, extensions=["tables", "fenced_code", "sane_lists"])
# tables: borders, and plain text instead of <code> so long identifiers can wrap
def fix_table(m):
    t = m.group(0).replace("<table>", '<table border="1" cellpadding="3" cellspacing="0" width="100%">')
    t = re.sub(r'</?code>', '', t)
    def soft(txt):
        txt = re.sub(r'(?<=[a-z])(?=[A-Z][a-z])', '\u200b', txt)
        return re.sub(r'([./_,])(?=\S)', '\\1\u200b', txt)
    t = "".join(part if part.startswith("<") or "http" in part else soft(part) for part in re.split(r'(<[^>]+>)', t))
    return t
body = re.sub(r'<table>.*?</table>', fix_table, body, flags=re.S)
css = """body{font-family:'Liberation Sans',Arial,sans-serif;font-size:10.5pt}
h1{font-size:20pt;color:#b0005a} h2{font-size:15pt;color:#b0005a} h3{font-size:12pt}
th{background:#eeeeee;font-size:8.5pt} td{font-size:8.5pt} code{font-family:'Liberation Mono',monospace;font-size:9pt} pre{font-size:8.5pt}"""
out.write_text(f'<!doctype html><html lang="es"><head><meta charset="utf-8"><title>{src.stem}</title><style>{css}</style></head><body>{body}</body></html>', encoding="utf-8")
