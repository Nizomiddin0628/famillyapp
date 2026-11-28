import uuid

from django.db import models


class BaseModel(models.Model):
    """UUID keys let the apps create records offline; updated_at drives "changed since" sync."""

    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    created_at = models.DateTimeField(auto_now_add=True)
    updated_at = models.DateTimeField(auto_now=True, db_index=True)

    class Meta:
        abstract = True
