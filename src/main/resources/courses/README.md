# Banor

Lägg kartorna som spelet ska kunna använda här. Spelet hittar dem själv och
visar dem på skärmen "Välj bana".

```text
courses/
  svenska/                    <- nationella tävlingar
    2025/                     <- ett år
      H21/                    <- en klass
        SkidO, Svenska cupen, #1, sprint, H21 Elit, 2025-11-29.png
        SkidO, Svenska cupen, #1, sprint, H21 Elit, 2025-11-29.kmz
        SkidO, Svenska cupen, #2, medel, H21 Elit, 2025-11-30.png
        SkidO, Svenska cupen, #2, medel, H21 Elit, 2025-11-30.kmz
      D21/
    2026/
      H21/
      D21/
  internationella/            <- internationella tävlingar, samma uppdelning
  gpx/                        <- GPX från loppen, se gpx/README.md
    2026/
```

## Lägga in en ny bana

1. Exportera kartbilden (PNG) och KMZ-filen från Livelox.
2. Lägg båda i mappen för år och klass, till exempel `svenska/2026/H21/`.
   Finns inte mappen, skapa den.
3. Se till att namnen slutar med tävlingsdagen, se nedan. Livelox lägger
   ibland inte till datumet, och då måste du skriva dit det själv.
4. Lägg gärna GPX-filen från loppet i `gpx/<år>/`, se `gpx/README.md`.

Starta spelet: banan syns under sitt år och sin tävling. Deltävlingar som går
på samma ställe blir en del, till exempel "Svenska cupen #1–#2" och "Svenska
cupen #3–#4" (spelet ser det på KMZ-filernas position). Stämmer något inte
skriver spelet en varning i terminalen.

Banor där spelet inte kan läsa banan från kartan visas inte i banvalet. Spelet
kontrollerar alla banor första gången det startar och sparar svaren i
`~/.skidorienteringsspelet/banor.properties`, så att det går fort sedan. En ny
eller ändrad karta kontrolleras automatiskt. Vill du kontrollera alla igen,
ta bort filen.

Kartor som aldrig går att läsa är flyttade ut ur spelet, till mappen
`olasbara-banor/` i projektets rot.

Spelet klarar sig själv med det mesta:

- Mycket detaljerade kartor, som sprintkartor exporterade i hög upplösning,
  görs mindre när de läses in. En stor karta skärs till banan med 300 m
  marginal, så att spelet går snabbt.
- Kontroller som tas flera gånger (som `7/14-57`), avklippta ben och ben som
  bara är ritade en bit ut från kontrollen går bra. Går banan att ta i flera
  ordningar läser spelet kontrollsiffrorna på kartan.
- Höjddata: ligger kartan i ett nytt område, kopiera rutan som täcker den från
  `hojddata/` till `src/main/resources/elevation/`, se README där.

## Bara en karta (Förberedelser Lillehammer VM)

En karta utan egen bana: filen `<kartans namn>.bana.txt` har raden `bara karta`
(och en start, en kontroll och ett mål vid arenan, för att filen ska gå att
läsa). Webbversionen visar då Sprint, Medeldistans och Långdistans i banvalet
och lägger en ny bana på spårsystemet varje gång.

Går spåren inte att läsa bra ur kartbilden kan en *spårbild* ligga bredvid,
`<kartans namn>.spar.png`: lika stor som kartbilden, bara spåren i grönt på
vitt, bredspår tjocka (6 px) och smalspår smala (3 px). Spelet läser då
spåren från den. Lillehammerkartans spårbild och KMZ-fil är gjorda från
OCAD-filen, se `tools/ocad/README.md`.

## Namnen

Spelet förstår två sorters namn:

```text
SkidO, <Tävling>, #<nr>, <distans>, <Klass>, <ÅÅÅÅ-MM-DD>.png   (Livelox)
<KLASS>-<distans>-<Ort>-<ÅÅÅÅ-MM-DD>.png                         (eget namn)
```

- `#<nr>` är deltävlingen och får utelämnas om tävlingen bara har en.
- `<distans>` är till exempel `sprint`, `medel` eller `lång`. Det Livelox
  lägger till efter ett plus hoppas över, så `sprint + publiktävling` räknas
  som `sprint`.
- `<Klass>` får skrivas som Livelox gör, till exempel `H21 Elit` eller
  `H 21 E`. Det är mappen som bestämmer klassen.
- Datumet sist är tävlingsdagen. Året i datumet ska vara samma som mappens
  år, annars varnar spelet.

KMZ-filen ska heta exakt som bilden, fast med `.kmz`. Den säger var kartan
ligger på jorden, så att GPX-spåret och höjddatan kan läggas på kartan och
spelet vet kartans skala.

Filer med andra namn hoppas över, och en varning skrivs ut i terminalen.
Använd bara kartor du har tillstånd att använda.

## Fart

Spelet läser de gröna spåren på kartan: tjocka linjer är breda spår, tunna
eller streckade är smala spår. Med en GPX-fil från loppet i `gpx/` används din
riktiga fart på varje sorts spår, annars en standardfart från GPX-banorna med
samma distans.
