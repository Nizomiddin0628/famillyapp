""""Hozir yangilash": a parent asks where the child's phone is now.

The ask goes by push at once. A phone that push cannot reach (no Firebase yet, or its token is
gone) still learns of it: for three minutes every answer to its rules check (about every two
minutes), heartbeat and upload of locations carries the X-Locate header with the ask's number; the
phone answers each number once.

Since 0.12.2 the answer is not one place but about a minute of them, one every ten seconds, and
the parents' app asks again every 35 seconds while the child's page is open: the adult sees the
child move, and the phone does this only while somebody is looking.
"""
import time

from django.core.cache import cache

HEADER = "X-Locate"
KEEP_SECONDS = 180


def _key(child_id) -> str:
    return f"locate-wanted:{child_id}"


def ask(child_id) -> str:
    asked = str(int(time.time() * 1000))
    cache.set(_key(child_id), asked, KEEP_SECONDS)
    return asked


def mark(response, child_id):
    """Adds the header to a phone's answer while its child's ask is fresh."""
    asked = cache.get(_key(child_id))
    if asked:
        response[HEADER] = asked
    return response
