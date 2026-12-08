#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -eu
BASE=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
mkdir -p "$BASE/.build/host-tests"
javac --release 8 -d "$BASE/.build/host-tests" \
 "$BASE/src/io/github/nataphon_ktsystems/resusfs/companion/RootSession.java" \
 "$BASE/tests/io/github/nataphon_ktsystems/resusfs/companion/RootSessionTest.java" \
 "$BASE/src/io/github/nataphon_ktsystems/resusfs/companion/StatusSnapshot.java" \
 "$BASE/src/io/github/nataphon_ktsystems/resusfs/companion/ConfigurationText.java" \
 "$BASE/tests/io/github/nataphon_ktsystems/resusfs/companion/ClientModelTest.java" \
 "$BASE/src/io/github/nataphon_ktsystems/resusfs/companion/SafeTar.java" \
 "$BASE/tests/io/github/nataphon_ktsystems/resusfs/companion/ArchiveFixtureRunner.java" \
 "$BASE/src/io/github/nataphon_ktsystems/resusfs/companion/UserScript.java" \
 "$BASE/src/io/github/nataphon_ktsystems/resusfs/companion/ScriptText.java" \
 "$BASE/tests/io/github/nataphon_ktsystems/resusfs/companion/UserHubModelTest.java" \
 "$BASE/src/io/github/nataphon_ktsystems/resusfs/companion/EditorSession.java" \
 "$BASE/tests/io/github/nataphon_ktsystems/resusfs/companion/EditorSessionTest.java" \
 "$BASE/src/io/github/nataphon_ktsystems/resusfs/companion/TextFiles.java" \
 "$BASE/tests/io/github/nataphon_ktsystems/resusfs/companion/TextFilesTest.java"
java -cp "$BASE/.build/host-tests" io.github.nataphon_ktsystems.resusfs.companion.RootSessionTest

java -cp "$BASE/.build/host-tests" io.github.nataphon_ktsystems.resusfs.companion.ClientModelTest
python3 "$BASE/tests/test_client_api.py"
python3 "$BASE/tests/test_userhub_api.py"
python3 "$BASE/tests/test_task_api.py"
python3 "$BASE/tests/test_archive.py"
python3 "$BASE/tests/test_archive_api.py"
python3 "$BASE/tests/test_locking.py"
python3 "$BASE/tests/test_locales.py"
java -cp "$BASE/.build/host-tests" io.github.nataphon_ktsystems.resusfs.companion.UserHubModelTest
java -cp "$BASE/.build/host-tests" io.github.nataphon_ktsystems.resusfs.companion.TextFilesTest

java -cp "$BASE/.build/host-tests" io.github.nataphon_ktsystems.resusfs.companion.EditorSessionTest
