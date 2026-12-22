"""Exercise the actual project launchers, without invoking GitHub or Gradle."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[3]
HOOKS = json.loads((ROOT / ".codex/hooks.json").read_text())["hooks"]


class ProjectHooks(unittest.TestCase):
    def invoke(self, command="", mode="work", tool="Bash", event="PreToolUse", **fields):
        group, = HOOKS[event]
        self.assertRegex(tool, group.get("matcher", ".*"))
        handler, = group["hooks"]
        data = dict(hook_event_name=event, tool_name=tool, tool_input={"command": command},
                    cwd=fields.pop("cwd", str(ROOT / "docs")), **fields)
        return subprocess.run(handler["command"], shell=True, cwd=data["cwd"],
                              env=dict(os.environ, FM_CODEX_MODE=mode), input=json.dumps(data),
                              capture_output=True, text=True, timeout=10)

    def test_allowed(self):
        for mode, command in [("work", "./gradlew test"), ("review", "git diff HEAD"),
                              ("triage", "gh pr view 342"), ("work", "git log --grep push")]:
            result = self.invoke(command, mode)
            self.assertEqual((result.returncode, result.stdout), (0, ""), result.stderr)

    def test_blocked(self):
        for mode, command in [
            ("work", "git -C . push"), ("work", "git reset --hard"),
            ("work", "git rebase master"), ("work", "bash -lc 'git commit'"),
            ("work", "gh -R O/R pr create"), ("work", "gh pr merge"),
            ("work", "cat local.properties"), ("work", "head app/google-''services.json"),
            ("work", "cat release.jks"), ("review", "./gradlew check"),
            ("triage", "gh api -X POST repos/O/R/issues"), ("bad-mode", "git diff"),
        ]:
            with self.subTest(command=command):
                self.assertEqual(self.invoke(command, mode).returncode, 2)

    def test_non_shell(self):
        for tool in ("apply_patch", "mcp__github__create_issue"):
            self.assertEqual(self.invoke("change", "review", tool).returncode, 2)
        self.assertEqual(self.invoke("change", "work", "apply_patch").returncode, 0)

    def test_stop_does_not_format_in_review_or_plan(self):
        for mode, permission in [("review", "default"), ("triage", "default"), ("work", "plan")]:
            result = self.invoke(mode=mode, event="Stop", permission_mode=permission)
            self.assertEqual((result.returncode, result.stdout), (0, ""), result.stderr)

    def test_stop_with_fake_gradle(self):
        with tempfile.TemporaryDirectory() as directory:
            repo = Path(directory)
            subprocess.run(["git", "init", "-q"], cwd=repo, check=True)
            shutil.copytree(ROOT / ".codex/hooks", repo / ".codex/hooks")
            (repo / "core/demo/src").mkdir(parents=True)
            (repo / "core/demo/src/A.kt").touch()
            wrapper = repo / "gradlew"
            wrapper.write_text('#!/bin/sh\necho "$@" >> calls\nexit 1\n')
            wrapper.chmod(0o700)
            handler = HOOKS["Stop"][0]["hooks"][0]
            for payload in ("{", "{}", "[]", '{"hook_event_name":"Stop"}'):
                result = subprocess.run(handler["command"], shell=True, cwd=repo,
                                        input=payload, text=True, capture_output=True, timeout=10)
                self.assertFalse((repo / "calls").exists())
                self.assertIn("systemMessage", json.loads(result.stdout))
            for retry in (False, True):
                result = self.invoke(event="Stop", cwd=directory, stop_hook_active=retry)
                response = json.loads(result.stdout)
                self.assertEqual(response.get("decision"), None if retry else "block")
                self.assertIn("detekt", response.get("systemMessage" if retry else "reason", ""))
            calls = (repo / "calls").read_text().splitlines()
            self.assertIn(":core:demo:ktlintFormat", calls[0])
            self.assertIn(":core:demo:ktlintCheck detekt", calls[1])
