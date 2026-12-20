# Banor som spelet inte kan läsa

Här ligger kartor där spelet inte lyckas läsa banan (start, kontroller i ordning
och mål), oftast för att banan går utanför kartbilden. De är flyttade hit från
`src/main/resources/courses/` så att de inte finns med i spelet alls.

- `svenska/2026/D21/SkidO, Svenska cupen, #1, lång, D21 Elit, 2026-11-28` – benen
  går utanför kartan och spelet kan inte följa dem.
- `svenska/2026/H21/SkidO, Svenska cupen, #9, lång, H21 Elit, 2026-03-21` och
  `svenska/2026/D21/SkidO, Svenska cupen, #9, lång, D21 Elit, 2026-03-21` (SM
  lång, Järpen) – 34–36 kontroller med många ben som korsar varandra och
  kontroller som tas två gånger. Spelet hittar inte alla ben (H21) eller ingen
  starttriangel (D21). Höjddatan för området (`N63E013`) ligger redan i spelet.
- `svenska/2026/H21/SkidO, Svenska cupen, #10, sprint, H21 Elit, 2026-03-22` och
  `svenska/2026/D21/SkidO, Svenska cupen, #10, sprint, D21 Elit, 2026-03-22`
  (JSM sprint, Järpen) – liten kartbild med tunna, bleka banlinjer. Spelet
  räknar i flera minuter utan att hitta banan.

Vill du prova en karta igen: flytta tillbaka den till samma mapp under
`src/main/resources/courses/`. Spelet kontrollerar den då automatiskt när det
startar, och visar den bara om banan går att läsa.
