#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
t=$(mktemp); trap 'rm -f "$t"' EXIT
printf '# Lista\n\n## 0.010\n\n- dziesiąta\n\n## 0.002\n\n## 0.001\n\n- pierwsza\n- druga\n' > "$t"
[ "$(bash opis-wydania.sh 0.001 "$t")" = $'- pierwsza\n- druga' ] || { echo "FAIL: opis 0.001"; exit 1; }
[ "$(bash opis-wydania.sh 0.010 "$t")" = '- dziesiąta' ] || { echo "FAIL: opis 0.010"; exit 1; }
if bash opis-wydania.sh 0.002 "$t" 2>/dev/null; then echo "FAIL: pusta sekcja"; exit 1; fi
if bash opis-wydania.sh 0.003 "$t" 2>/dev/null; then echo "FAIL: brak sekcji"; exit 1; fi
echo "OK"
