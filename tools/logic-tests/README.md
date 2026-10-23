# Logic tests

Plain-JVM tests for the parts of the app that decide things (not the UI):
alert levels and hysteresis, maintenance due-dates, trip recording, odometer, ELM327 reply parsing, preferences.

    ./tools/logic-tests/run.sh

The real files under `app/src/main/java` are compiled together with small Android stubs in `stubs/`,
so this needs only Java and Maven (to fetch the Kotlin compiler once). It also runs in CI.
