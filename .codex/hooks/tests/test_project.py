"""Validate the project files Codex needs in a fresh checkout."""
import os
from pathlib import Path
import re
import subprocess
import unittest
from urllib.parse import unquote, urlsplit

try:
    import tomllib
except ImportError:  # Older system Python on macOS, CI uses Python 3.11+.
    try:
        from pip._vendor import tomli as tomllib
    except ImportError:
        tomllib = None

ROOT = Path(__file__).resolve().parents[3]
GITHUB_FILES = "https://github.com/IliaVoskoboinikov/Finance-Manager/blob/master/"
ISSUE_TEMPLATE = Path(".github/ISSUE_TEMPLATE/documentation.md")
PR_TEMPLATE = Path(".github/pull_request_template.md")


class ProjectFiles(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        names = subprocess.check_output(
            ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard"],
            cwd=ROOT, text=True,
        ).split("\0")
        cls.files = {
            Path(name): re.sub(
                r"```.*?```", "", (ROOT / name).read_text(encoding="utf-8"), flags=re.DOTALL
            )
            for name in names if name.lower().endswith(".md")
        }

    def test_bilingual_markdown(self):
        files = set(self.files)
        translations = {path for path in files if path.name.endswith(".ru.md")}
        expected = set()
        for english in files - translations:
            russian = english.with_suffix(".ru.md")
            if english == ISSUE_TEMPLATE:
                russian = Path(".github/translations/documentation.ru.md")
            expected.add(russian)
            with self.subTest(source=english):
                self.assertIn(russian, files)
                for source, target in ((english, russian), (russian, english)):
                    text = self.files[source]
                    relative = os.path.relpath(target, source.parent)
                    if source in (Path("README.md"), Path("README.ru.md")):
                        self.assertIn(f'href="{relative}"', text)
                    elif source in (ISSUE_TEMPLATE, PR_TEMPLATE):
                        self.assertIn(f"]({GITHUB_FILES}{target.as_posix()})", text)
                    else:
                        self.assertIn(f"]({relative})", text)
        self.assertEqual(expected, translations)

    def test_readme_localization(self):
        screenshots = {}
        for language, readme, label, guide in (
            ("en", "README.md", "Русский", "docs/chatgpt.ru.md"),
            ("ru", "README.ru.md", "English", "docs/chatgpt.md"),
        ):
            text = self.files[Path(readme)]
            self.assertIn(f"[{label}]({guide})", text)
            paths = re.findall(r'<img src="(docs/screens/[^"]+)"', text)
            self.assertTrue(paths, readme)
            for path in paths:
                self.assertEqual(Path(path).parent, Path("docs/screens") / language)
                self.assertTrue((ROOT / path).is_file(), path)
            screenshots[language] = [Path(path).name for path in paths]
        self.assertEqual(screenshots["en"], screenshots["ru"])

    def test_relative_markdown_links(self):
        for path, text in self.files.items():
            source = ROOT / path
            for link in re.findall(r"\]\(([^ )\n]+)\)", text):
                url = urlsplit(link)
                if url.scheme or url.netloc or not url.path:
                    continue
                with self.subTest(source=path, link=link):
                    target = (source.parent / unquote(url.path)).resolve()
                    self.assertIn(ROOT, [target, *target.parents])
                    self.assertTrue(target.exists(), link)

    @unittest.skipUnless(tomllib, "TOML validation needs Python 3.11+ or tomli")
    def test_roles(self):
        for role in ("architecture-reviewer", "security-reviewer", "coderabbit-triager", "ci-runner"):
            name = "fm-" + role
            config = tomllib.loads((ROOT / ".codex/agents" / (name + ".toml")).read_text())
            self.assertEqual(config["name"], name)
            self.assertTrue(config["description"] and config["developer_instructions"])
            if role != "ci-runner":
                self.assertEqual(config["sandbox_mode"], "read-only")

    def test_skill_names(self):
        for name in ("board", "fm-task", "new-module"):
            skill = (ROOT / ".agents/skills" / name / "SKILL.md").read_text()
            self.assertTrue(skill.startswith("---\nname: " + name + "\ndescription: "))
            self.assertIn("\n---\n", skill)
