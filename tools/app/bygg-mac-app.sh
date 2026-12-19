#!/bin/bash
# Bygger spelet som en Mac-app och en .dmg-fil att skicka till andra.
#
#   tools/app/bygg-mac-app.sh
#
# Resultatet hamnar i mappen dist/:
#   dist/Skidorienteringsspelet.app                 appen, att dra till Program
#   dist/Skidorienteringsspelet-<version>-mac-<processor>.dmg   samma app i en fil att skicka
#                                                    (arm64 = Apple-processor, x86_64 = Intel)
#
# Appen har Java inbyggd, så den som får den behöver inte installera Java.
# Versionen tas från <version> i pom.xml.
set -euo pipefail

cd "$(dirname "$0")/../.."
ROOT="$(pwd)"
NAME="Skidorienteringsspelet"
TITLE="Elias skidorienteringsspel"
WORK="$ROOT/target/app"
DIST="$ROOT/dist"

echo "== Bygger spelet och kör testerna"
# UPDATES_REPO (till exempel "elias/skidorienteringsspelet") slår på uppdateringskontrollen i appen.
MVN_ARGS=(-q clean package)
if [[ -n "${UPDATES_REPO:-}" ]]; then
    MVN_ARGS+=("-Dupdates.repo=$UPDATES_REPO")
fi
mvn "${MVN_ARGS[@]}"

VERSION="$(sed -n 's/^version=//p' target/classes/app.properties)"
if [[ ! "$VERSION" =~ ^[0-9]+(\.[0-9]+){0,2}$ ]]; then
    echo "Versionen i pom.xml ska vara siffror och punkter, till exempel 1.0.0 (nu: $VERSION)" >&2
    exit 1
fi
echo "== Version $VERSION"

rm -rf "$WORK"
mkdir -p "$WORK/input" "$WORK/icon.iconset" "$DIST"
cp "target/$NAME.jar" "$WORK/input/"

echo "== Ritar ikonen"
java tools/app/MakeIcon.java "$WORK/icon.png"
for size in 16 32 128 256 512; do
    sips -z $size $size "$WORK/icon.png" --out "$WORK/icon.iconset/icon_${size}x${size}.png" >/dev/null
    double=$((size * 2))
    sips -z $double $double "$WORK/icon.png" --out "$WORK/icon.iconset/icon_${size}x${size}@2x.png" >/dev/null
done
iconutil -c icns "$WORK/icon.iconset" -o "$WORK/$NAME.icns"

# Java-delarna appen tar med. jdk.zipfs läser banorna inuti spelets JAR-fil och jdk.localedata ger svenska
# datum: de hittas inte av jdeps, så de står här för hand. Utan jdk.zipfs hittar appen inga banor.
MODULES="java.base,java.desktop,java.net.http,jdk.zipfs,jdk.localedata"

echo "== Gör appen (med inbyggd Java)"
rm -rf "$DIST/$NAME.app"
jpackage \
    --type app-image \
    --dest "$DIST" \
    --name "$NAME" \
    --app-version "$VERSION" \
    --vendor "Elias" \
    --description "$TITLE" \
    --icon "$WORK/$NAME.icns" \
    --input "$WORK/input" \
    --main-jar "$NAME.jar" \
    --main-class com.skidorientering.Skidorienteringsspelet \
    --mac-package-identifier com.skidorientering.spelet \
    --mac-package-name "Skidorientering" \
    --add-modules "$MODULES" \
    --jlink-options "--strip-debug --no-header-files --no-man-pages --strip-native-commands --include-locales=en,sv" \
    --java-options "-XX:MaxRAMPercentage=60" \
    --java-options "-Dapple.awt.application.name=Skidorientering"

APP="$DIST/$NAME.app"
PLIST="$APP/Contents/Info.plist"
# Utan den här texten stänger macOS appen när den försöker använda Bluetooth (SkiErgen).
plist_set() {
    /usr/libexec/PlistBuddy -c "Delete :$1" "$PLIST" 2>/dev/null || true
    /usr/libexec/PlistBuddy -c "Add :$1 string $2" "$PLIST"
}
plist_set NSBluetoothAlwaysUsageDescription "Spelet använder Bluetooth för att ansluta till din SkiErg."
plist_set LSApplicationCategoryType "public.app-category.sports-games"
# Signeras utan Apple-utvecklarkonto ("ad hoc"), så att appen går att starta på Apple Silicon.
codesign --force --deep --sign - "$APP"

echo "== Kontrollerar att appen hittar och laddar banorna"
"$APP/Contents/MacOS/$NAME" --kontrollera

echo "== Gör .dmg-filen"
DMG="$DIST/$NAME-$VERSION-mac-$(uname -m).dmg"
rm -f "$DMG"
rm -rf "$WORK/dmg"
mkdir -p "$WORK/dmg"
cp -R "$APP" "$WORK/dmg/"
ln -s /Applications "$WORK/dmg/Program"
hdiutil create -quiet -volname "$TITLE" -srcfolder "$WORK/dmg" -fs HFS+ -format UDZO "$DMG"

echo
echo "Klart:"
echo "  $APP"
echo "  $DMG  ($(du -h "$DMG" | cut -f1))"
echo "Appen fungerar på Macar med samma sorts processor som den här ($(uname -m))."
