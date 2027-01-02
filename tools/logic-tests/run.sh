#!/usr/bin/env bash
# Runs the pure-logic tests (alerts, maintenance, trips, odometer, ELM327 parsing, prefs) on a plain JVM.
# The real source files are compiled together with tiny Android stubs, so no emulator/SDK is needed.
# Requires: java 17+, maven (only to download the Kotlin compiler the first time).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
src="$here/../../app/src/main/java/com/sharkaawy/carlauncher"
shared="$here/../../shared/src/main/kotlin/com/sharkaawy/carlauncher/shared"
obd="$here/../../obdcore/src/main/kotlin/com/sharkaawy/carlauncher/obd"
lib="$here/build/lib"
out="$here/build/out"

if [ ! -d "$lib" ]; then
  mvn -q -B -f "$here/pom.xml" dependency:copy-dependencies -DoutputDirectory="$lib"
fi

cp_run="$lib/kotlin-stdlib-2.0.20.jar:$lib/kotlinx-coroutines-core-jvm-1.8.1.jar:$lib/json-20240303.jar"
cp_compiler="$(ls "$lib"/kotlin-compiler-embeddable-*.jar "$lib"/kotlin-stdlib-2.0.20.jar "$lib"/kotlin-script-runtime-*.jar \
  "$lib"/kotlin-reflect-*.jar "$lib"/kotlin-daemon-embeddable-*.jar "$lib"/trove4j-*.jar "$lib"/annotations-*.jar \
  "$lib"/kotlinx-coroutines-core-jvm-*.jar | tr '\n' ':')"

rm -rf "$out" && mkdir -p "$out"
java -cp "$cp_compiler" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -cp "$cp_run" -d "$out" \
  "$here"/stubs/*.kt "$shared"/*.kt \
  "$src/data/CarAlerts.kt" "$src/data/TileMath.kt" "$src/data/Maintenance.kt" "$src/data/Prefs.kt" "$src/data/UiScale.kt" "$src/data/ReceiveRules.kt" "$src/data/ThemeAccess.kt" "$src/data/OwnerKey.kt" "$src/data/HardwareId.kt" "$src/data/MapLinks.kt" "$src/data/CrashLog.kt" "$src/data/HttpReceiver.kt" "$src/data/Trip.kt" "$src/data/TripTrack.kt" "$src/data/EcoScore.kt" "$src/data/TripRecorder.kt" "$src/data/Places.kt" "$src/data/LiveTrack.kt" "$src/data/FuelPlan.kt" "$src/data/RangeEstimator.kt" "$src/data/NavChoice.kt" "$src/data/Travel.kt" "$src/data/YouTube.kt" "$src/data/YouTubeAudio.kt" "$src/data/WebVideo.kt" "$src/data/Welcome.kt" "$src/media/Playlist.kt" "$src/media/Video.kt" "$src/media/Loop.kt" "$src/media/LastPlayed.kt" "$src/data/Fuel.kt" "$src/data/DashTiles.kt" "$src/data/HomeBits.kt" "$src/data/MonthlyReport.kt" "$src/data/Updater.kt" "$src/data/TripExport.kt" \
  "$obd/ObdModels.kt" "$obd/BleSupport.kt" "$obd/Dtc.kt" "$obd/DtcInfo.kt" "$obd/Diagnostics.kt" "$src/obd/ScanAnalysis.kt" "$src/obd/CodeAdvice.kt" "$src/data/ScanStore.kt" "$src/data/Backup.kt" "$src/data/AppRules.kt" "$src/ui/components/FitText.kt" "$src/data/StringOverrides.kt" "$obd/Elm327.kt" "$here/Test.kt"
java -cp "$out:$cp_run" TestKt
