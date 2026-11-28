"""Keep the cached plans right when rows change through the admin or any other save."""
from django.db.models.signals import post_delete, post_save
from django.dispatch import receiver

from . import services
from .models import Plan, Subscription


@receiver([post_save, post_delete], sender=Subscription)
def subscription_changed(sender, instance, **kwargs):
    services.forget_family(instance.family_id)


@receiver([post_save, post_delete], sender=Plan)
def plan_changed(sender, instance, **kwargs):
    services.forget_all_families()
