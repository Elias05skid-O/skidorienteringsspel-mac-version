# Spelet som app

## Bygga appen på din Mac

```sh
tools/app/bygg-mac-app.sh
```

Det tar ett par minuter. Sedan finns i mappen `dist/`:

- `Skidorienteringsspelet.app`: appen. Dra den till **Program** för att ha
  den som en vanlig app i Launchpad och Dock.
- `Skidorienteringsspelet-<version>-mac-arm64.dmg`: samma app i en fil att
  skicka till kompisar.

Appen har Java inbyggd, så den som får den behöver inte installera något
(utom för SkiErg, se nedan). Den fungerar på Macar med Apple-processor (M1
och senare). Macar med Intel-processor och Windows behöver egna versioner, som
måste byggas på en sådan dator (Windows: `tools/app/bygg-windows-app.ps1`).

## Om något inte fungerar i appen

Appen har ingen Terminal att skriva fel i, så den skriver dem i
`~/.skidorienteringsspelet/logg.txt` (i din hemmapp). Byggskriptet kontrollerar
också att den färdiga appen hittar och kan ladda banorna innan den packas.

## Ny version

1. Höj `<version>` i `pom.xml`, till exempel från `1.0.0` till `1.0.1`
   (små ändringar) eller `1.1.0` (nya saker).
2. Bygg appen igen och skicka den nya `.dmg`-filen.

Versionen syns längst ner på startskärmen, så du och dina kompisar ser vilken
version ni har.

## Uppdateringskontroll (avstängd)

Spelet kan fråga GitHub om det finns en nyare version och då visa knappen
**Ny version … finns – ladda ner** på startskärmen (se `UpdateCheck.java`).
Den är avstängd, eftersom koden ligger på Bitbucket. Den slås på genom att
ange ett publikt GitHub-repo med releaser när appen byggs:

```sh
UPDATES_REPO=användarnamn/repo tools/app/bygg-mac-app.sh
```

## Till kompisarna: så installerar du spelet

**Mac**

1. Öppna `.dmg`-filen och dra **Skidorienteringsspelet** till **Program**.
2. Första gången säger macOS att appen inte kan kontrolleras, eftersom den
   inte kommer från App Store eller en betald Apple-utvecklare. Klicka på
   **Klar** (inte "Flytta till papperskorgen").
3. Öppna **Systeminställningar → Integritet och säkerhet**, scrolla ner och
   klicka på **Öppna ändå** vid Skidorienteringsspelet. Bekräfta.

Därefter startar den som vanligt. Hjälper inte det, kör det här en gång i
Terminalen:

```sh
xattr -dr com.apple.quarantine /Applications/Skidorienteringsspelet.app
```

Välj rätt fil: `mac-arm64` för Macar med Apple-processor (M1, M2, M3 …) och
`mac-x86_64` för äldre Macar med Intel-processor. Vilken du har står under
 → **Om den här datorn**.

**Windows**

Packa upp zip-filen och starta `Skidorienteringsspelet.exe` i mappen. Säger
Windows att det skyddat datorn: klicka på **Mer information → Kör ändå**.

**SkiErg**

Bluetooth-anslutningen till SkiErgen behöver Python 3 på datorn (gratis från
python.org). Första gången du ansluter erbjuder spelet sig att installera det
som behövs för Bluetooth. Utan SkiErg spelar du med mellanslag, och då behövs
inget extra.
