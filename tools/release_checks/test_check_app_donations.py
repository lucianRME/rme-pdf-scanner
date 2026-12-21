import unittest, zipfile, tempfile
from pathlib import Path
from check_app_donations import scan, CHUNK

class CheckDonationTest(unittest.TestCase):
    def probe(self, entry, value):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d)/'app.zip'
            with zipfile.ZipFile(p, 'w') as f:
                f.writestr('AndroidManifest.xml',b'manifest')
                f.writestr(entry,value)
            return scan(p)

    def test_allowed(self):
        self.assertFalse(self.probe('assets/ocr/words.txt',b'donate\ndonation\n'))
        self.assertFalse(self.probe('classes.dex',b'https://github.com/lucianRME/rme-pdf-scanner https://synapseworks.org/support/'))

    def test_forbidden(self):
        for entry,text in [('base/dex/classes2.dex','https://github.com/sponsors/lucianRME'),
                           ('base/resources.pb','donation_title'),('resources.arsc','more_donate_title'),
                           ('assets/page.htm','https://synapseworks.org/ro/donate/'),
                           ('base/assets/link','https://revolut.me/lirimie'),('res/raw/page','PayPal.Me/LucianIrimie')]:
            for enc in ('utf-8','utf-16le'):
                with self.subTest(entry=entry,enc=enc):
                    self.assertTrue(self.probe(entry,b'x'*(CHUNK-5)+text.encode(enc)))

if __name__=='__main__':
    unittest.main()
