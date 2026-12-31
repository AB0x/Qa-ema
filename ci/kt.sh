#!/bin/bash
# Compiles core/ and runs its tests with the Kotlin compiler and JUnit that ship inside Gradle. No Android SDK needed.
L=$(dirname "$(readlink -f "$(command -v gradle)")")/../lib; CP=$(ls $L/kotlin-{compiler-embeddable,stdlib,script-runtime,reflect,daemon-embeddable}-*.jar $L/kotlinx-coroutines-core-jvm-*.jar $L/annotations-*.jar $L/trove4j-*.jar 2>/dev/null | tr '\n' ':')
O=${OUT:-/tmp/ktout}; rm -rf $O; mkdir -p $O; cd "$(dirname "$0")/.."; J=$(ls $L/kotlin-stdlib-2*.jar $L/junit-4*.jar $L/hamcrest-core-*.jar | tr '\n' ':')
java -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -nowarn -cp "$J" -d $O app/src/main/java/com/ab0x/qaema/core app/src/test/java 2>&1 | grep -v "Picked up"
java -cp "$O:$J" org.junit.runner.JUnitCore com.ab0x.qaema.CoreTest com.ab0x.qaema.RelayTest 2>&1 | grep -v "Picked up"
