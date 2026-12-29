# Releasing

The app is signed by the holder of the release key. The key is never stored in this repository or on GitHub, and every version must be signed with the same one, or it cannot install over the version before.

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and give the version a heading in `CHANGELOG.md`, for example `## 0.7.0`. That part becomes the release notes.
2. Build and sign, with the build tools on your path:

   ```bash
   ./gradlew assembleRelease
   zipalign -P 16 -f 4 app/build/outputs/apk/release/app-release-unsigned.apk aligned.apk
   apksigner sign --ks /path/to/release.jks --out dist/HisaabKitaab.apk aligned.apk
   apksigner verify --print-certs dist/HisaabKitaab.apk
   ```

3. Check that the certificate is the same as in the version before, then write the checksum:

   ```bash
   cd dist && sha256sum HisaabKitaab.apk > HisaabKitaab.apk.sha256
   ```

   On a Mac, use `shasum -a 256` in place of `sha256sum`.

4. Review [dist/min-supported-version-code](../dist/min-supported-version-code). Leave it at its existing value for an ordinary update. Raise it only when builds below that Android version code must update to keep using the app. For example, setting it to the newly released version code makes the release required for every older build that supports the updater. Keep the floor on later releases so someone who skipped the required release is still prompted. A higher major version (for example, 0.x to 1.x) is also required. Test downloads before raising the floor. Once detected, the requirement survives reopening the app until it is updated or a reachable release changes the policy.
5. Commit the signed APK, its checksum and any release metadata changes to main. CI checks the production signature, version, checksum and permissions, then publishes the release with HisaabKitaab-update.json. The app checks the latest stable release for this generated file.

Until the signed file is there, CI reports that the version is waiting and publishes nothing.

Users of builds without the updater must download and install the first release that includes it.
