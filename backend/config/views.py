from django.db import connection
from django.http import JsonResponse


def health(request):
    """Liveness and database check for monitoring and for the deploy script."""
    try:
        connection.ensure_connection()
        database = True
    except Exception:
        database = False
    return JsonResponse({"status": "ok" if database else "degraded", "database": database}, status=200 if database else 503)
