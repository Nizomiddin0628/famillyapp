from django.db import models

from .ids import uuid7


class BaseModel(models.Model):
    """Time-ordered UUID keys let the apps create records offline and keep the index compact.

    updated_at is not indexed on its own: sync queries filter by family or child first, and those
    tables get composite indexes where sync needs them.
    """

    id = models.UUIDField(primary_key=True, default=uuid7, editable=False)
    created_at = models.DateTimeField(auto_now_add=True)
    updated_at = models.DateTimeField(auto_now=True)

    class Meta:
        abstract = True
