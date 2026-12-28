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

4. Commit both files to `main`. CI builds and tests, checks the version, the checksum and the permissions, and publishes the release.

Until the signed file is there, CI reports that the version is waiting and publishes nothing.
