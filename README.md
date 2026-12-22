# Skidorienteringsspelet

Ett skidorienteringsspel på riktiga tävlingskartor. Du styr en åkare på kartan,
och farten följer spåren: snabbast på breda spår, långsammare på smala och
långsammast utanför spåren. Det gröna rutnätet (stora preparerade områden, som
vid stadion och målet i Falun) känns igen (`SkiAreas.java`) och går lika fort
som ett brett spår när man genar; i Följ spåren läses det som förut. Finns en GPX-fil från loppet används din riktiga
fart. Uppför går det långsammare och utför fortare, med höjden från en
terrängmodell över hela Sverige (se `src/main/resources/elevation/README.md`).

## Starta

Kör `src/main/java/com/skidorientering/Skidorienteringsspelet.java`, eller bygg
och kör JAR-filen:

```sh
mvn package
java -jar target/Skidorienteringsspelet.jar
```

Som en riktig app på datorn, att ha i Program och skicka till kompisar:

```sh
tools/app/bygg-mac-app.sh
```

Se `tools/app/README.md`, också för nya versioner och hur du skickar spelet till kompisar.

## Banan

Spelet läser banan direkt från den lila banan på kartbilden: starttriangeln,
kontrollringarna, målet (två ringar i varandra) och linjerna mellan dem, som
visar i vilken ordning kontrollerna ska tas.

- Pilen börjar i starttriangeln och pekar mot kontroll 1.
- Kartan visar en sträcka i taget och vrids så att sträckan pekar uppåt: där
  du kommer ifrån nere i mitten och nästa kontroll uppe i mitten, med plats
  runt om för vägvalen. När du stämplar vrids kartan till nästa sträcka.
  Piltangenterna följer skärmen, så "upp" är alltid uppåt på skärmen.
- Nästa kontroll har en röd ring. Du måste åka nära mitten av kontrollen
  (innanför den lilla röda ringen) för att stämpla. Det räcker inte att komma
  innanför den lila ringen.
- Kontrollerna måste tas i ordning. Målet räknas först när alla är tagna, och
  då stannar klockan.
- Panelen till höger visar sträcktid och total tid för varje kontroll.

Om kartbilden är beskuren så att banan går utanför bilden hoppar spelet över
kontrollerna som inte syns. Det drar ett eget sträck mellan kontrollerna före
och efter dem och numrerar om kontrollerna. Vilket ben som kommer tillbaka var
avgörs med GPX-filen från loppet. Går banan inte att läsa åker du fritt, och
spelet säger varför.

## Två sätt att åka

När du har valt bana väljer du hur du vill åka:

- **Fri åkning – gena där du vill**: du styr själv och kan gena utanför
  spåren, med tangenterna eller genom att klicka på kartan dit du vill åka.
- **Följ spåren – välj väg i korsningarna**: åkaren följer de gröna spåren
  själv, 50 % snabbare. Du väljer bara väg i nästa korsning. Utan val åker den
  så rakt fram som möjligt, och den stannar där det inte går rakt fram.
  Spelet gör om spåren till ett nät av korsningar, så i varje korsning kan du
  ta alla spår utom det du kom ifrån, även skarpa svängar bakåt. "Höger" är
  spåret längst till höger, "vänster" spåret längst till vänster och "rakt
  fram" spåret i mitten. Har korsningen bara två vägar och båda går framåt
  (en gaffel) är vänster och höger de två grenarna. Finns inte det du valt i
  korsningen sparas valet till nästa. Där spåren korsar varandra blir det
  ibland flera punkter tätt ihop i nätet; de räknas som en korsning, så det
  spelar ingen roll vilket håll du kommer ifrån. Åkaren glider exakt längs
  nätet från korsning till korsning, så ingen korsning kan missas, hur fort
  det än går. Glapp i streckade spår och spårbitar som döljs av kontrollringar
  eller banlinjer kopplas ihop med spåret bredvid. Ett kort snett streck i ett
  streckat spår, som annars kan ätas upp när spåren tunnas ut till en linje
  (det hände i Arvidsjaur), ritas om som ett rakt streck så att spåret hänger
  ihop (`restoreDashes` i `TrailGraph`). Har kartan en egen spårbild (som
  Lillehammer) fylls bara mycket små glapp i, så att parallella spår tätt
  intill varandra hålls isär (`TrailLines.PICTURE_GAP`).

