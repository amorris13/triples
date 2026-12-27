#!/usr/bin/env python3
"""Unit tests for .github/scripts/bump_version.py."""

from __future__ import annotations

import contextlib
import io
from pathlib import Path
import sys
import tempfile
import unittest

SCRIPT_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPT_DIR.parent.parent
sys.path.insert(0, str(SCRIPT_DIR))

import bump_version  # noqa: E402


class BumpVersionTest(unittest.TestCase):

  def setUp(self) -> None:
    self.temp_dir = tempfile.TemporaryDirectory()
    self.root = Path(self.temp_dir.name)
    self.gradle_file = self.root / "build.gradle"
    self.changelogs_dir = self.root / "changelogs"
    self.real_gradle_content = (REPO_ROOT / "app" / "build.gradle").read_text(
        encoding="utf-8"
    )
    self.gradle_file.write_text(self.real_gradle_content, encoding="utf-8")

  def tearDown(self) -> None:
    self.temp_dir.cleanup()

  def test_auto_bump_copy_of_real_gradle(self) -> None:
    result = bump_version.bump_version(
        gradle_file=self.gradle_file,
        changelogs_dir=self.changelogs_dir,
    )
    self.assertEqual(
        result,
        {
            "old_version_code": "21",
            "new_version_code": "22",
            "old_version_name": "2.1.6",
            "new_version_name": "2.1.7",
            "rollout": "1.0",
            "changelog_path": "",
        },
    )
    expected = self.real_gradle_content.replace(
        "        versionCode 21\n", "        versionCode 22\n", 1
    ).replace(
        '        versionName System.getenv("VERSION_NAME") ?: "2.1.6"\n',
        '        versionName System.getenv("VERSION_NAME") ?: "2.1.7"\n',
        1,
    )
    self.assertEqual(self.gradle_file.read_text(encoding="utf-8"), expected)
    self.assertFalse(self.changelogs_dir.exists())

  def test_explicit_version_name_override(self) -> None:
    result = bump_version.bump_version(
        gradle_file=self.gradle_file,
        changelogs_dir=self.changelogs_dir,
        version_name_override="2.2.0",
    )
    self.assertEqual(result["new_version_code"], "22")
    self.assertEqual(result["new_version_name"], "2.2.0")
    content = self.gradle_file.read_text(encoding="utf-8")
    self.assertIn("        versionCode 22\n", content)
    self.assertIn(
        '        versionName System.getenv("VERSION_NAME") ?: "2.2.0"\n', content
    )

  def test_release_notes_written_with_trailing_newline(self) -> None:
    notes = "- Fixed crash on startup\n- Improved cloud sync"
    result = bump_version.bump_version(
        gradle_file=self.gradle_file,
        changelogs_dir=self.changelogs_dir,
        release_notes=f"  {notes}  ",
    )
    note_file = self.changelogs_dir / "22.txt"
    self.assertTrue(note_file.exists())
    self.assertEqual(result["changelog_path"], note_file.as_posix())
    self.assertEqual(note_file.read_text(encoding="utf-8"), notes + "\n")

  def test_empty_release_notes_preserves_existing_changelog(self) -> None:
    self.changelogs_dir.mkdir(parents=True)
    existing = self.changelogs_dir / "22.txt"
    existing.write_text("- Pre-existing release note\n", encoding="utf-8")

    result = bump_version.bump_version(
        gradle_file=self.gradle_file,
        changelogs_dir=self.changelogs_dir,
        release_notes="   ",
    )
    self.assertEqual(result["changelog_path"], "")
    self.assertEqual(
        existing.read_text(encoding="utf-8"), "- Pre-existing release note\n"
    )

  def test_release_notes_too_long_fails_without_modifying_gradle(self) -> None:
    with self.assertRaisesRegex(ValueError, "500"):
      bump_version.bump_version(
          gradle_file=self.gradle_file,
          changelogs_dir=self.changelogs_dir,
          release_notes="x" * 501,
      )
    self.assertEqual(
        self.gradle_file.read_text(encoding="utf-8"), self.real_gradle_content
    )
    self.assertFalse(self.changelogs_dir.exists())

  def test_release_notes_exactly_500_chars_succeeds(self) -> None:
    notes = "a" * 500
    result = bump_version.bump_version(
        gradle_file=self.gradle_file,
        changelogs_dir=self.changelogs_dir,
        release_notes=notes,
    )
    note_file = Path(result["changelog_path"])
    self.assertEqual(note_file.read_text(encoding="utf-8"), notes + "\n")

  def test_invalid_rollout_values_fail_without_modifying_gradle(self) -> None:
    for bad_rollout in ("0", "0.0", "-0.1", "1.1", "abc", "NaN"):
      with self.subTest(rollout=bad_rollout):
        with self.assertRaises(ValueError):
          bump_version.bump_version(
              gradle_file=self.gradle_file,
              changelogs_dir=self.changelogs_dir,
              rollout=bad_rollout,
          )
        self.assertEqual(
            self.gradle_file.read_text(encoding="utf-8"),
            self.real_gradle_content,
        )

  def test_valid_rollout_values(self) -> None:
    cases = [("", "1.0"), ("1", "1"), ("1.0", "1.0"), ("0.1", "0.1"), ("0.25", "0.25")]
    for raw, expected in cases:
      with self.subTest(rollout=raw):
        self.gradle_file.write_text(self.real_gradle_content, encoding="utf-8")
        result = bump_version.bump_version(
            gradle_file=self.gradle_file,
            changelogs_dir=self.changelogs_dir,
            rollout=raw,
        )
        self.assertEqual(result["rollout"], expected)

  def test_unsafe_version_name_overrides_fail_without_modifying_gradle(self) -> None:
    for bad_name in ('2.1.7"', "2.1.7\\", "2.1.$7", "2.1.7\n2.1.8", "2.1.7\r"):
      with self.subTest(version_name=bad_name):
        with self.assertRaises(ValueError):
          bump_version.bump_version(
              gradle_file=self.gradle_file,
              changelogs_dir=self.changelogs_dir,
              version_name_override=bad_name,
          )
        self.assertEqual(
            self.gradle_file.read_text(encoding="utf-8"),
            self.real_gradle_content,
        )

  def test_non_semver_version_name_without_override_fails(self) -> None:
    modified = self.real_gradle_content.replace('"2.1.6"', '"2.1"', 1)
    self.gradle_file.write_text(modified, encoding="utf-8")
    with self.assertRaisesRegex(ValueError, "non-semver"):
      bump_version.bump_version(
          gradle_file=self.gradle_file,
          changelogs_dir=self.changelogs_dir,
      )
    self.assertEqual(self.gradle_file.read_text(encoding="utf-8"), modified)

  def test_missing_or_duplicate_version_fields_fail(self) -> None:
    cases = {
        "missing versionCode": self.real_gradle_content.replace(
            "        versionCode 21\n", "", 1
        ),
        "duplicate versionCode": self.real_gradle_content.replace(
            "        versionCode 21\n",
            "        versionCode 21\n        versionCode 22\n",
            1,
        ),
        "missing versionName": self.real_gradle_content.replace(
            '        versionName System.getenv("VERSION_NAME") ?: "2.1.6"\n', "", 1
        ),
        "duplicate versionName": self.real_gradle_content.replace(
            '        versionName System.getenv("VERSION_NAME") ?: "2.1.6"\n',
            '        versionName System.getenv("VERSION_NAME") ?: "2.1.6"\n'
            '        versionName "2.1.6"\n',
            1,
        ),
    }
    for label, content in cases.items():
      with self.subTest(case=label):
        self.gradle_file.write_text(content, encoding="utf-8")
        with self.assertRaises(ValueError):
          bump_version.bump_version(
              gradle_file=self.gradle_file,
              changelogs_dir=self.changelogs_dir,
          )
        self.assertEqual(self.gradle_file.read_text(encoding="utf-8"), content)

  def test_github_output_and_cli_main(self) -> None:
    output_file = self.root / "github_output.txt"
    stdout = io.StringIO()
    with contextlib.redirect_stdout(stdout):
      code = bump_version.main([
          "--gradle-file",
          str(self.gradle_file),
          "--changelogs-dir",
          str(self.changelogs_dir),
          "--rollout",
          "0.25",
          "--release-notes",
          "- Bug fixes",
          "--github-output",
          str(output_file),
      ])
    self.assertEqual(code, 0)
    self.assertIn("21 -> 22", stdout.getvalue())
    self.assertIn("2.1.6 -> 2.1.7", stdout.getvalue())
    expected_note = (self.changelogs_dir / "22.txt").as_posix()
    self.assertEqual(
        output_file.read_text(encoding="utf-8").splitlines(),
        [
            "old_version_code=21",
            "new_version_code=22",
            "old_version_name=2.1.6",
            "new_version_name=2.1.7",
            "rollout=0.25",
            f"changelog_path={expected_note}",
        ],
    )


if __name__ == "__main__":
  unittest.main()
