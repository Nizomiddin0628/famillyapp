"""The page of a teacher who has no app: /t/<token>/, the link in each SMS. The token in the
address is the key (24 random characters, one per child and teacher): the teacher sees the child's
standing notes and the last week's notes, marks them seen and writes an answer."""
from datetime import timedelta

from django.core.cache import cache
from django.http import HttpResponse, HttpResponseRedirect
from django.utils import timezone
from django.utils.html import escape
from django.views.decorators.csrf import csrf_exempt

from . import services
from .models import Enrollment, Reply
from .texts import kind_name, t

STYLE = """body{font-family:system-ui,sans-serif;margin:0;background:#EEF0FB;color:#121735}
main{max-width:560px;margin:0 auto;padding:20px 16px 40px}h1{font-size:22px;margin:8px 0 4px}
.sub{color:#5C6278;font-size:14px;margin-bottom:16px}.card{background:#fff;border-radius:18px;padding:14px 16px;margin:10px 0}
.k{font-size:13px;font-weight:700;color:#2B45D9;text-transform:uppercase;letter-spacing:.02em}.when{color:#5C6278;font-size:13px}
.always{background:#FFF4DE}button{background:#2B45D9;color:#fff;border:0;border-radius:12px;padding:10px 16px;font-size:15px;font-weight:600}
textarea{width:100%;box-sizing:border-box;border:1px solid #DCE0F2;border-radius:12px;padding:10px;font:inherit;min-height:90px}
.ok{background:#E2F6EE;border-radius:12px;padding:10px 14px}.me{background:#DDE3FF}"""


def _page(title: str, body: str, lang: str, status: int = 200) -> HttpResponse:
    html = (f'<!doctype html><html lang="{lang}"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">'
            f'<meta name="robots" content="noindex"><title>{escape(title)}</title><style>{STYLE}</style></head><body><main>{body}</main></body></html>')
    return HttpResponse(html, status=status, content_type="text/html; charset=utf-8")


@csrf_exempt
def teacher_page(request, token):
    enrollment = Enrollment.objects.select_related("child", "requested_by").filter(
        contact_token=token, status=Enrollment.Status.ACTIVE, group__isnull=True,
    ).first()
    if enrollment is None:
        return _page("Birga", f"<p>{escape(t('page_gone', 'uz'))}</p>", "uz", 404)
    parent = enrollment.requested_by
    lang = parent.language if parent else "uz"
    if request.method == "POST":
        if request.POST.get("action") == "seen":
            note = enrollment.notes.filter(pk=request.POST.get("note", "")).first() if _is_uuid(request.POST.get("note", "")) else None
            if note is not None and note.seen_at is None:
                note.seen_at = timezone.now()
                note.save(update_fields=["seen_at", "updated_at"])
        elif request.POST.get("action") == "reply":
            text = (request.POST.get("text") or "").strip()[:500]
            if text and cache.add(f"kinder-page-reply:{token}", 1, 10):  # one answer in 10 seconds
                Reply.objects.create(enrollment=enrollment, by_teacher=True, text=text)
                services.notify_family(enrollment, "kinder_reply", {"teacher": enrollment.contact_name, "text": text[:300]})
                return HttpResponseRedirect(request.path + "?sent=1")
        return HttpResponseRedirect(request.path)

    child = escape(enrollment.child.name)
    parts = [f"<h1>{escape(t('page_title', lang, child=enrollment.child.name))}</h1>",
             f"<div class='sub'>{escape(t('page_from', lang, parent=(parent.full_name or parent.phone) if parent else ''))}</div>"]
    if request.GET.get("sent"):
        parts.append(f"<div class='ok'>{escape(t('page_sent', lang))}</div>")
    standing = list(enrollment.standing.order_by("created_at"))
    if standing:
        parts.append(f"<div class='card always'><div class='k'>{escape(t('page_always', lang))}</div>")
        parts += [f"<p>{escape(s.text)}</p>" for s in standing]
        parts.append("</div>")
    parts.append(f"<h2>{escape(t('page_notes', lang))}</h2>")
    since = timezone.now() - timedelta(days=7)
    items = [("note", n.created_at, n) for n in enrollment.notes.filter(created_at__gte=since)]
    items += [("reply", r.created_at, r) for r in enrollment.replies.filter(created_at__gte=since)]
    items.sort(key=lambda item: item[1], reverse=True)
    if not items:
        parts.append(f"<p>{escape(t('page_none', lang))}</p>")
    for kind, at, obj in items:
        when = at.astimezone(services.ZONE).strftime("%d.%m %H:%M")
        if kind == "note":
            seen = (f"<div class='when'>{escape(t('page_seen_at', lang, time=services.clock(obj.seen_at)))}</div>" if obj.seen_at else
                    f"<form method='post'><input type='hidden' name='action' value='seen'><input type='hidden' name='note' value='{obj.pk}'>"
                    f"<button>{escape(t('page_seen', lang))}</button></form>")
            parts.append(f"<div class='card'><div class='k'>{escape(kind_name(obj.kind, lang))}</div>"
                         f"<p>{escape(services.note_text(obj, lang))}</p><div class='when'>{when}</div>{seen}</div>")
        else:
            mine = " me" if obj.by_teacher else ""
            parts.append(f"<div class='card{mine}'><p>{escape(obj.text)}</p><div class='when'>{escape(obj.author_name)} · {when}</div></div>")
    parts.append(f"<div class='card'><form method='post'><input type='hidden' name='action' value='reply'>"
                 f"<p class='k'>{escape(t('page_reply', lang))}</p><textarea name='text' maxlength='500' required></textarea>"
                 f"<p><button>{escape(t('page_send', lang))}</button></p></form></div>")
    parts.append(f"<p class='sub'>{escape(t('page_app', lang))}</p>")
    return _page(t("page_title", lang, child=enrollment.child.name), "".join(parts).replace("{child}", child), lang)


def _is_uuid(value: str) -> bool:
    import uuid

    try:
        uuid.UUID(value)
        return True
    except ValueError:
        return False
