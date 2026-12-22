"""Validate the project files Codex needs in a fresh checkout."""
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


class ProjectFiles(unittest.TestCase):
    def test_relative_markdown_links(self):
        paths = subprocess.check_output(
            ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard"],
            cwd=ROOT, text=True,
        ).split("\0")
        for path in paths:
            source = ROOT / path
            if source.suffix.lower() != ".md" or not source.is_file():
                continue
            for link in re.findall(r"\]\(([^ )\n]+)\)", source.read_text(encoding="utf-8")):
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
