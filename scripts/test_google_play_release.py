"""Google Play 发布脚本的离线契约测试。"""

from contextlib import redirect_stderr, redirect_stdout
from datetime import datetime, timedelta, timezone
from io import StringIO
from itertools import permutations
import json
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import google_play_release as release


SCRIPT_PATH = Path(__file__).resolve().with_name("google_play_release.py")
CHANGELOG = Path(__file__).resolve().parents[1] / "CHANGELOG.md"
ACCOUNT = {
    "type": "service_account",
    "client_email": "synthetic-email@example.invalid",
    "private_key": "SYNTHETIC_PRIVATE_KEY",
}
GIT_COUNT = ["git", "rev-list", "HEAD", "--count"]
STAMP = "2026-01-02 03:04:05"


def run_cli(*args, account=None):
    # 只传递启动解释器所需的环境，避免从宿主继承发布凭据。
    keys = ("SystemRoot", "TEMP", "TMP", "HOME", "USERPROFILE")
    env = {key: os.environ[key] for key in keys if key in os.environ}
    env["PYTHONUTF8"] = "1"
    env["PYTHONDONTWRITEBYTECODE"] = "1"
    if account is not None:
        env["X"] = account
    return subprocess.run(
        [sys.executable, str(SCRIPT_PATH), *args],
        env=env, capture_output=True, encoding="utf-8", timeout=20,
    )


class ValidateServiceAccountTests(unittest.TestCase):
    def validate(self, raw, *, valid=False):
        result = run_cli("validate-service-account", "--env", "X", account=raw)
        for stream in (result.stdout, result.stderr):
            self.assertNotIn(ACCOUNT["client_email"], stream)
            self.assertNotIn(ACCOUNT["private_key"], stream)
            self.assertNotIn("SENSITIVE_FRAGMENT", stream)
            self.assertNotIn("Traceback", stream)
        if valid:
            self.assertEqual(result.returncode, 0, result.stderr)
        else:
            self.assertNotEqual(result.returncode, 0)
            self.assertTrue(result.stderr.strip())

    def test_accepts_valid_service_account(self):
        self.validate(json.dumps({**ACCOUNT, "project_id": "demo"}), valid=True)

    def test_rejects_missing_or_blank_environment(self):
        for raw in (None, "", "   ", "\t\r\n"):
            with self.subTest(raw=raw):
                self.validate(raw)

    def test_rejects_invalid_json_without_leaking_content(self):
        for raw in (json.dumps(ACCOUNT)[:-1], "{SENSITIVE_FRAGMENT", "NaN", "Infinity"):
            with self.subTest(raw=raw):
                self.validate(raw)
        # 非标准数字即使藏在额外字段中也不能被接受。
        self.validate(json.dumps({**ACCOUNT, "extra": float("nan")}))

    def test_rejects_non_object_json(self):
        for value in ([], "SENSITIVE_FRAGMENT", 42, True, None):
            with self.subTest(value=value):
                self.validate(json.dumps(value))

    def test_rejects_missing_or_wrong_account_type(self):
        for value in (None, "authorized_user", 3, "SERVICE_ACCOUNT"):
            with self.subTest(value=value):
                data = ACCOUNT.copy()
                if value is None:
                    del data["type"]
                else:
                    data["type"] = value
                self.validate(json.dumps(data))

    def test_rejects_invalid_required_fields_and_redacts_values(self):
        for key in ("client_email", "private_key"):
            missing = ACCOUNT.copy()
            del missing[key]
            self.validate(json.dumps(missing))
            for value in ("", " \n\t", 42, {"field": "SENSITIVE_FRAGMENT"}, None):
                with self.subTest(key=key, value=value):
                    self.validate(json.dumps({**ACCOUNT, key: value}))


