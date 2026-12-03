"""Settings mistakes that would otherwise go unnoticed. The deploy script's migrate step prints them."""

from django.conf import settings
from django.core.checks import Warning

from .services import parse_test_code


def check_test_codes(app_configs=None, **kwargs):
    """Every OTP_TEST_CODES entry must be number:6 digits; a wrong one is left out without a word."""
    problems = []
    for entry in settings.OTP_TEST_CODES:
        if parse_test_code(entry) is None:
            number = entry.partition(":")[0].strip() or "(empty)"
            # The code itself is not repeated here: it is a password for that number.
            problems.append(
                Warning(
                    f"OTP_TEST_CODES: the entry for {number} is not number:6 digits, so it is left out.",
                    hint="Set it again with deploy/set-test-code.sh, which writes the line in the right form.",
                    id="accounts.W001",
                )
            )
    return problems
