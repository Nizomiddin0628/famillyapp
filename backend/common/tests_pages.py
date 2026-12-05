from django.test import TestCase, override_settings


class PagesTests(TestCase):
    """The privacy policy and the terms: public pages the app's Profil screen opens."""

    def test_both_pages_open_without_signing_in(self):
        privacy = self.client.get("/privacy/")
        self.assertEqual(privacy.status_code, 200)
        text = privacy.content.decode()
        self.assertIn("Maxfiylik siyosati", text)
        self.assertIn("Birga jamoasi", text)  # no operator named yet
        self.assertIn("Yordam va fikr", text)
        terms = self.client.get("/terms/").content.decode()
        self.assertIn("Foydalanish shartlari", terms)
        self.assertIn('href="/privacy/?lang=uz"', terms)
        for page in (text, terms):
            self.assertNotIn("__", page)  # every placeholder was filled in
            self.assertNotIn("'", page.split("</style>")[1])  # Uzbek letters, no plain apostrophe

    @override_settings(OPERATOR_NAME="Birga <MChJ>", SUPPORT_CONTACT="salom@example.uz")
    def test_operator_and_contact_come_from_the_settings(self):
        text = self.client.get("/privacy/").content.decode()
        self.assertIn("Birga &lt;MChJ&gt;", text)
        self.assertIn("salom@example.uz", text)

    def test_three_languages(self):
        ru = self.client.get("/privacy/?lang=ru").content.decode()
        self.assertIn('<html lang="ru">', ru)
        self.assertIn("Политика конфиденциальности", ru)
        self.assertIn("до 30 дней", ru)  # LOCATION_RETENTION_DAYS, said in Russian
        self.assertIn("через 30 дней", ru)  # ENDED_KINDER_DAYS
        en = self.client.get("/terms/?lang=en").content.decode()
        self.assertIn("Terms of use", en)
        self.assertIn('href="/privacy/?lang=en"', en)
        # No ?lang=: the browser's language, else Uzbek.
        browser = self.client.get("/privacy/", HTTP_ACCEPT_LANGUAGE="en-US,en;q=0.9,ru;q=0.8")
        self.assertIn("Privacy policy", browser.content.decode())
        self.assertEqual(browser["Content-Language"], "en")
        self.assertIn("Maxfiylik siyosati", self.client.get("/privacy/?lang=de", HTTP_ACCEPT_LANGUAGE="de").content.decode())
        for page in (ru, en):
            self.assertNotIn("__", page)

    @override_settings(LOCATION_RETENTION_DAYS=21, KINDER_RETENTION_DAYS=91)
    def test_the_page_says_what_the_settings_keep(self):
        ru = self.client.get("/privacy/?lang=ru").content.decode()
        self.assertIn("до 21 дня", ru)
        self.assertIn("до 91 дня", ru)
        self.assertIn("up to 21 days", self.client.get("/privacy/?lang=en").content.decode())
        self.assertIn("21 kungacha", self.client.get("/privacy/").content.decode())

    def test_only_get(self):
        self.assertEqual(self.client.post("/privacy/").status_code, 405)
