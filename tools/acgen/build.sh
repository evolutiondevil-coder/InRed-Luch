#!/bin/sh
# Употреба: build.sh <папка на IRremoteESP8266> <работна папка>
set -e
R=$1; B=$2; HERE=$(dirname "$0"); mkdir -p "$B/o"
F="-O1 -w -std=gnu++17 -DUNIT_TEST -D_IR_LOCALE_=en-AU -I$HERE/shim -I$R/src"
{ ls "$R"/src/*.cpp; echo "$HERE/acgen.cpp"; } | xargs -P "$(nproc)" -I{} sh -c 'g++ '"$F"' -c "$1" -o "'"$B"'/o/$(basename "$1" .cpp).o"' _ {}
g++ "$B"/o/*.o -o "$B/acgen"
"$B/acgen" > "$B/ac.txt"
