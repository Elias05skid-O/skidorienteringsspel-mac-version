# Nya banor – inkorg

Lägg filerna för nya banor här, precis som de kommer, utan att byta namn eller
sortera dem. Säg sedan till Claude "lägg in de nya banorna".

## Vad du lägger här

- **Kartbilden (PNG)** och **KMZ-filen** från Livelox för varje klass, till
  exempel H21 och D21. De behövs alltid, och båda för samma bana.
- **GPX-filen** från loppet, om du har en. Då används din riktiga fart. Den är
  frivillig.
- Skriv gärna i chatten om tävlingen är **nationell eller internationell**, om
  det inte syns på namnet.

## Vad Claude gör sedan

1. Kontrollerar namnen och lägger till tävlingsdagen om den saknas.
2. Flyttar kartorna till `src/main/resources/courses/<svenska|internationella>/<år>/<klass>/`
   och GPX-filen till `src/main/resources/courses/gpx/<år>/`.
3. Kopierar höjddata från `hojddata/` om kartan ligger i ett nytt område.
4. Kontrollerar att spelet kan läsa banan. Går den inte att läsa läser Claude av
   start, kontroller och mål från kartan och skriver in banan för hand (en
   `.bana.txt`-fil bredvid kartan). Annars hamnar den i `olasbara-banor/` med en
   förklaring.
5. Exporterar banorna till webbversionen och skickar upp båda projekten till
   GitHub och Bitbucket, så att webbsidan uppdateras. Mac-appen byggs om om du vill.

Mappen töms när banorna är inlagda. Inget här skickas upp till GitHub eller
Bitbucket utom den här texten.

## datum
#5 = 2026-01-31
#6 = 2026-01-31
sprinten i sundsvall 2026-02-14
Sjusjørennet 2025: sprint 2025-12-13 (antaget), mellom 2025-12-14 (Livelox)
Sjusjøen Ski-O-helg 2026: sprint 2026-12-19 (lördag), mellom 2026-12-20 (söndag) enligt Kondis
