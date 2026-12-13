"""Xavfsiz zonalar: the family's places, and the news when a child comes to one or leaves it.

A zone is a circle. Every location a child's phone sends is compared with the family's zones; when
the child's side of a circle changes, the adults get an alert ("Amir maktabga yetdi"). A location is
never exact, so a child standing on the edge must not come and go with every fix: the child is
inside within the radius, outside only beyond the radius and a margin, and in between nothing changes.
"""
from math import asin, cos, radians, sin, sqrt

from django.utils import timezone

from . import alerts
from .models import Alert, Zone, ZonePresence

FREE_ZONES = 2  # home and school on the free plan
MAX_ZONES = 20
MIN_RADIUS_M, MAX_RADIUS_M = 50, 5000
MARGIN_M = 60  # beyond the radius before "left" is said
WORST_ACCURACY_M = 300  # a fix worse than this (the mobile network alone) decides nothing
NEWS_AGE_SECONDS = 20 * 60  # an older location (sent late, after no internet) changes the state without a push


def distance_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    """Metres between two points (haversine)."""
    a = sin(radians(lat2 - lat1) / 2) ** 2 + cos(radians(lat1)) * cos(radians(lat2)) * sin(radians(lon2 - lon1) / 2) ** 2
    return 2 * 6_371_000 * asin(sqrt(a))


def check(child, latitude, longitude, accuracy_m, recorded_at, device=None) -> None:
    """The child is at this place now: update each zone's presence and tell the adults what changed."""
    if accuracy_m is not None and accuracy_m > WORST_ACCURACY_M:
        return
    zones = list(Zone.objects.filter(family_id=child.family_id))
    if not zones:
        return
    states = {p.zone_id: p for p in ZonePresence.objects.filter(child=child, zone__in=zones)}
    margin = max(MARGIN_M, accuracy_m or 0)
    fresh = (timezone.now() - recorded_at).total_seconds() <= NEWS_AGE_SECONDS
    for zone in zones:
        far = distance_m(float(latitude), float(longitude), float(zone.latitude), float(zone.longitude))
        if far <= zone.radius_m:
            inside = True
        elif far > zone.radius_m + margin:
            inside = False
        else:
            continue  # on the edge: as before
        state = states.get(zone.pk)
        if state is None:
            # The first sighting only says where the child is; nobody came or left yet.
            ZonePresence.objects.create(zone=zone, child=child, inside=inside, changed_at=recorded_at)
            continue
        if state.inside == inside or recorded_at <= state.changed_at:
            continue
        state.inside, state.changed_at = inside, recorded_at
        state.save(update_fields=["inside", "changed_at", "updated_at"])
        if fresh:
            alerts.raise_alert(
                child, Alert.Kind.ZONE_ENTER if inside else Alert.Kind.ZONE_EXIT, device=device,
                data={"zone": str(zone.pk), "zone_name": zone.name}, params={"zone": zone.name},
            )


def data(zone: Zone) -> dict:
    here = [
        {"child": p.child_id, "name": p.child.name, "since": p.changed_at}
        for p in zone.presences.all() if p.inside
    ]
    return {
        "id": zone.pk, "name": zone.name, "latitude": float(zone.latitude), "longitude": float(zone.longitude),
        "radius_m": zone.radius_m, "children": sorted(here, key=lambda item: item["name"].lower()),
    }


def changed(family_id) -> None:
    """The family's places changed: every child's phone fetches them again (device/zones/) and
    hands them to Android, which watches their edges (child/Fences.kt)."""
    from django.db import transaction

    from families.models import Child
    from push import services as push

    children = list(Child.objects.filter(family_id=family_id).values_list("pk", flat=True))
    transaction.on_commit(lambda: [push.sync_child(child_id, "zones") for child_id in children])


def for_phone(family_id) -> list:
    """The places as a phone needs them to watch their edges: the centre, the radius, and how far
    outside it "left" begins (the same margin as check(), so the phone wakes where the server decides)."""
    return [
        {"id": z.pk, "latitude": float(z.latitude), "longitude": float(z.longitude), "radius_m": z.radius_m, "exit_m": z.radius_m + MARGIN_M}
        for z in Zone.objects.filter(family_id=family_id)
    ]


def of_family(family_id) -> list:
    return [data(z) for z in Zone.objects.filter(family_id=family_id).prefetch_related("presences__child")]
