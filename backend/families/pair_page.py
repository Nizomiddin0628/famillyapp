"""The page behind the QR code of the parent app's pairing screen: https://<host>/p/<code>.

The child's phone reads the QR code with its own camera, which opens this address. When the
child app's certificate is listed in ANDROID_CHILD_CERT_SHA256, Android opens the address
straight in the app (see asset_links). Otherwise the browser shows this page: one button that
opens the app with the code, and the code itself to type by hand.

The page never looks the code up: it shows the six digits from the address and nothing else,
so it tells a stranger nothing about which codes exist, and costs no database query.
"""

from django.conf import settings
from django.http import Http404, HttpResponse, JsonResponse
from django.views.decorators.http import require_GET

# The colours are the ones of the apps (design v2), light and dark.
PAGE = """<!doctype html>
<html lang="uz">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>Birga: telefonni ulash</title>
<style>
:root { --bg: #EEF0FB; --card: #FFFFFF; --text: #121735; --second: #5C6278; --brand: #2B45D9; --tint: #DDE3FF; }
@media (prefers-color-scheme: dark) {
  :root { --bg: #0B0E22; --card: #161A36; --text: #F2F3FB; --second: #A4AACB; --brand: #3852F0; --tint: #252C5E; }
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
<h1>Bola telefonini ulash</h1>
<div class="card">
<p class="label">Ulash kodi</p>
<p class="code">__SHOWN__</p>
<a class="open" href="intent://pair/__CODE__#Intent;scheme=famillyapp;package=__PACKAGE__;end">Birga ilovasida ochish</a>
</div>
<p class="note">Bu sahifa bola telefonida ochilgan boʻlishi kerak. Tugma bosilganda Birga bola ilovasi ochiladi va kod oʻzi yoziladi.</p>
<p class="note">Ilova ochilmasa, uni oʻzingiz oching va shu kodni yozing. Kod bir necha daqiqa ishlaydi, ulanishni ota-ona oʻz ilovasida tasdiqlaydi.</p>
</main>
</body>
</html>
"""


@require_GET
def pair_page(request, code: str):
    html = PAGE.replace("__SHOWN__", f"{code[:3]} {code[3:]}").replace("__CODE__", code)
    response = HttpResponse(html.replace("__PACKAGE__", settings.ANDROID_CHILD_PACKAGE), content_type="text/html; charset=utf-8")
    # The address holds a pairing code: it is not kept by browsers or proxies and not sent on as a referrer.
    response["Cache-Control"] = "no-store"
    response["Referrer-Policy"] = "no-referrer"
    response["X-Robots-Tag"] = "noindex"
    return response


@require_GET
def asset_links(request):
    """Android's proof that /p/... links belong to the child app (Digital Asset Links).

    Android fetches this file when the app is installed. 404 until a certificate fingerprint is set:
    then the links simply open in the browser, which shows the page above.
    """
    fingerprints = [value.upper() for value in settings.ANDROID_CHILD_CERT_SHA256]
    if not fingerprints:
        raise Http404
    return JsonResponse(
        [
            {
                "relation": ["delegate_permission/common.handle_all_urls"],
                "target": {
                    "namespace": "android_app",
                    "package_name": settings.ANDROID_CHILD_PACKAGE,
                    "sha256_cert_fingerprints": fingerprints,
                },
            }
        ],
        safe=False,
    )
