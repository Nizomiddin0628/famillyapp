"""Task photos: the child's phone uploads one, the parent looks at it, and it is gone after 7 days.

Only Django's storage API is used, so moving to Cloudflare R2 later is a settings change. Photos are
never served from a public address: the parent app fetches them through an endpoint that checks
the family first.
"""
import logging
import os
import re
from datetime import timedelta

from django.conf import settings
from django.core.files.storage import FileSystemStorage, default_storage
from django.utils import timezone
from rest_framework import status

from common.ids import uuid7
from config.errors import ApiError

# The first bytes of each accepted picture type. Checking them needs no image library and stops
# anything that is not a picture (scripts, archives) from being stored.
_SIGNATURES = {
    "jpg": (b"\xff\xd8\xff",),
    "png": (b"\x89PNG\r\n\x1a\n",),
}
CONTENT_TYPES = {"jpg": "image/jpeg", "png": "image/png", "webp": "image/webp"}
# The only shape a key ever has: tasks/<child id>/<32 hex digits>.<kind>. A key comes back from the
# child's phone, so anything else (a folder, a path with dots) is refused before it touches the disk.
_KEY = re.compile(r"tasks/([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})/[0-9a-f]{32}\.(?:jpg|png|webp)")

log = logging.getLogger(__name__)


def _kind(head: bytes) -> str | None:
    for kind, signatures in _SIGNATURES.items():
        if head.startswith(signatures):
            return kind
    if head[:4] == b"RIFF" and head[8:12] == b"WEBP":
        return "webp"
    return None


def prefix_for(child_id) -> str:
    return f"tasks/{child_id}/"


def save_photo(child_id, upload) -> str:
    """Store an uploaded picture and return its key."""
    if upload.size > settings.TASK_PHOTO_MAX_BYTES:
        raise ApiError(
            "photo_too_large",
            "The photo is too large.",
            status.HTTP_413_REQUEST_ENTITY_TOO_LARGE,
            max_bytes=settings.TASK_PHOTO_MAX_BYTES,
        )
    upload.seek(0)
    kind = _kind(upload.read(12))
    upload.seek(0)
    if kind is None:
        raise ApiError("invalid_photo", "Only JPEG, PNG or WebP pictures are accepted.")
    return default_storage.save(f"{prefix_for(child_id)}{uuid7().hex}.{kind}", upload)


def is_key(key: str) -> bool:
    return bool(key) and _KEY.fullmatch(key) is not None


def belongs_to(key: str, child_id) -> bool:
    """An uploaded photo of this child that is still in storage."""
    match = _KEY.fullmatch(key or "")
    return match is not None and match.group(1) == str(child_id) and default_storage.exists(key)


def open_photo(key: str):
    """The stored file, or None when it is gone (or the key is not a photo key at all)."""
    if not is_key(key):
        return None
    try:
        return default_storage.open(key, "rb")
    except OSError:
        return None


def content_type(key: str) -> str:
    return CONTENT_TYPES.get(key.rsplit(".", 1)[-1], "application/octet-stream")


def delete(key: str) -> None:
    """Remove one photo. Never raises: a file that will not go is left to the hourly sweep (or the
    bucket's lifecycle rule), so one bad key cannot stop a cleanup run or undo a request."""
    if not is_key(key):
        return
    try:
        default_storage.delete(key)
    except Exception:
        log.exception("could not delete the task photo %s", key)


def delete_all_of(child_id) -> int:
    """Remove every stored photo of a child, handed in or not (the child or the family is being deleted)."""
    prefix = prefix_for(child_id)
    try:
        _folders, files = default_storage.listdir(prefix)
    except (FileNotFoundError, NotADirectoryError):
        return 0
    except Exception:
        log.exception("could not list the task photos of child %s", child_id)
        return 0
    for name in files:
        delete(prefix + name)
    return len(files)


def sweep_old_files(now=None) -> int:
    """Delete stored files older than the retention period, including uploads never handed in.

    For R2 a bucket lifecycle rule does this; on a plain disk this walk does.
    """
    if not isinstance(default_storage, FileSystemStorage):
        return 0
    root = os.path.join(default_storage.location, "tasks")
    if not os.path.isdir(root):
        return 0
    cutoff = ((now or timezone.now()) - timedelta(days=settings.TASK_PHOTO_RETENTION_DAYS)).timestamp()
    removed = 0
    for folder, _dirs, files in os.walk(root):
        for name in files:
            path = os.path.join(folder, name)
            try:
                if os.path.getmtime(path) < cutoff:
                    os.remove(path)
                    removed += 1
            except FileNotFoundError:
                pass
        if folder != root and not os.listdir(folder):
            try:
                os.rmdir(folder)
            except OSError:
                pass
    return removed
