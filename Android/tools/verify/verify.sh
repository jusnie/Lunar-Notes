#!/bin/sh
#
# Compiles and runs the notebook core on a plain JVM, with no Android SDK.
#
# The app itself needs Gradle and the Android SDK (see ../README.md). This script exists because the part of the app
# that touches a person's notebooks — the format, the store, the ink file — is plain Kotlin against `org.json` and
# `java.io`, and that can be compiled and run anywhere a Kotlin compiler and a JRE are. It's what stands between a
# change here and a notebook that gets damaged on somebody's tablet.
#
# Usage:
#   KOTLINC=/path/to/kotlinc JAVA=/path/to/java ./verify.sh
#
# Both may be left unset: `kotlinc` and `java` on the PATH are used, and the run stops with a clear message if they're
# missing. The script doesn't download anything.

set -e

here=$(cd "$(dirname "$0")" && pwd)
app=$(cd "$here/../.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

KOTLINC=${KOTLINC:-kotlinc}
JAVA=${JAVA:-java}

# The Kotlin standard library, which the compiler uses but doesn't put on the runtime classpath. The real wrapper is a
# shell script beside the real compiler, so ask the script where it keeps its jars.
if [ -z "$STDLIB" ]; then
    if [ -n "$KOTLIN_HOME" ] && [ -f "$KOTLIN_HOME/lib/kotlin-stdlib.jar" ]; then
        STDLIB="$KOTLIN_HOME/lib/kotlin-stdlib.jar"
    elif command -v "$KOTLINC" >/dev/null 2>&1; then
        candidate="$(dirname "$(readlink -f "$(command -v "$KOTLINC")")")/../lib/kotlin-stdlib.jar"
        [ -f "$candidate" ] && STDLIB="$candidate"
    fi
fi
if [ -z "$STDLIB" ] || [ ! -f "$STDLIB" ]; then
    echo "Couldn't find kotlin-stdlib.jar: set STDLIB to it, or KOTLIN_HOME to the compiler's home." >&2
    exit 1
fi

if ! command -v "$KOTLINC" >/dev/null 2>&1; then
    echo "No Kotlin compiler: set KOTLINC to one, or put kotlinc on the PATH." >&2
    exit 1
fi
if ! command -v "$JAVA" >/dev/null 2>&1; then
    echo "No Java runtime: set JAVA to one, or put java on the PATH." >&2
    exit 1
fi

core="$app/app/src/main/java/com/yasuda/lunarnotes/core"
tests="$app/app/src/test/java/com/yasuda/lunarnotes/core"

echo "Compiling the core and the org.json stand-in"
"$KOTLINC" -nowarn -d "$work/core" "$here/org/json/Json.kt" "$core"/*.kt

echo "Compiling the tests, with a minimal JUnit"
"$KOTLINC" -nowarn -d "$work/tests" -classpath "$work/core" \
    "$here/org/junit/Junit.kt" "$here/org/junit/Runner.kt" "$tests"/*.kt

echo "Running the unit tests"
"$JAVA" -cp "$work/tests:$work/core:$STDLIB" org.junit.Runner \
    com.yasuda.lunarnotes.core.NotebookFormatTest \
    com.yasuda.lunarnotes.core.PageInkTest \
    com.yasuda.lunarnotes.core.CustomServerTest \
    com.yasuda.lunarnotes.core.AssistantTest

echo "Running the checks that drive a whole notebook"
"$KOTLINC" -nowarn -d "$work/checks" -classpath "$work/core" "$here/CoreChecks.kt"
"$JAVA" -cp "$work/checks:$work/core:$STDLIB" CoreChecksKt
