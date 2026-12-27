# Agent Instructions

## Formatting
This project uses Spotless to enforce code formatting. Always run the following command before submitting your changes to ensure they follow the project's style guidelines:

```bash
./gradlew :app:spotlessApply
```

## Release Notes (Changelogs)
When making significant changes to the app, you must update the release notes.
1. Append concise, user-facing bullet points to `fastlane/metadata/android/en-US/changelogs/next.txt` (keep the total file within Google Play's 500-character limit).
2. Do not create a version-numbered changelog file manually—the **Publish to Play Store** GitHub Actions workflow automatically promotes `next.txt` to `<new_version_code>.txt` and clears `next.txt` on release.
3. If `next.txt` is empty when publishing (and no `release_notes` override input is passed), the workflow writes `- Bug fixes and performance improvements.` to `<new_version_code>.txt`.

## Testing
To ensure the stability of the application, you must run tests before submitting any changes.

### Unit Tests
Run the standard unit tests using:
```bash
./gradlew test
```

In Claude Code on the web, the `env-setup.sh` script pre-downloads Robolectric
jars and configures offline mode via `~/.gradle/gradle.properties`, so no extra
flags are needed.

### Screenshot Tests (Roborazzi)
This project uses Roborazzi for screenshot testing.

- **Verify screenshots:** To check if your changes have caused any visual regressions, run:
  ```bash
  ./gradlew verifyRoborazziDebug
  ```
- **Update/Record screenshots:** If you have intentionally changed the UI and need to update the reference screenshots, run:
  ```bash
  ./gradlew recordRoborazziDebug
  ```
  Note: This will overwrite the existing screenshots in `app/src/test/screenshots/`.

### UI Quality
Always record screenshots using `./gradlew recordRoborazziDebug` when making UI changes and reflect on them to ensure the design is of high quality.
