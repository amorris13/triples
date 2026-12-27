# Publishing to Google Play Store

This project is configured to use **Fastlane** and **GitHub Actions** for automated publishing to the Google Play Console (Beta and Production tracks).

## Setup Instructions

To use this automation, you need to configure several secrets in your GitHub repository settings (**Settings > Secrets and variables > Actions**).

### 1. Google Play Service Account
You need a service account JSON key to authorize Fastlane to upload to the Play Store.

1.  Follow the [Fastlane Google Play setup guide](https://docs.fastlane.tools/getting-started/android/setup/#setting-up-google-play-api-access).
2.  Once you have the JSON key file, encode it to Base64:
    ```bash
    base64 -i your-service-account-key.json
    ```
3.  Add the Base64 string as a GitHub Secret named **`GPC_JSON_KEY_BASE64`**.

### 2. Android App Signing (Keystore)
You need to provide your release keystore and its credentials.

1.  Encode your `.jks` or `.keystore` file to Base64:
    ```bash
    base64 -i your-release-key.jks
    ```
2.  Add the following GitHub Secrets:
    -   **`RELEASE_KEYSTORE_BASE64`**: The Base64 string of your keystore file.
    -   **`RELEASE_STORE_PASSWORD`**: The password for your keystore.
    -   **`RELEASE_KEY_ALIAS`**: The alias for your key.
    -   **`RELEASE_KEY_PASSWORD`**: The password for your key.

## How to Trigger a Release

### Beta Track
1.  Update the `versionCode` and `versionName` in `app/build.gradle` if necessary.
2.  Commit and push your changes.
3.  Go to the **Actions** tab in your GitHub repository.
4.  Select the **Publish to Play Store** workflow on the left.
5.  Click the **Run workflow** button.

The workflow will build the signed AAB and upload it, along with the metadata in the `fastlane/metadata/` directory, to the Beta track in the Google Play Console.

### Production Track
The **Publish to Play Store (Production)** workflow uses the same GitHub Secrets listed above and automates version bumping:

1.  Go to the **Actions** tab in your GitHub repository.
2.  Select the **Publish to Play Store (Production)** workflow on the left.
3.  Click **Run workflow** and optionally configure:
    -   **`version_name`**: Explicit `versionName` override (leave blank to auto-bump the patch version, e.g. `2.1.6` → `2.1.7`).
    -   **`rollout`**: Production rollout fraction in `(0, 1]` (defaults to `1.0` for a full rollout).
    -   **`release_notes`**: Optional `en-US` Play Store release notes (max 500 characters). If provided, they are saved to `fastlane/metadata/android/en-US/changelogs/<new_version_code>.txt`. If left blank, existing changelog files are left unchanged.
4.  The workflow always checks out `master`, validates secrets and inputs, increments `versionCode` and `versionName` in `app/build.gradle`, commits and pushes the bump directly to `master`, then builds the signed AAB from `master` and uploads it (with `fastlane/metadata/`) to the `production` track in Google Play Console.
