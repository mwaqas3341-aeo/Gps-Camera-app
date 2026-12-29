import json, urllib.request
URL = "https://bnvrblekeppkpvcjjpli.supabase.co/rest/v1/gpscamera_reports?select=*&order=id.desc&limit=200"
rows = json.load(urllib.request.urlopen(urllib.request.Request(URL, headers={"apikey": "sb_publishable_OJPHosoaMB-AaNQZqOR_uQ_ugOVnEgy"})))
text = open("FEEDBACK.md", encoding="utf-8").read()
# "<" is escaped so that report text cannot fake a marker or add HTML
clean = lambda v: str(v or "unknown").replace("<", "&lt;")
for r in reversed(rows):
    mark = f"<!-- report:{r['id']} -->"
    if mark in text:
        continue
    title = " ".join(clean(r["title"]).split())
    body = "\n".join("> " + line for line in clean(r["details"]).splitlines())
    text += f"\n---\n\n{mark}\n## {r['kind']}: {title}\n\n_{r['created_at'][:10]}, app {clean(r['version'])}, {' '.join(clean(r['phone']).split())}_\n\n{body}\n"
open("FEEDBACK.md", "w", encoding="utf-8").write(text)
