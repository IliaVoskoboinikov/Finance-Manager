"""Publish both Markdown versions from one Aalekh Mermaid report."""
from pathlib import Path


def publish(report: Path, destination: Path) -> None:
    text = report.read_text(encoding="utf-8")
    start = text.index("```mermaid")
    end = text.index("```", start + len("```mermaid"))
    diagram = text[start:end + 3]
    destination.mkdir(parents=True, exist_ok=True)
    for name, title, switch in (
        ("graph.md", "FinanceManager module graph", "**English** · [Русский](graph.ru.md)"),
        ("graph.ru.md", "Граф модулей FinanceManager", "[English](graph.md) · **Русский**"),
    ):
        (destination / name).write_text(
            f"# {title}\n\n{switch}\n\n{diagram}\n", encoding="utf-8"
        )


if __name__ == "__main__":
    root = Path(__file__).resolve().parents[2]
    publish(root / "build/reports/aalekh/aalekh-graph.md", root / "docs/graphs/aalekh")
