# GPX-filer från tävlingarna

Lägg en GPX-fil för varje tävling här, i en mapp för året, till exempel
`gpx/2026/`. Spelet kopplar ihop den med kartorna för
samma tävling, i alla klasser (H21, D21 …), och räknar ut hur fort åkaren tar sig
fram plant, uppför och utför.

## Namn

```text
<Tävling>, #<nr>, <distans>, <ÅÅÅÅ-MM-DD>.gpx
```

Exempel som hör till kartorna i `svenska/2026/H21` och `svenska/2026/D21`:

```text
gpx/2026/Svenska cupen, #1, lång, 2026-11-28.gpx
gpx/2026/Svenska cupen, #2, sprint, 2026-11-29.gpx
```

- `<Tävling>`, `<distans>` och datumet ska vara samma som i kartans namn
  (stora och små bokstäver spelar ingen roll, `lång` och `långdistans` räknas
  som samma).
- `#<nr>` får utelämnas om tävlingen bara har en deltävling.
- Ett `SkidO, ` först i namnet går också bra, som i Livelox-namnen.

Filer som inte följer mönstret, eller som inte hör till någon karta, hoppas över
och en varning skrivs ut i terminalen.

## Filen

- Filen måste ha tid (`<time>`) för varje punkt. Spelet lägger spåret på kartan
  med hjälp av KMZ-filen och mäter hur fort du åkte på breda och smala spår.
- GPX från Livelox saknar höjd (`<ele>`). Då tar spelet höjden för varje punkt
  från höjddatan (se `../../elevation/README.md`) och mäter hur fort du åkte
  uppför och utför. Har filen egen höjd, som från Garmin eller Strava, används
  den.
- Ta helst bara själva loppet, utan uppvärmning. Stopp räknas inte med.

## Utan GPX-fil

Banor utan GPX-fil får standardfart från GPX-banorna: medelfarten på brett och
smalt spår i GPX-spåren med samma distans (sprint, medel, lång), eller i alla
GPX-spår om ingen har samma distans. Den sparas i `standardfart.properties` och
mäts om av `tools/webb/exportera.sh` när du lägger till GPX-filer. Utanför
spåren går det 25 % av farten på brett spår. Med höjddata går det ungefär hälften så
fort i en 10 % uppförsbacke och 40 % fortare i en 10 % nedförsbacke. Vill du att spelet ska gå fortare eller
långsammare än loppet, ändra `SPEED_BOOST_PERCENT` i `RaceSetup.java` (nu 21 %,
alltså 21 % snabbare än loppet). I läget "Följ spåren" går det 50 % fortare
till.
