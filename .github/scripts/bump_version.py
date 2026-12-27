#!/usr/bin/env python3
"""Increment Android versionCode and versionName in app/build.gradle."""

from __future__ import annotations

import argparse
import os
from pathlib import Path
import re
import sys

SEMVER_RE = re.compile(r"^(\d+)\.(\d+)\.(\d+)$")
VERSION_CODE_RE = re.compile(r"^([ \t]*versionCode[ \t]+)(\d+)([ \t]*)$", re.MULTILINE)
VERSION_NAME_RE = re.compile(
    r'^([ \t]*versionName[ \t]+(?:System\.getenv\("VERSION_NAME"\)[ \t]*\?:[ \t]*)?")([^"]+)("[ \t]*)$',
    re.MULTILINE,
)
MAX_RELEASE_NOTES_LEN = 500
DEFAULT_RELEASE_NOTES = "- Bug fixes and performance improvements."
NEXT_CHANGELOG_FILENAME = "next.txt"


def validate_version_name_override(raw_version_name: str) -> str:
  """Validate an optional explicit versionName override."""
  for ch in raw_version_name:
    if ch in ('"', "\\", "$", "\r", "\n") or ord(ch) < 32:
      raise ValueError(
          f"Invalid version_name {raw_version_name!r}: must not contain quotes, "
          "backslashes, '$', newlines, or control characters"
      )
  return raw_version_name.strip()


def validate_release_notes(
    raw_release_notes: str, source_label: str = "release_notes"
) -> str:
  """Validate Play Store release notes (max 500 characters)."""
  release_notes = raw_release_notes.strip()
  if len(release_notes) > MAX_RELEASE_NOTES_LEN:
    hint = (
        f" (trim {source_label} or pass release_notes override)"
        if source_label.endswith(NEXT_CHANGELOG_FILENAME)
        else ""
    )
    raise ValueError(
        f"{source_label} is {len(release_notes)} characters, exceeding Google "
        f"Play's {MAX_RELEASE_NOTES_LEN}-character limit{hint}"
    )
  return release_notes


def bump_version(
    gradle_file: Path | str = Path("app/build.gradle"),
    changelogs_dir: Path | str = Path("fastlane/metadata/android/en-US/changelogs"),
    version_name_override: str = "",
    release_notes: str = "",
    github_output: Path | str | None = None,
) -> dict[str, str]:
  """Validate inputs, bump versionCode/versionName, and promote release notes."""
  gradle_path = Path(gradle_file)
  changelogs_path = Path(changelogs_dir)

  validated_override = validate_version_name_override(version_name_override)
  validated_override_notes = validate_release_notes(release_notes, "release_notes")

  next_file = changelogs_path / NEXT_CHANGELOG_FILENAME
  raw_next = next_file.read_text(encoding="utf-8") if next_file.exists() else None

  if validated_override_notes:
    final_notes = validated_override_notes
    changelog_source = "override"
  elif raw_next is not None and raw_next.strip():
    final_notes = validate_release_notes(raw_next, next_file.as_posix())
    changelog_source = "next"
  else:
    final_notes = DEFAULT_RELEASE_NOTES
    changelog_source = "default"

  with gradle_path.open("r", encoding="utf-8", newline="") as f:
    content = f.read()

  code_matches = list(VERSION_CODE_RE.finditer(content))
  if len(code_matches) != 1:
    raise ValueError(
        f"Expected exactly 1 versionCode declaration in {gradle_path}, "
        f"found {len(code_matches)}"
    )

  name_matches = list(VERSION_NAME_RE.finditer(content))
  if len(name_matches) != 1:
    raise ValueError(
        f"Expected exactly 1 versionName declaration in {gradle_path}, "
        f"found {len(name_matches)}"
    )

  code_match = code_matches[0]
  name_match = name_matches[0]

  old_version_code = int(code_match.group(2))
  new_version_code = old_version_code + 1
  old_version_name = name_match.group(2)

  if validated_override:
    new_version_name = validated_override
  else:
    semver_match = SEMVER_RE.fullmatch(old_version_name)
    if not semver_match:
      raise ValueError(
          f"Cannot auto-bump non-semver versionName {old_version_name!r}; "
          "please specify version_name explicitly"
      )
    major, minor, patch = semver_match.groups()
    new_version_name = f"{major}.{minor}.{int(patch) + 1}"

  # Replace matched spans from end to start so earlier offsets remain valid.
  replacements = sorted(
      [
          (
              code_match.start(),
              code_match.end(),
              f"{code_match.group(1)}{new_version_code}{code_match.group(3)}",
          ),
          (
              name_match.start(),
              name_match.end(),
              f"{name_match.group(1)}{new_version_name}{name_match.group(3)}",
          ),
      ],
      key=lambda item: item[0],
      reverse=True,
  )
  updated_content = content
  for start, end, replacement in replacements:
    updated_content = updated_content[:start] + replacement + updated_content[end:]

  with gradle_path.open("w", encoding="utf-8", newline="") as f:
    f.write(updated_content)

  changelogs_path.mkdir(parents=True, exist_ok=True)
  note_file = changelogs_path / f"{new_version_code}.txt"
  with note_file.open("w", encoding="utf-8", newline="\n") as f:
    f.write(final_notes + "\n")
  changelog_output = note_file.as_posix()

  next_changelog_output = ""
  if raw_next is not None and raw_next != "":
    next_file.write_text("", encoding="utf-8")
    next_changelog_output = next_file.as_posix()

  result = {
      "old_version_code": str(old_version_code),
      "new_version_code": str(new_version_code),
      "old_version_name": old_version_name,
      "new_version_name": new_version_name,
      "changelog_path": changelog_output,
      "next_changelog_path": next_changelog_output,
      "changelog_source": changelog_source,
  }

  if github_output:
    output_path = Path(github_output)
    with output_path.open("a", encoding="utf-8", newline="\n") as f:
      for key, value in result.items():
        f.write(f"{key}={value}\n")

  return result


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
  parser = argparse.ArgumentParser(
      description="Increment versionCode and versionName in app/build.gradle."
  )
  parser.add_argument(
      "--gradle-file",
      default="app/build.gradle",
      help="Path to the module build.gradle file (default: app/build.gradle).",
  )
  parser.add_argument(
      "--changelogs-dir",
      default="fastlane/metadata/android/en-US/changelogs",
      help="Directory for Fastlane changelog files.",
  )
  parser.add_argument(
      "--version-name",
      default=os.environ.get("VERSION_NAME_OVERRIDE", ""),
      help="Optional explicit versionName override.",
  )
  parser.add_argument(
      "--release-notes",
      default=os.environ.get("RELEASE_NOTES", ""),
      help="Optional en-US release notes override (max 500 chars).",
  )
  parser.add_argument(
      "--github-output",
      default=os.environ.get("GITHUB_OUTPUT", ""),
      help="Optional path to GitHub Actions $GITHUB_OUTPUT file.",
  )
  return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
  args = parse_args(argv)
  try:
    result = bump_version(
        gradle_file=args.gradle_file,
        changelogs_dir=args.changelogs_dir,
        version_name_override=args.version_name,
        release_notes=args.release_notes,
        github_output=args.github_output or None,
    )
  except ValueError as exc:
    print(f"Error: {exc}", file=sys.stderr)
    return 1

  print(
      f"Bumped versionCode {result['old_version_code']} -> "
      f"{result['new_version_code']}, versionName "
      f"{result['old_version_name']} -> {result['new_version_name']} "
      f"(changelog={result['changelog_source']})"
  )
  return 0


if __name__ == "__main__":
  sys.exit(main())
