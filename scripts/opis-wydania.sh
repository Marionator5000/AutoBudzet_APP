#!/usr/bin/env bash
# Wypisuje z CHANGELOG.md opis podanego numeru wersji. Kończy się błędem, gdy go nie ma.
# Użycie: scripts/opis-wydania.sh 0.001 [CHANGELOG.md]
set -euo pipefail
numer=$1
plik=${2:-CHANGELOG.md}
opis=$(awk -v n="## $numer" '$0 == n {jest=1; next} /^## / {jest=0} jest' "$plik" | sed -e '/./,$!d')
[ -n "$opis" ] || { echo "Brak opisu wersji $numer w $plik" >&2; exit 1; }
printf '%s\n' "$opis"