## SkiErg

Välj **Spela via SkiErg** på startskärmen. Du väljer bana på samma sätt, och
under kartan väljer du hur fort det ska gå:

- **Verklig fart**: du åker exakt så långt på kartan som SkiErgen säger. Drar
  du 2:00 per 500 m åker du 500 m på kartan på 2 minuter. Spelet går då i
  verklig tid.
- **+5 % till +300 %** (i steg om 5 %): fortare än du drar. Vid +100 % blir
  2:00 på SkiErgen 1:00 per 500 m på kartan, vid +300 % 0:30.

Spår och lutning ändrar inte farten med SkiErgen, det är din dragning som är
farten. Åkaren följer spåren precis som i **Följ spåren**: A eller ← svänger
vänster i nästa korsning, D eller → höger, W eller ↑ rakt fram och S eller ↓
vänder. Utan SkiErg är mellanslag ett drag.
Kameran visar sträckan du åker så stort som möjligt, alltid med kontrollen och
en väg dit längs spåren i bild (den zoomar ut om vägen går långt runt). När
ingen korsning är kvar före kontrollen glider nästa sträcka in också. Ligger en
kontroll eller målet utanför spåren räcker det att åka förbi närmaste ställe på
spåren.
Tryck på **Anslut SkiErg** under kartan för att ansluta SkiErgen via
Bluetooth; spelet söker, listar mätarna och kommer ihåg din till nästa gång.
Se `tools/skierg/README.md`.

## Styra

Fri åkning:

| Tangent | Gör |
|---|---|
| Piltangenterna eller W A S D | Åk (två tangenter samtidigt = diagonalt) |
| Klicka på kartan | Åk raka vägen dit (ett nytt klick byter mål) |
| `+` / `−` | Snabbare / långsammare tempo (1×–16× verklig tid) |
| `R` | Börja om |
| `Esc` | Välj en annan bana |
| Scrollhjulet | Zooma |

Följ spåren:

| Tangent | Gör |
|---|---|
| Mellanslag | Börja åka / stanna / åk vidare |
| `→` eller `D` | Sväng höger i nästa korsning |
| `←` eller `A` | Sväng vänster i nästa korsning |
| `↑` eller `W` | Rakt fram i nästa korsning |
| `↓` eller `S` | Vänd |

SkiErg (från startskärmen):

| Tangent | Gör |
|---|---|
| Dra i SkiErgen, eller mellanslag | Ett drag: ju tätare, desto fortare |
| `→` eller `D` | Sväng höger i nästa korsning |
| `←` eller `A` | Sväng vänster i nästa korsning |
| `↑` eller `W` | Rakt fram i nästa korsning |
| `↓` eller `S` | Vänd |

Fri åkning och Följ spåren:

| Tangent | Gör |
|---|---|
| `Q` / `E` | 10 % mindre / mer kraft |
| `1`–`9`, `0` | 10–90 % kraft, `0` = 100 % |

Kraften (0–100 %) är hur stor del av din toppfart du använder, och den syns som
en stapel uppe till vänster. Du startar på 50 %, som är den vanliga farten;
100 % är dubbelt så snabbt.

När du närmar dig kontrollen zoomar kartan ut så att nästa kontroll också syns,
så att du hinner läsa in dig på nästa sträcka. Kartan vrids först när du
stämplar. Klockan går från start till mål, även när du står
still.

## Lägga till banor

Enklast: lägg PNG-, KMZ- och GPX-filerna i `nya-banor/` och be Claude lägga in dem, se `nya-banor/README.md`.

Se `src/main/resources/courses/README.md` för kartor (PNG + KMZ från Livelox),
`src/main/resources/courses/gpx/README.md` för GPX-filer och
`src/main/resources/elevation/README.md` för höjddata.

## Kod

- `models` – banorna, åkaren och allt som behövs för att åka en bana
  - `gps` – GPX, KMZ, höjd och fart
  - `mapanalysis` – läser spåren från kartbilden
- `views` – fönstren och tangentbordet
- `controllers` – `RaceController` kör loppet
