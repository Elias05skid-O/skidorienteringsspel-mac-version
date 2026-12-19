#!/bin/bash
# Förbereder banorna för webbversionen av spelet: läser banan, spåren, farten och höjden från varje karta
# och sparar dem i webbversionens data/-mapp. Kör efter att du har lagt in eller bytt banor.
#
#   tools/webb/exportera.sh ../Skidorienteringsspel-webb
set -euo pipefail
cd "$(dirname "$0")/../.."
WEB="${1:-../Skidorienteringsspel-webb}"
mvn -q compile
java -Xmx3g -cp target/classes com.skidorientering.export.WebExport "$WEB"
