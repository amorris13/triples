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

  def test_auto_bump_with_missing_next_uses_default_changelog(self) -> None:
    result = bump_version.bump_version(
        gradle_file=self.gradle_file,
        changelogs_dir=self.changelogs_dir,
    )
    note_file = self.changelogs_dir / "22.txt"
    self.assertEqual(
        result,
        {
            "old_version_code": "21",
            "new_version_code": "22",
            "old_version_name": "2.1.6",
            "new_version_name": "2.1.7",
            "changelog_path": note_file.as_posix(),
            "next_changelog_path": "",
            "changelog_source": "default",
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
    self.assertEqual(
        note_file.read_text(encoding="utf-8"),
        "- Bug fixes and performance improvements.\n",
    )
    self.assertFalse((self.changelogs_dir / "next.txt").exists())

  def test_auto_bump_with_empty_next_uses_default_without_modifying_next(self) -> None:
    self.changelogs_dir.mkdir(parents=True)
    next_file = self.changelogs_dir / "next.txt"
    next_file.write_text("", encoding="utf-8")

    result = bump_version.bump_version(
        gradle_file=self.gradle_file,
        changelogs_dir=self.changelogs_dir,
    )
    note_file = self.changelogs_dir / "22.txt"
    self.assertEqual(result["changelog_source"], "default")
    self.assertEqual(result["changelog_path"], note_file.as_posix())
    self.assertEqual(result["next_changelog_path"], "")
    self.assertEqual(
        note_file.read_text(encoding="utf-8"),
        "- Bug fixes and performance improvements.\n",
    )
    self.assertEqual(next_file.read_text(encoding="utf-8"), "")

  def test_whitespace_only_next_uses_default_and_clears_next(self) -> None:
    self.changelogs_dir.mkdir(parents=True)
    next_file = self.changelogs_dir / "next.txt"
    next_file.write_text("  \n\t\n", encoding="utf-8")

    result = bump_version.bump_version(
        gradle_file=self.gradle_file,
        changelogs_dir=self.changelogs_dir,
    )
    note_file = self.changelogs_dir / "22.txt"
    self.assertEqual(result["changelog_source"], "default")
    self.assertEqual(result["next_changelog_path"], next_file.as_posix())
    self.assertEqual(
        note_file.read_text(encoding="utf-8"),
        "- Bug fixes and performance improvements.\n",
    )
    self.assertEqual(next_file.read_text(encoding="utf-8"), "")

  def test_populated_next_is_promoted_and_cleared(self) -> None:
    self.changelogs_dir.mkdir(parents=True)
    next_file = self.changelogs_dir / "next.txt"
    notes = "- Added dark mode polish\n- Reduced cloud sync latency"
    next_file.write_text(f"\n  {notes}  \n", encoding="utf-8")

    result = bump_version.bump_version(
        gradle_file=self.gradle_file,
        changelogs_dir=self.changelogs_dir,
    )
    note_file = self.changelogs_dir / "22.txt"
    self.assertEqual(result["changelog_source"], "next")
    self.assertEqual(result["changelog_path"], note_file.as_posix())
    self.assertEqual(result["next_changelog_path"], next_file.as_posix())
    self.assertEqual(note_file.read_text(encoding="utf-8"), notes + "\n")
    self.assertEqual(next_file.read_text(encoding="utf-8"), "")

  def test_next_too_long_fails_without_modifying_files(self) -> None:
    self.changelogs_dir.mkdir(parents=True)
    next_file = self.changelogs_dir / "next.txt"
    long_notes = "z" * 501
    next_file.write_text(long_notes, encoding="utf-8")

    with self.assertRaisesRegex(ValueError, "500"):
      bump_version.bump_version(
          gradle_file=self.gradle_file,
          changelogs_dir=self.changelogs_dir,
      )
    self.assertEqual(
        self.gradle_file.read_text(encoding="utf-8"), self.real_gradle_content
    )
    self.assertEqual(next_file.read_text(encoding="utf-8"), long_notes)
    self.assertFalse((self.changelogs_dir / "22.txt").exists())

  def test_release_notes_override_beats_next_even_if_next_too_long(self) -> None:
    self.changelogs_dir.mkdir(parents=True)
    next_file = self.changelogs_dir / "next.txt"
    next_file.write_text("z" * 600, encoding="utf-8")

    notes = "- Fixed crash on startup\n- Improved cloud sync"
    result = bump_version.bump_version(
        gradle_file=self.gradle_file,
        changelogs_dir=self.changelogs_dir,
        release_notes=f"  {notes}  ",
    )
    note_file = self.changelogs_dir / "22.txt"
    self.assertEqual(result["changelog_source"], "override")
    self.assertEqual(result["changelog_path"], note_file.as_posix())
    self.assertEqual(result["next_changelog_path"], next_file.as_posix())
    self.assertEqual(note_file.read_text(encoding="utf-8"), notes + "\n")
    self.assertEqual(next_file.read_text(encoding="utf-8"), "")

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

  def test_release_notes_too_long_fails_without_modifying_files(self) -> None:
    self.changelogs_dir.mkdir(parents=True)
    next_file = self.changelogs_dir / "next.txt"
    next_file.write_text("- Pending item\n", encoding="utf-8")

    with self.assertRaisesRegex(ValueError, "500"):
      bump_version.bump_version(
          gradle_file=self.gradle_file,
          changelogs_dir=self.changelogs_dir,
          release_notes="x" * 501,
      )
    self.assertEqual(
        self.gradle_file.read_text(encoding="utf-8"), self.real_gradle_content
    )
    self.assertEqual(next_file.read_text(encoding="utf-8"), "- Pending item\n")
    self.assertFalse((self.changelogs_dir / "22.txt").exists())

  def test_release_notes_exactly_500_chars_succeeds(self) -> None:
    notes = "a" * 500
    result = bump_version.bump_version(
        gradle_file=self.gradle_file,
        changelogs_dir=self.changelogs_dir,
        release_notes=notes,
    )
    note_file = Path(result["changelog_path"])
    self.assertEqual(result["changelog_source"], "override")
    self.assertEqual(note_file.read_text(encoding="utf-8"), notes + "\n")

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
    self.changelogs_dir.mkdir(parents=True)
    next_file = self.changelogs_dir / "next.txt"
    next_file.write_text("- Shipped from next.txt\n", encoding="utf-8")
    output_file = self.root / "github_output.txt"
    stdout = io.StringIO()
    with contextlib.redirect_stdout(stdout):
      code = bump_version.main([
          "--gradle-file",
          str(self.gradle_file),
          "--changelogs-dir",
          str(self.changelogs_dir),
          "--github-output",
          str(output_file),
      ])
    self.assertEqual(code, 0)
    self.assertIn("21 -> 22", stdout.getvalue())
    self.assertIn("2.1.6 -> 2.1.7", stdout.getvalue())
    self.assertIn("changelog=next", stdout.getvalue())
    expected_note = (self.changelogs_dir / "22.txt").as_posix()
    self.assertEqual(
        output_file.read_text(encoding="utf-8").splitlines(),
        [
            "old_version_code=21",
            "new_version_code=22",
            "old_version_name=2.1.6",
            "new_version_name=2.1.7",
            f"changelog_path={expected_note}",
            f"next_changelog_path={next_file.as_posix()}",
            "changelog_source=next",
        ],
    )
    self.assertEqual(next_file.read_text(encoding="utf-8"), "")
    self.assertEqual(
        (self.changelogs_dir / "22.txt").read_text(encoding="utf-8"),
        "- Shipped from next.txt\n",
    )


if __name__ == "__main__":
  unittest.main()
