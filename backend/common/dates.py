"""Dates in the family's own time zone.

"Today" for a child is the calendar day where the family lives, not the server's day (the server
runs in UTC). A task done at 00:30 in Tashkent belongs to that new day, though in UTC it is still
the evening before.
"""
import zoneinfo
from datetime import date, datetime, time, timedelta

from django.utils import timezone


def family_zone(family) -> zoneinfo.ZoneInfo:
    try:
        return zoneinfo.ZoneInfo(family.timezone)
    except (zoneinfo.ZoneInfoNotFoundError, ValueError):
        return zoneinfo.ZoneInfo("Asia/Tashkent")


def family_today(family, now: datetime | None = None) -> date:
    return (now or timezone.now()).astimezone(family_zone(family)).date()


def day_bounds(family, day: date) -> tuple[datetime, datetime]:
    """Start and end (exclusive) of a family's calendar day, as aware datetimes."""
    zone = family_zone(family)
    start = datetime.combine(day, time.min, tzinfo=zone)
    return start, start + timedelta(days=1)
