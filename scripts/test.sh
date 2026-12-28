#!/bin/zsh
# scripts/test.sh checks every level. scripts/test.sh 2- checks set 2. scripts/test.sh 3-1 checks one level.
set -e
cd "${0:A:h:h}"; scripts/build.sh
J=$(/usr/libexec/java_home -v 21)
mkdir -p build/tests
"$J/bin/javac" -cp build/classes -d build/tests tests/*.java
[ $# = 0 ] && "$J/bin/java" -cp build/classes:build/tests IdeTest | tail -3
[ $# = 0 ] && "$J/bin/java" -cp build/classes:build/tests BookTest | tail -5
[ $# = 0 ] && "$J/bin/java" -cp build/classes:build/tests LendTest | tail -5
[ $# = 0 ] && "$J/bin/java" -cp build/classes:build/tests ExtraTest | tail -5
[ $# = 0 ] && "$J/bin/java" -cp build/classes:build/tests CaseTest | tail -5
[ $# = 0 ] && "$J/bin/java" -cp build/classes:build/tests FloorTest | tail -60
exec "$J/bin/java" -cp build/classes:build/tests Check "$@"
