"""WhatAnime 的 Google Play 发布元数据工具，要求 Python 3.11+。"""

import argparse
from datetime import datetime, timedelta, timezone
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tomllib


HEADINGS = {
    "zh-CN": re.compile(r"【(?:新增|修复|优化)】"),
    "zh-TW": re.compile(r"【(?:修復|優化)】"),
    "en-US": re.compile(r"【(?:Added|Fixed|Improved)】"),
}
MARKER = re.compile(r"\s*<!--\s*(?i:lang):\s*(.*?)\s*-->\s*")


def reject_constant(_: str) -> None:
    # Python 默认接受 NaN 和 Infinity，标准 JSON 不允许这些值。
    raise ValueError


def validate_service_account(args: argparse.Namespace) -> None:
    if not re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*", args.env):
        raise ValueError("Invalid environment variable name.")
    raw = os.environ.get(args.env, "")
    if not raw.strip():
        raise ValueError("Missing service account JSON.")
    try:
        account = json.loads(raw, parse_constant=reject_constant)
    except (ValueError, RecursionError):
        raise ValueError("Invalid service account JSON.") from None
    if not isinstance(account, dict):
        raise ValueError("Service account JSON must be an object.")
    if account.get("type") != "service_account":
        raise ValueError("Invalid service account type.")
    for key in ("client_email", "private_key"):
        value = account.get(key)
        if not isinstance(value, str) or not value.strip():
            raise ValueError(f"Missing or invalid service account field: {key}.")


def internal_release_name(args: argparse.Namespace) -> None:
    with args.versions_toml.open("rb") as source:
        versions = tomllib.load(source).get("versions")
    version = versions.get("app-version") if isinstance(versions, dict) else None
    if not isinstance(version, str) or not version.strip():
        raise ValueError("Expected a non-empty versions.app-version string.")

    code = args.version_code
    if code is None:
        count = subprocess.run(
            ["git", "rev-list", "HEAD", "--count"], check=True, capture_output=True, text=True
        )
        code = int(count.stdout.strip())
    if code <= 0:
        raise ValueError("Version code must be a positive integer.")

    timestamp = args.timestamp
    if timestamp is None:
        timestamp = datetime.now(timezone(timedelta(hours=8))).strftime("%Y-%m-%d %H:%M:%S")
    if not timestamp.strip() or any(c in version or c in timestamp for c in "\r\n"):
        raise ValueError("Release metadata must be a single non-empty line.")
    name = f"{version.strip()} ({code}) · CI {timestamp.strip()}"
    if args.github_output is not None:
        with args.github_output.open("a", encoding="utf-8", newline="\n") as output:
            output.write(f"name={name}\n")
    print(name)


def parse_notes(text: str) -> dict[str, str]:
    text = text.strip()
    if not text:
        raise ValueError("Release notes cannot be empty.")
    lines = text.split("\n")
    explicit = any(MARKER.fullmatch(line) for line in lines)
    blocks: dict[str, list[str]] = {}
    current = None
    for line in lines:
        if explicit:
            marker = MARKER.fullmatch(line)
            if marker:
                locale = marker.group(1)
                if locale not in HEADINGS:
                    raise ValueError(f"Unsupported locale: {locale}")
                if locale in blocks:
                    raise ValueError(f"Duplicate locale: {locale}")
                current = locale
                blocks[current] = []
                continue
        else:
            for locale, heading in HEADINGS.items():
                if heading.fullmatch(line.strip()):
                    if locale != current and locale in blocks:
                        raise ValueError(f"Repeated locale {locale}. Use explicit language markers.")
                    current = locale
                    blocks.setdefault(current, [])
                    break

        if current is None:
            if explicit:
                raise ValueError("Unexpected text before the first language marker.")
            raise ValueError("Release notes must start with a supported heading.")
        blocks[current].append(line)
    return {locale: "\n".join(block).strip() for locale, block in blocks.items()}


def write_notes(directory: Path, notes: dict[str, str]) -> None:
    # 先在同一文件系统写完所有文件，再整体替换目录，失败时恢复旧目录。
    directory.parent.mkdir(parents=True, exist_ok=True)
    stage = directory.with_name(f".{directory.name}-{os.urandom(8).hex()}")
    stage.mkdir(mode=0o700)
    previous = stage / "previous"
    installed = False
    try:
        ready = stage / "ready"
        ready.mkdir()
        for locale, content in notes.items():
            (ready / f"whatsnew-{locale}").write_text(content, encoding="utf-8", newline="\n")
        if directory.exists():
            directory.rename(previous)
        try:
            ready.rename(directory)
            installed = True
        except OSError:
            if previous.exists():
                previous.rename(directory)
            raise
    finally:
        # 回滚本身失败时保留旧数据，避免在清理时误删。
        if installed or not previous.exists():
            shutil.rmtree(stage)


def prepare_whatsnew(args: argparse.Namespace) -> None:
    if args.max_length <= 0:
        raise ValueError("Max length must be a positive integer.")
    # 文本模式通用换行会把 CRLF 和单独的 CR 统一转换成 LF。
    notes = parse_notes(args.input.read_text(encoding="utf-8-sig"))
    for locale, content in notes.items():
        if not content:
            raise ValueError(f"Empty release notes for {locale}.")
        if len(content) > args.max_length:
            raise ValueError(f"{locale}: {len(content)} characters exceed the limit of {args.max_length}.")

    target = args.output_dir.resolve()
    if (
        args.output_dir.is_symlink()
        or target == target.parent
        or target == Path.home().resolve()
        or Path.cwd().is_relative_to(target)
        or Path(__file__).resolve().is_relative_to(target)
        or args.input.resolve().is_relative_to(target)
        or ".git" in target.parts
        or (target / ".git").exists()
        or (target.exists() and not target.is_dir())
    ):
        raise ValueError("Unsafe output directory. Use a dedicated directory for release notes.")
    write_notes(target, notes)


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="Prepare Google Play release metadata.")
    commands = parser.add_subparsers(required=True)
    validate = commands.add_parser("validate-service-account")
    validate.add_argument("--env", required=True)
    validate.set_defaults(run=validate_service_account)

    release = commands.add_parser("internal-release-name")
    release.add_argument("--versions-toml", type=Path, default=Path("gradle/libs.versions.toml"))
    release.add_argument("--version-code", type=int)
    release.add_argument("--timestamp")
    release.add_argument("--github-output", type=Path)
    release.set_defaults(run=internal_release_name)

    prepare = commands.add_parser("prepare-whatsnew")
    prepare.add_argument("--input", type=Path, required=True)
    prepare.add_argument("--output-dir", type=Path, required=True)
    prepare.add_argument("--max-length", type=int, default=500)
    prepare.set_defaults(run=prepare_whatsnew)

    args, unexpected = parser.parse_known_args(argv)
    if unexpected:
        parser.error("Unexpected arguments.")
    try:
        args.run(args)
    except subprocess.CalledProcessError:
        parser.error("Unable to determine the Git commit count.")
    except (OSError, ValueError) as error:
        parser.error(str(error))


if __name__ == "__main__":
    main()
