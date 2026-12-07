"""The page behind a teacher's group QR code: https://<host>/k/<code>."""

from django.test import TestCase, override_settings


class JoinPageTests(TestCase):
    def test_the_page_shows_the_code_and_opens_the_app(self):
        with self.assertNumQueries(0):  # the code is not looked up: the page is no oracle for guessing
            page = self.client.get("/k/ABC234")
        self.assertEqual(page.status_code, 200)
        html = page.content.decode()
        self.assertIn("ABC 234", html)
        self.assertIn('href="intent://kinder/ABC234#Intent;scheme=famillyapp;package=uz.famillyapp.app;end"', html)
        self.assertNotIn("__", html)
        self.assertEqual(page["Cache-Control"], "no-store")
        self.assertEqual(page["Referrer-Policy"], "no-referrer")
        self.assertEqual(self.client.get("/k/ABC234/").status_code, 200)

    def test_only_group_letters_are_a_code(self):
        for path in ("/k/ABC23", "/k/ABC2345", "/k/abc234", "/k/ABCO10", "/k/ABCI23", "/k/", "/k/ABC234/x", "/k/<b>ABC"):
            self.assertEqual(self.client.get(path).status_code, 404, path)
        self.assertEqual(self.client.post("/k/ABC234").status_code, 405)

    @override_settings(ANDROID_APP_PACKAGE="uz.birga.bola")
    def test_the_package_comes_from_the_settings(self):
        self.assertIn("package=uz.birga.bola;", self.client.get("/k/ABC234").content.decode())
