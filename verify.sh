#!/bin/sh
set -eu
cd "$(dirname "$0")"
mkdir -p target/verification
find src/main/java src/test/java -name '*.java' > target/verify-sources.txt
javac --release 17 -encoding UTF-8 -d target/verification @target/verify-sources.txt
cp src/main/resources/* target/verification/
java -cp target/verification app.IntegrationTest
