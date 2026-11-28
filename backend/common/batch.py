def delete_in_batches(queryset, size: int = 5000) -> int:
    """Delete matching rows a few thousand at a time, so a big cleanup never locks a table for long."""
    model = queryset.model
    total = 0
    while True:
        ids = list(queryset.values_list("pk", flat=True)[:size])
        if not ids:
            return total
        model.objects.filter(pk__in=ids).delete()
        total += len(ids)
