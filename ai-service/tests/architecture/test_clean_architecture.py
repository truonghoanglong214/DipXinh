"""AST-based Clean / Hexagonal Architecture guardrail tests for ai-service."""

from __future__ import annotations

import ast
from pathlib import Path

APP_ROOT = Path(__file__).resolve().parents[2] / "app"


def _collect_imports(py_file: Path) -> set[str]:
    tree = ast.parse(py_file.read_text(encoding="utf-8"), filename=str(py_file))
    imports: set[str] = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            for alias in node.names:
                imports.add(alias.name)
        elif isinstance(node, ast.ImportFrom) and node.module:
            imports.add(node.module)
    return imports


def _is_forbidden(imported: str, forbidden_prefixes: tuple[str, ...]) -> bool:
    return any(imported == prefix or imported.startswith(f"{prefix}.") for prefix in forbidden_prefixes)


def test_domain_layer_has_zero_framework_or_outer_layer_imports() -> None:
    domain_dir = APP_ROOT / "domain"
    assert domain_dir.is_dir(), "app/domain directory must exist"
    files = list(domain_dir.rglob("*.py"))
    assert files, "app/domain must contain Python modules"

    forbidden = (
        "fastapi",
        "starlette",
        "httpx",
        "pydantic",
        "pydantic_settings",
        "uvicorn",
        "app.application",
        "app.infrastructure",
        "app.presentation",
    )
    violations: list[str] = []
    for f in files:
        for imp in _collect_imports(f):
            if _is_forbidden(imp, forbidden):
                violations.append(f"{f.relative_to(APP_ROOT)} imports forbidden module '{imp}'")
    assert not violations, "\n".join(violations)


def test_application_layer_depends_only_on_domain_and_ports() -> None:
    app_dir = APP_ROOT / "application"
    assert app_dir.is_dir(), "app/application directory must exist"
    files = list(app_dir.rglob("*.py"))
    assert files, "app/application must contain Python modules"

    forbidden = (
        "fastapi",
        "starlette",
        "httpx",
        "pydantic",
        "pydantic_settings",
        "uvicorn",
        "app.infrastructure",
        "app.presentation",
    )
    violations: list[str] = []
    for f in files:
        for imp in _collect_imports(f):
            if _is_forbidden(imp, forbidden):
                violations.append(f"{f.relative_to(APP_ROOT)} imports forbidden module '{imp}'")
    assert not violations, "\n".join(violations)
