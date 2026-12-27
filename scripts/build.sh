#!/bin/zsh
# Compile the game. Set OUT to build somewhere else, so parallel work doesn't collide.
set -e
cd "${0:A:h:h}"
J=$(/usr/libexec/java_home -v 21)
OUT=${OUT:-build/classes}
mkdir -p $OUT
"$J/bin/javac" -Xlint:all,-serial -g -parameters -d $OUT src/**/*.java
