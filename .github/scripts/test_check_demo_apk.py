import unittest
import xml.etree.ElementTree as ET

from check_demo_apk import ANDROID, check


class DemoManifestTest(unittest.TestCase):
    def setUp(self):
        self.root = ET.fromstring('''<manifest xmlns:android="http://schemas.android.com/apk/res/android"
            package="soft.divan.financemanager.demo.public" android:versionCode="3002" android:versionName="0.3.0">
            <application android:allowBackup="false" android:usesCleartextTraffic="false">
                <activity android:name="soft.divan.financemanager.presenter.MainActivity" android:exported="true"/>
            </application>
        </manifest>''')

    def test_isolated_package(self):
        check(self.root, "3002", "0.3.0")
        self.root.set("package", "soft.divan.financemanager.demo")
        with self.assertRaises(ValueError):
            check(self.root, "3002", "0.3.0")

    def test_rejects_network_and_debugging(self):
        permission = ET.SubElement(self.root, "uses-permission", {ANDROID + "name": "android.permission.INTERNET"})
        with self.assertRaises(ValueError):
            check(self.root, "3002", "0.3.0")
        self.root.remove(permission)
        self.root.find("application").set(ANDROID + "debuggable", "true")
        with self.assertRaises(ValueError):
            check(self.root, "3002", "0.3.0")
