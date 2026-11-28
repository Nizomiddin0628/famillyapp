"""The two starting plans, as written in the strategy document. Staff can change the limits in the admin."""
from django.db import migrations

PLANS = [
    {
        "code": "free",
        "name": "Free",
        "rank": 0,
        "is_default": True,
        "price_month_uzs": None,
        "price_year_uzs": None,
        "max_children": 1,
        "max_adults": 2,
        "max_devices_per_child": 1,
        "location_history_days": 0,
        "per_app_limits": False,
        "youtube_whitelist": False,
        "geofences": False,
        "ai_photo_check": False,
        "all_parent_lessons": False,
    },
    {
        "code": "premium",
        "name": "Family Premium",
        "rank": 10,
        "is_default": False,
        "price_month_uzs": 19000,
        "price_year_uzs": 149000,
        "max_children": None,
        "max_adults": None,
        "max_devices_per_child": 3,
        "location_history_days": 30,
        "per_app_limits": True,
        "youtube_whitelist": True,
        "geofences": True,
        "ai_photo_check": True,
        "all_parent_lessons": True,
    },
]


def create_plans(apps, schema_editor):
    Plan = apps.get_model("billing", "Plan")
    for fields in PLANS:
        Plan.objects.update_or_create(code=fields["code"], defaults=fields)


class Migration(migrations.Migration):
    dependencies = [("billing", "0001_initial")]

    operations = [migrations.RunPython(create_plans, migrations.RunPython.noop)]
