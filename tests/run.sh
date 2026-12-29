#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac -encoding UTF-8 -d "$out" app/src/main/java/org/vox/vad/Rules.java app/src/main/java/org/vox/vad/Storage.java app/src/main/java/org/vox/vad/ShellReply.java app/src/main/java/org/vox/vad/AdbProbe.java app/src/main/java/org/vox/vad/TvPlan.java app/src/main/java/org/vox/vad/TvWorkflow.java app/src/main/java/org/vox/vad/SyncPush.java app/src/main/java/org/vox/vad/DebloatStore.java app/src/main/java/org/vox/vad/DeviceIdentity.java tests/RulesTest.java tests/AdbProbeTest.java tests/TvWorkflowTest.java tests/DebloatStoreTest.java
java -cp "$out" org.vox.vad.RulesTest
java -cp "$out" org.vox.vad.AdbProbeTest
java -cp "$out" org.vox.vad.TvWorkflowTest
java -cp "$out" org.vox.vad.DebloatStoreTest
