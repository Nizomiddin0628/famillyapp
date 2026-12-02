"""The page behind the pairing QR code, and the file that lets Android open its links in the child app."""

from django.test import TestCase, override_settings

FINGERPRINT = "ab:cd:" + ":".join(["12"] * 30)


class PairPageTests(TestCase):
    def test_the_page_shows_the_code_and_opens_the_app(self):
        with self.assertNumQueries(0):  # the code is not looked up: the page is no oracle for guessing
            page = self.client.get("/p/042917")
        self.assertEqual(page.status_code, 200)
        self.assertTrue(page["Content-Type"].startswith("text/html"))
        html = page.content.decode()
        self.assertIn("042 917", html)
        # The button: the child app's own address, in the form Android browsers open from a tap.
        self.assertIn('href="intent://pair/042917#Intent;scheme=famillyapp;package=uz.famillyapp.child;end"', html)
        self.assertNotIn("__", html)
        self.assertEqual(page["Cache-Control"], "no-store")
        self.assertEqual(page["Referrer-Policy"], "no-referrer")
        self.assertEqual(self.client.get("/p/042917/").status_code, 200)

    def test_only_six_digits_are_a_code(self):
        for path in ("/p/12345", "/p/1234567", "/p/abcdef", "/p/12345a", "/p/١٢٣٤٥٦", "/p/", "/p/123456/x", "/p/<b>123"):
            self.assertEqual(self.client.get(path).status_code, 404, path)
        self.assertEqual(self.client.post("/p/123456").status_code, 405)

    @override_settings(ANDROID_CHILD_PACKAGE="uz.birga.bola")
    def test_the_package_comes_from_the_settings(self):
        self.assertIn("package=uz.birga.bola;", self.client.get("/p/123456").content.decode())

    def test_app_links(self):
        # No fingerprint yet: no file, and the links open in the browser.
        self.assertEqual(self.client.get("/.well-known/assetlinks.json").status_code, 404)
        with override_settings(ANDROID_CHILD_CERT_SHA256=[FINGERPRINT]):
            answer = self.client.get("/.well-known/assetlinks.json")
        self.assertEqual(answer.status_code, 200)
        self.assertEqual(answer["Content-Type"], "application/json")
        (statement,) = answer.json()
        self.assertEqual(statement["relation"], ["delegate_permission/common.handle_all_urls"])
        self.assertEqual(statement["target"]["namespace"], "android_app")
        self.assertEqual(statement["target"]["package_name"], "uz.famillyapp.child")
        self.assertEqual(statement["target"]["sha256_cert_fingerprints"], [FINGERPRINT.upper()])
