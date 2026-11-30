#!/bin/sh
# Minimal Gradle wrapper launcher. The standard gradle-wrapper.jar is absent because
# the sandbox download timed out; Android Studio can generate it with
# `gradle wrapper --gradle-version 8.9`, or sync directly using its embedded Gradle.
APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd -P)
WRAPPER_JAR="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
if [ ! -f "$WRAPPER_JAR" ]; then
  echo "Missing gradle/wrapper/gradle-wrapper.jar." >&2
  echo "Open this project in Android Studio and run the Gradle wrapper task once," >&2
  echo "or install Gradle 8.9 and run: gradle wrapper --gradle-version 8.9" >&2
  exit 1
fi
exec java -jar "$WRAPPER_JAR" "$@"
