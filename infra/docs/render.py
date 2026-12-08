"""drawio(페이지 1개) → 투명 배경 SVG · PNG(2배). usage: render.py in.drawio out_prefix"""
import sys, pathlib
from playwright.sync_api import sync_playwright
src = pathlib.Path(sys.argv[1]).read_text(); out = sys.argv[2]
pathlib.Path("/tmp/dv/export.html").write_text("""<html><head><meta charset=utf-8><script>window.STENCIL_PATH='stencils';window.DRAW_MATH_URL='x';</script>
<script src="js/viewer-static.min.js"></script></head><body style="margin:0;background:transparent"><div id=c></div></body></html>""")
with sync_playwright() as p:
    b = p.chromium.launch(executable_path="/usr/bin/google-chrome", args=["--no-sandbox"])
    pg = b.new_page(viewport={"width": 2800, "height": 2000})
    pg.on("pageerror", lambda e: print("ERR", str(e)[:200]))
    pg.goto("http://127.0.0.1:8765/export.html")
    pg.wait_for_function("typeof GraphViewer !== 'undefined'")
    svg = pg.evaluate("""(xml) => {
      const doc = mxUtils.parseXml(xml);
      const v = new GraphViewer(document.getElementById('c'), doc.documentElement, {highlight:'none', nav:false, toolbar:'', resize:true});
      const root = v.graph.getSvg(null, 1, 24, false, null, true, null, null, null, false);
      return mxUtils.getXml(root);
    }""", src)
    svg = svg.replace("background-color: rgb(255, 255, 255);", "")
    pathlib.Path(out + ".svg").write_text(svg)
    pg2 = b.new_page(viewport={"width": 2800, "height": 2000}, device_scale_factor=2)
    pg2.set_content(f"<html><body style='margin:0;background:transparent'>{svg}</body></html>")
    pg2.wait_for_timeout(1500)
    pg2.locator("svg").first.screenshot(path=out + ".png", omit_background=True)
    b.close()
print("ok", out)
