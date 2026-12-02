from django.apps import AppConfig
from django.core.checks import register


class AccountsConfig(AppConfig):
    default_auto_field = "django.db.models.BigAutoField"
    name = "accounts"

    def ready(self):
        from .checks import check_test_codes

        register(check_test_codes)
