"""The page behind the QR code of a teacher's group: https://<host>/k/<code>.

The teacher's «Guruh» screen shows the group's 6-letter code as a QR code. A parent reads it with the
phone's own camera, which opens this address. When the app's certificate is listed in
ANDROID_APP_CERT_SHA256, Android opens it straight in the app (kinder.LinkActivity, see
families.pair_page.asset_links). Otherwise the browser shows this page: one button that opens the app
with the code, and the code itself to type by hand.

As with the pairing page, the code is never looked up: the page shows the six letters from the address
and nothing else, so it tells a stranger nothing about which groups exist, and costs no query. Opening
the link joins nothing either: in the app the parent picks the child and taps, and the teacher approves.
"""

from django.conf import settings
from django.http import HttpResponse
from django.views.decorators.http import require_GET

# The letters of a group code (kinder.services.CODE_LETTERS): no O/0 or I/1.
CODE_PATTERN = r"[A-HJ-NP-Z2-9]{6}"

# The colours are the ones of the apps (design v2), light and dark.
PAGE = """<!doctype html>
<html lang="uz">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>Birga: bogʻcha va maktab</title>
<style>
:root { --bg: #EEF0FB; --card: #FFFFFF; --text: #121735; --second: #5C6278; --brand: #2B45D9; }
@media (prefers-color-scheme: dark) {
  :root { --bg: #0B0E22; --card: #161A36; --text: #F2F3FB; --second: #A4AACB; --brand: #3852F0; }
}
* { box-sizing: border-box; }
body { margin: 0; padding: 24px 20px; background: var(--bg); color: var(--text);
  font: 16px/1.45 system-ui, -apple-system, "Segoe UI", Roboto, sans-serif; }
main { max-width: 420px; margin: 0 auto; }
.name { color: var(--brand); font-size: 30px; font-weight: 800; margin: 0 0 4px; }
h1 { font-size: 22px; margin: 0 0 20px; }
.card { background: var(--card); border-radius: 28px; padding: 22px 20px; }
.label { color: var(--second); font-size: 14px; font-weight: 600; margin: 0; }
.code { font-size: 44px; font-weight: 800; letter-spacing: 0.08em; margin: 2px 0 18px; }
a.open { display: block; min-height: 52px; padding: 14px 20px; border-radius: 16px; background: var(--brand);
  color: #FFFFFF; font-weight: 600; text-align: center; text-decoration: none; }
p.note { color: var(--second); font-size: 14px; margin: 16px 4px 0; }
</style>
</head>
<body>
<main>
<p class="name">Birga</p>
<h1>Bogʻcha yoki maktab guruhiga ulash</h1>
<div class="card">
<p class="label">Guruh kodi</p>
<p class="code">__SHOWN__</p>
<a class="open" href="intent://kinder/__CODE__#Intent;scheme=famillyapp;package=__PACKAGE__;end">Birga ilovasida ochish</a>
</div>
<p class="note">Tugma bosilganda Birga ilovasi ochiladi: bolani tanlaysiz, soʻrov tarbiyachiga boradi va u tasdiqlaydi.</p>
<p class="note">Ilova ochilmasa, uni oʻzingiz oching: bola → «Bogʻcha va maktab» → «Guruh kodi bilan» va shu kodni yozing.</p>
</main>
</body>
</html>
"""


@require_GET
def join_page(request, code: str):
    html = PAGE.replace("__SHOWN__", f"{code[:3]} {code[3:]}").replace("__CODE__", code)
    response = HttpResponse(html.replace("__PACKAGE__", settings.ANDROID_APP_PACKAGE), content_type="text/html; charset=utf-8")
    # The address holds the group's code: it is not kept by browsers or proxies and not sent on as a referrer.
    response["Cache-Control"] = "no-store"
    response["Referrer-Policy"] = "no-referrer"
    response["X-Robots-Tag"] = "noindex"
    return response
