@rem Gradle wrapper bootstrap (Windows). The gradle-wrapper.jar is fetched by
@rem tools/setup_gradle_wrapper.sh (run once) or by Android Studio on open.
@if not exist "gradle\wrapper\gradle-wrapper.jar" (
  echo gradle-wrapper.jar not found. >&2
  echo Run:  bash tools/setup_gradle_wrapper.sh >&2
  exit /b 1
)
@java -jar gradle\wrapper\gradle-wrapper.jar %*