class ReleaseCommandTests(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()

    def invoke(self, *args, error=None):
        stdout, stderr = StringIO(), StringIO()
        with redirect_stdout(stdout), redirect_stderr(stderr):
            if error is None:
                release.main(list(map(str, args)))
            else:
                with self.assertRaises(SystemExit) as caught:
                    release.main(list(map(str, args)))
                self.assertNotEqual(caught.exception.code, 0)
        if error is None:
            self.assertEqual(stderr.getvalue(), "")
        else:
            self.assertEqual(stdout.getvalue(), "")
            self.assertIn(error, stderr.getvalue())
        return stdout.getvalue()


class InternalReleaseNameTests(ReleaseCommandTests):
    def setUp(self):
        super().setUp()
        self.versions = self.root / "versions.toml"
        self.versions.write_text('[versions]\napp-version = "1.2.3"\n', encoding="utf-8")
        self.output = self.root / "github-output"

    def name(self, code=123, timestamp=STAMP, *, error=None):
        args = ["internal-release-name", "--versions-toml", self.versions]
        if code is not None:
            args.extend(["--version-code", code])
        if timestamp is not None:
            args.extend(["--timestamp", timestamp])
        return self.invoke(*args, "--github-output", self.output, error=error)

    def test_formats_release_name_with_explicit_values(self):
        self.assertEqual(self.name(), "1.2.3 (123) · CI 2026-01-02 03:04:05\n")

    def test_reads_version_from_versions_table(self):
        self.versions.write_text(
            'app-version = "wrong"\n[versions]\napp-version = "  2.0.0-beta  "\n', encoding="utf-8"
        )
        self.assertEqual(self.name(1), f"2.0.0-beta (1) · CI {STAMP}\n")

    def test_rejects_invalid_versions_toml(self):
        self.versions.unlink()
        self.name(error="error:")
        for source in ("[versions", "", "versions = 3", "[versions]", "[versions]\napp-version = 9",
                       '[versions]\napp-version = "  "'):
            with self.subTest(source=source):
                self.versions.write_text(source, encoding="utf-8")
                self.name(error="error:")
        self.assertFalse(self.output.exists())

    def test_uses_git_commit_count_when_code_omitted(self):
        with patch.object(release.subprocess, "run") as git:
            git.return_value = subprocess.CompletedProcess(GIT_COUNT, 0, stdout="502\n")
            self.assertEqual(self.name(code=None), f"1.2.3 (502) · CI {STAMP}\n")
            git.assert_called_once_with(GIT_COUNT, check=True, capture_output=True, text=True)
            git.reset_mock()
            self.assertEqual(self.name(7), f"1.2.3 (7) · CI {STAMP}\n")
            git.assert_not_called()

    def test_rejects_invalid_version_codes_and_git_failure(self):
        with patch.object(release.subprocess, "run") as git:
            for code in ("0", "-1", "1.5", "abc"):
                with self.subTest(code=code):
                    self.name(code, error="error:")
            git.assert_not_called()
            for value in ("0", "-1", "oops", ""):
                with self.subTest(git_output=value):
                    git.reset_mock()
                    git.return_value = subprocess.CompletedProcess(GIT_COUNT, 0, stdout=value)
                    self.name(code=None, error="error:")
                    git.assert_called_once_with(GIT_COUNT, check=True, capture_output=True, text=True)
            git.reset_mock()
            git.side_effect = subprocess.CalledProcessError(128, GIT_COUNT)
            self.name(code=None, error="Git commit count")
            git.assert_called_once_with(GIT_COUNT, check=True, capture_output=True, text=True)
        self.assertFalse(self.output.exists())

    def test_default_timestamp_uses_utc_plus_eight(self):
        for instant, expected in (
            (datetime(2026, 3, 3, 16, 0, 1, tzinfo=timezone.utc), "2026-03-04 00:00:01"),
            (datetime(2026, 12, 31, 23, 58, 59, tzinfo=timezone.utc), "2027-01-01 07:58:59"),
        ):
            with self.subTest(instant=instant), patch.object(release, "datetime") as clock:
                clock.now.side_effect = lambda zone: instant.astimezone(zone)
                self.assertEqual(self.name(timestamp=None), f"1.2.3 (123) · CI {expected}\n")
                clock.now.assert_called_once_with(timezone(timedelta(hours=8)))

    def test_appends_utf8_github_output_without_injection(self):
        self.output.write_bytes(b"previous=ok\n")
        self.name()
        expected = f"previous=ok\nname=1.2.3 (123) · CI {STAMP}\n".encode()
        self.assertEqual(self.output.read_bytes(), expected)
        for newline in ("\\n", "\\r"):
            with self.subTest(newline=newline):
                self.versions.write_text(f'[versions]\napp-version = "1{newline}injected=1"', encoding="utf-8")
                self.name(error="error:")
                self.assertEqual(self.output.read_bytes(), expected)

    def test_timestamp_strips_spaces_and_rejects_blank_or_line_breaks(self):
        for stamp in ("", "   ", "\t", STAMP + "\nextra=1", STAMP + "\rextra=1", "\r" + STAMP, STAMP + "\n"):
            with self.subTest(stamp=stamp):
                self.name(timestamp=stamp, error="error:")
                self.assertFalse(self.output.exists())
        self.assertEqual(self.name(timestamp=f"  {STAMP}\t"), f"1.2.3 (123) · CI {STAMP}\n")
        self.assertEqual(self.output.read_bytes(), f"name=1.2.3 (123) · CI {STAMP}\n".encode())


class NotesCommandTests(ReleaseCommandTests):
    def setUp(self):
        super().setUp()
        self.source = self.root / "notes.md"
        self.output = self.root / "whatsnew"

    def prepare(self, text, *, limit=None, error=None, target=None):
        self.source.write_bytes(text.encode("utf-8"))
        args = ["prepare-whatsnew", "--input", self.source, "--output-dir", target or self.output]
        if limit is not None:
            args.extend(["--max-length", limit])
        self.invoke(*args, error=error)

    def assert_notes(self, expected):
        actual = {file.name: file.read_bytes() for file in self.output.iterdir()}
        self.assertEqual(actual, {f"whatsnew-{k}": v.encode("utf-8") for k, v in expected.items()})


class PrepareWhatsNewParsingTests(NotesCommandTests):
    def test_parses_simplified_chinese_only(self):
        text = "【新增】\n · 截图\n\n【修复】\n · 播放\n【优化】\n · 历史"
        self.prepare(text)
        self.assert_notes({"zh-CN": text})

    def test_parses_english_only(self):
        text = "【Added】\nScreenshots\n【Fixed】\nPreview\n【Improved】\nHistory"
        self.prepare(text)
        self.assert_notes({"en-US": text})

    def test_splits_chinese_and_english_at_first_english_heading(self):
        cn = "【新增】\n截图\n【优化】\n历史"
        en = "【Added】\nScreenshots\n【Improved】\nHistory"
        self.prepare(f"{cn}\n\n{en}")
        self.assert_notes({"zh-CN": cn, "en-US": en})

    def test_recognizes_unambiguous_traditional_headings(self):
        for heading in ("【修復】", "【優化】"):
            with self.subTest(heading=heading):
                self.prepare(f"【修复】\n图片\n{heading}\n圖片\n【Fixed】\nImage")
                self.assert_notes({"zh-CN": "【修复】\n图片", "zh-TW": f"{heading}\n圖片", "en-US": "【Fixed】\nImage"})

    def test_shared_added_heading_defaults_to_simplified_chinese(self):
        self.prepare("【新增】\n圖片")
        self.assert_notes({"zh-CN": "【新增】\n圖片"})
        self.prepare("<!-- lang: zh-CN -->\n【新增】\n图片\n<!-- lang: zh-TW -->\n【新增】\n圖片")
        self.assert_notes({"zh-CN": "【新增】\n图片", "zh-TW": "【新增】\n圖片"})

    def test_rejects_empty_or_unrecognized_implicit_preamble(self):
        for text in ("", " \t\n", "说明\n【新增】\n图片", "【其他】\n图片", "【Added】 text"):
            with self.subTest(text=text):
                self.prepare(text, error="error:")
                self.assertFalse(self.output.exists())

    def test_explicit_markers_support_subsets_order_and_whitespace(self):
        samples = {"zh-CN": "简体", "zh-TW": "繁體", "en-US": "English"}
        for count in range(1, 4):
            for order in permutations(samples, count):
                with self.subTest(order=order):
                    self.prepare("\n".join(f"  <!-- lang: {code} --> \t\n{samples[code]}" for code in order))
                    self.assert_notes({code: samples[code] for code in order})

    def test_explicit_markers_override_implicit_headings(self):
        body = "【新增】\n截圖\n【Added】\nScreenshot"
        self.prepare(f"<!-- lang: zh-TW -->\n{body}")
        self.assert_notes({"zh-TW": body})

    def test_rejects_invalid_explicit_language_blocks(self):
        for text in (
            "<!-- lang: fr-FR -->\nBonjour",
            "<!-- lang: zh-cn -->\n内容",
            "<!-- lang: zh-CN -->\n甲\n<!-- lang: zh-CN -->\n乙",
            "【新增】\n说明\n<!-- lang: en-US -->\nText",
            "<!-- lang: zh-TW -->\n \t\n<!-- lang: en-US -->\nText",
            "<!-- lang: en-US -->\nText\n<!-- lang: zh-TW -->\n",
        ):
            with self.subTest(text=text):
                self.prepare(text, error="error:")
                self.assertFalse(self.output.exists())

    def test_rejects_return_to_earlier_implicit_locale(self):
        self.prepare("【新增】\n甲\n【Added】\nTest\n【修复】\n乙", error="zh-CN")
        self.assertFalse(self.output.exists())

    def test_matches_trimmed_headings_without_rewriting_content(self):
        self.prepare("【新增】 \n图片\n  【Added】 \t\nImage")
        self.assert_notes({"zh-CN": "【新增】 \n图片", "en-US": "【Added】 \t\nImage"})

    def test_marker_keyword_is_case_insensitive(self):
        self.prepare("<!-- LANG: zh-CN -->\n简体\n<!-- LaNg: zh-TW -->\n繁體")
        self.assert_notes({"zh-CN": "简体", "zh-TW": "繁體"})


class PrepareWhatsNewOutputTests(NotesCommandTests):
    def test_normalizes_line_endings_and_writes_utf8_without_bom(self):
        self.prepare(" \r\n【新增】\r\n图片 🖼\r换行\n下一行 \r\n")
        self.assert_notes({"zh-CN": "【新增】\n图片 🖼\n换行\n下一行"})

    def test_accepts_exact_character_limit(self):
        for limit in (None, 7):
            with self.subTest(limit=limit):
                content = "字" * (limit or 500)
                self.prepare(f"<!-- lang: zh-CN -->\n{content}", limit=limit)
                self.assert_notes({"zh-CN": content})

    def test_rejects_over_limit_before_creating_output(self):
        for limit, length in ((None, 501), (7, 8)):
            with self.subTest(limit=limit):
                self.prepare("<!-- lang: zh-TW -->\n" + "圖" * length, limit=limit, error=f"zh-TW: {length}")
                self.assertFalse(self.output.exists())

    def test_invalid_later_block_preserves_existing_output(self):
        self.output.mkdir()
        (self.output / "keep").write_bytes(b"unchanged")
        for tail in ("  ", "x" * 501):
            with self.subTest(length=len(tail)):
                self.prepare(f"<!-- lang: zh-CN -->\n简中\n<!-- lang: en-US -->\n{tail}", error="en-US")
                self.assertEqual(list(self.output.iterdir()), [self.output / "keep"])
                self.assertEqual((self.output / "keep").read_bytes(), b"unchanged")

    def test_success_replaces_stale_output_with_current_locales(self):
        self.prepare("【修复】\n图片\n【Fixed】\nImage")
        self.assert_notes({"zh-CN": "【修复】\n图片", "en-US": "【Fixed】\nImage"})
        (self.output / "obsolete").write_bytes(b"old")
        self.prepare("【修复】\n历史")
        self.assert_notes({"zh-CN": "【修复】\n历史"})

    def test_rejects_unsafe_targets_and_preserves_data_on_write_failure(self):
        plain = self.root / "file"
        plain.write_bytes(b"keep")
        git_dir = self.root / "project" / ".git"
        git_dir.mkdir(parents=True)
        for target in (self.root, plain, git_dir.parent, git_dir):
            with self.subTest(target=target.name):
                self.prepare("【新增】\n截图", target=target, error="Unsafe output")
                self.assertTrue(self.source.is_file())
                self.assertEqual(plain.read_bytes(), b"keep")
                self.assertTrue(git_dir.is_dir())

        self.prepare("【修復】\n舊內容")
        original_files = set(self.root.iterdir())
        for operation in ("write_text", "rename"):
            with self.subTest(operation=operation):
                original = getattr(Path, operation)
                injected = False

                def fail_once(path, *args, **kwargs):
                    nonlocal injected
                    # 只阻断第二份说明写入或新目录落位，保留真实的备份和回滚操作。
                    selected = (path.name == "whatsnew-en-US" if operation == "write_text"
                                else args[0] == self.output)
                    if selected and not injected:
                        injected = True
                        raise OSError("Injected failure")
                    return original(path, *args, **kwargs)

                with patch.object(Path, operation, fail_once):
                    self.prepare("【新增】\n截图\n【Added】\nImage", error="Injected failure")
                self.assertTrue(injected)
                self.assert_notes({"zh-TW": "【修復】\n舊內容"})
                self.assertEqual(set(self.root.iterdir()), original_files)

    def test_accepts_utf8_bom_input_without_copying_bom(self):
        self.prepare("\ufeff【新增】\r\n截图")
        self.assert_notes({"zh-CN": "【新增】\n截图"})

    def test_rejects_nonpositive_limits(self):
        for limit in (0, -1):
            with self.subTest(limit=limit):
                self.prepare("【新增】\n截图", limit=limit, error="Max length must be a positive integer.")
                self.assertFalse(self.output.exists())

    def test_repository_changelog_matches_simplified_chinese_output(self):
        self.invoke("prepare-whatsnew", "--input", CHANGELOG, "--output-dir", self.output)
        expected = CHANGELOG.read_text(encoding="utf-8-sig").strip()
        raw = (self.output / "whatsnew-zh-CN").read_bytes()
        self.assertFalse(raw.startswith(b"\xef\xbb\xbf"))
        self.assertEqual(raw, expected.encode("utf-8"))
        self.assertLessEqual(len(raw.decode("utf-8")), 500)


class CommandLineTests(ReleaseCommandTests):
    def test_all_subcommands_succeed_in_real_processes(self):
        account = run_cli("validate-service-account", "--env", "X", account=json.dumps(ACCOUNT))
        self.assertEqual(account.returncode, 0, account.stderr)
        self.assertEqual((account.stdout, account.stderr), ("", ""))

        versions = self.root / "versions.toml"
        versions.write_text('[versions]\napp-version = "2.1.0"', encoding="utf-8")
        output = self.root / "github-output"
        name = run_cli(
            "internal-release-name", "--versions-toml", versions, "--version-code", "27",
            "--timestamp", STAMP, "--github-output", output,
        )
        self.assertEqual(name.returncode, 0, name.stderr)
        self.assertEqual(name.stdout, f"2.1.0 (27) · CI {STAMP}\n")
        self.assertEqual(output.read_bytes(), f"name=2.1.0 (27) · CI {STAMP}\n".encode())

        source = self.root / "release-notes.md"
        source.write_bytes("【修复】\r\n播放".encode())
        target = self.root / "whatsnew"
        notes = run_cli("prepare-whatsnew", "--input", source, "--output-dir", target)
        self.assertEqual(notes.returncode, 0, notes.stderr)
        self.assertEqual(notes.stdout, "")
        self.assertEqual((target / "whatsnew-zh-CN").read_bytes(), "【修复】\n播放".encode())

    def test_real_cli_rejects_invalid_environment_name_and_json(self):
        for key, raw, reason in (
            ("123BAD", json.dumps(ACCOUNT), "Invalid environment variable name"),
            ("X", "{SENSITIVE_FRAGMENT", "Invalid service account JSON"),
        ):
            with self.subTest(key=key):
                result = run_cli("validate-service-account", "--env", key, account=raw)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(reason, result.stderr)
                self.assertNotIn("SENSITIVE_FRAGMENT", result.stdout + result.stderr)

    def test_unexpected_positional_argument_is_not_echoed(self):
        marker = "SUPER_SECRET_SENTINEL"
        result = run_cli("validate-service-account", "--env", "X", marker, account=json.dumps(ACCOUNT))
        self.assertNotEqual(result.returncode, 0)
        self.assertNotIn(marker, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
