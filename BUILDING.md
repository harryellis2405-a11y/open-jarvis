# Building the Android APK

The Android phone debug APK is built by the GitHub Actions workflow at `.github/workflows/android-apk.yml`.

The workflow uses JDK 17 and Gradle 8.2. The root `gradle.properties` enables AndroidX and gives Gradle a 3 GB heap, limits Gradle workers to two, and runs Kotlin compilation in-process to reduce peak memory use on CI runners.

To build locally, run:

```bash
gradle --no-daemon --max-workers=2 :app:assembleDebug --stacktrace
```

The debug APK is produced at `app/build/outputs/apk/debug/`.
