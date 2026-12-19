# Bygger spelet som en Windows-app (en mapp med Skidorienteringsspelet.exe och inbyggd Java) och packar den
# i en zip-fil att skicka. Körs på en Windows-dator:
#
#   powershell -ExecutionPolicy Bypass -File tools\app\bygg-windows-app.ps1
#
# Resultatet hamnar i dist\Skidorienteringsspelet-<version>-windows.zip
$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..\..")
$Name = "Skidorienteringsspelet"
$Work = "target\app"

$MvnArgs = @("-q", "clean", "package")
if ($env:UPDATES_REPO) { $MvnArgs += "-Dupdates.repo=$($env:UPDATES_REPO)" }
& mvn @MvnArgs
if ($LASTEXITCODE -ne 0) { throw "Bygget misslyckades" }

$Version = (Select-String -Path "target\classes\app.properties" -Pattern "^version=(.*)$").Matches[0].Groups[1].Value
Write-Host "== Version $Version"

Remove-Item -Recurse -Force $Work, "dist\$Name" -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$Work\input", "dist" | Out-Null
Copy-Item "target\$Name.jar" "$Work\input\"
java tools\app\MakeIcon.java "$Work\$Name.ico"

jpackage --type app-image --dest dist --name $Name --app-version $Version --vendor "Elias" `
    --description "Elias skidorienteringsspel" --icon "$Work\$Name.ico" `
    --input "$Work\input" --main-jar "$Name.jar" --main-class com.skidorientering.Skidorienteringsspelet `
    --add-modules java.base,java.desktop,java.net.http,jdk.zipfs,jdk.localedata `
    --jlink-options "--strip-debug --no-header-files --no-man-pages --strip-native-commands --include-locales=en,sv" `
    --java-options "-XX:MaxRAMPercentage=60"
if ($LASTEXITCODE -ne 0) { throw "jpackage misslyckades" }

$Zip = "dist\$Name-$Version-windows.zip"
Remove-Item -Force $Zip -ErrorAction SilentlyContinue
Compress-Archive -Path "dist\$Name" -DestinationPath $Zip
Write-Host "Klart: $Zip"
