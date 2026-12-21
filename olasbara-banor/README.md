# Banor som spelet inte kan läsa

Här ligger kartor där spelet inte lyckas läsa banan (start, kontroller i ordning
och mål), oftast för att banan går utanför kartbilden. De är flyttade hit från
`src/main/resources/courses/` så att de inte finns med i spelet alls.

- `svenska/2026/D21/SkidO, Svenska cupen, #1, lång, D21 Elit, 2026-11-28` – benen
  går utanför kartan och spelet kan inte följa dem.

Vill du prova en karta igen: flytta tillbaka den till samma mapp under
`src/main/resources/courses/`. Spelet kontrollerar den då automatiskt när det
startar, och visar den bara om banan går att läsa.

Går banan inte att läsa alls kan den skrivas in för hand: en textfil bredvid
kartan med samma namn och `.bana.txt` i stället för `.png`, med start,
kontroller i ordning och mål i kartbildens pixlar. Se
`com.skidorientering.models.HandCourse` och SM-banorna från Järpen 2026 som
exempel.
