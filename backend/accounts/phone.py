import re

from django.conf import settings


def normalize_phone(raw: str) -> str:
    """Return the number in E.164 form (+998901234567). Raises ValueError when it cannot be a phone number.

    A bare 9-digit number is treated as local and gets DEFAULT_PHONE_COUNTRY_CODE.
    """
    digits = re.sub(r"\D", "", raw or "")
    if digits.startswith("00"):
        digits = digits[2:]
    if len(digits) == 9:
        digits = settings.DEFAULT_PHONE_COUNTRY_CODE + digits
    if not 10 <= len(digits) <= 15:
        raise ValueError("Not a valid phone number.")
    if digits.startswith("998") and len(digits) != 12:
        raise ValueError("An Uzbek number has 9 digits after +998.")
    return f"+{digits}"
