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
        self.assertIn('href="/privacy/"', terms)
        for page in (text, terms):
            self.assertNotIn("__", page)  # every placeholder was filled in
            self.assertNotIn("'", page.split("</style>")[1])  # Uzbek letters, no plain apostrophe

    @override_settings(OPERATOR_NAME="Birga <MChJ>", SUPPORT_CONTACT="salom@example.uz")
    def test_operator_and_contact_come_from_the_settings(self):
        text = self.client.get("/privacy/").content.decode()
        self.assertIn("Birga &lt;MChJ&gt;", text)
        self.assertIn("salom@example.uz", text)

    def test_only_get(self):
        self.assertEqual(self.client.post("/privacy/").status_code, 405)
