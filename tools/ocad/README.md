# Kartor från OCAD

Så kom kartan till *Förberedelser Lillehammer VM* (`courses/internationella/2027/H21/`). Kartan är en PDF, och
till den finns OCAD-filen. Bara kartan behövs, ingen bana: filen `.bana.txt` säger `bara karta`, och
webbversionen lägger en ny sprint, medeldistans eller långdistans på spårsystemet varje gång.

1. **Kartbilden.** Rendera PDF:en så att en pixel blir 1,25 m:
   `swift render.swift karta.pdf hel.png <15·25,4/72/1,25>` (för 1:15000), och skär bort den vita kanten med
   `sips -c <höjd> <bredd> --cropOffset <y> <x>`.
2. **Var den ligger.** OCAD-filens sträng 1039 ger skala, nollpunkt och projektion, till exempel
   `m15000 x583000 y6778000 a0 e25832` (1:15000, UTM 32N). Sidan i PDF:en är OCAD-kartans yta med 0,5 mm
   kant. `georef.py` räknar ut mitten och hörnen och skriver `doc.kml`. Lägg den och en liten kopia av
   bilden (`files/map.png`) i en `.kmz` med samma namn som kartan. Då får kartan rätt skala och höjder (lägg
   höjdrutan i `src/main/resources/elevation/`).
3. **Spåren.** `python3 ocdlines.py karta.ocd linjer.txt` läser skidspåren (symbol 801–813) som linjer i
   kartbildens pixlar. `java SparBild.java linjer.txt - karta.spar.png <bredd> <höjd> mask` ritar
   *spårbilden*: bredspår (801, 802) tjocka och smalspår (803, 804) smala. Spelet läser spåren från den i
   stället för att gissa från kartbilden (`CourseCatalog.loadTrailPicture`). Med `overlay` i stället för
   `mask` och kartbilden i stället för `-` syns varje symbol i egen färg över kartan, så att man ser att det
   stämmer.

Siffrorna för var bilden skars ut (`X0`, `Y0` i `georef.py` och `ocdlines.py`) gäller Lillehammerkartan; för
en ny karta mäts de på nytt.
