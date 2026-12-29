from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from update_aalekh_graph import publish


class AalekhGraphTest(unittest.TestCase):
    def test_regeneration_keeps_both_switches_and_updates_the_diagram(self):
        with TemporaryDirectory() as directory:
            root = Path(directory)
            report = root / "report.md"
            destination = root / "graphs"
            for edge in ("app --> core", "app --> sync"):
                diagram = f"```mermaid\ngraph TD\n  {edge}\n```"
                report.write_text(f"# Report\n\n{diagram}\n", encoding="utf-8")
                publish(report, destination)
                english = (destination / "graph.md").read_text(encoding="utf-8")
                russian = (destination / "graph.ru.md").read_text(encoding="utf-8")
                self.assertIn("[Русский](graph.ru.md)", english)
                self.assertIn("[English](graph.md)", russian)
                self.assertEqual(english.split("\n\n")[-1].strip(), diagram)
                self.assertEqual(russian.split("\n\n")[-1].strip(), diagram)
