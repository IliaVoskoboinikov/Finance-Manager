"""Проверка итогового манифеста офлайн-демо перед подписью."""
import sys
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"


def check(root, code, version):
    app = root.find("application")
    if root.get("package") != "soft.divan.financemanager.demo.public":
        raise ValueError("Unexpected package")
    if root.get(ANDROID + "versionCode") != code or root.get(ANDROID + "versionName") != version:
        raise ValueError("Unexpected version")
    for key in ("allowBackup", "usesCleartextTraffic", "debuggable"):
        if app.get(ANDROID + key, "false" if key == "debuggable" else "") != "false":
            raise ValueError(key)
    for node in root:
        if node.tag.startswith("uses-permission") and node.get(ANDROID + "name") == "android.permission.INTERNET":
            raise ValueError("INTERNET")
    for node in app:
        name = node.get(ANDROID + "name", "")
        if name.endswith(("FirebaseInitProvider", "ChromeTabDataActivity", "PreviewActivity")):
            raise ValueError(name)
        if node.get(ANDROID + "exported") == "true" and not node.get(ANDROID + "permission"):
            if name != "soft.divan.financemanager.presenter.MainActivity":
                raise ValueError(name)


if __name__ == "__main__":
    check(ET.parse(sys.argv[1]).getroot(), sys.argv[2], sys.argv[3])
