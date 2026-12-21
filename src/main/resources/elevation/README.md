# Höjddata

Höjdfilerna här ger spelet uppförs- och nedförsbackar. Det är rutor på 1 × 1
grad i SRTM-format (`.hgt`, gärna zippade en och en), med namn efter rutans
sydvästra hörn: `N65E019.zip` täcker 65–66° N och 19–20° E.

Här ligger bara de rutor som banorna i spelet behöver, så att spelet blir litet.
Hela Sverige och hela Norges fastland ligger i mappen `hojddata/` i projektet. Den byggs inte in i
spelet, men spelet letar där också när det körs från projektmappen (som i
IntelliJ). Lägger du till en bana i ett nytt område räcker det alltså att köra
den. Ska spelet fungera utan `hojddata/`, kopiera hit rutan som täcker kartan.

Spelet skriver en varning i terminalen när ingen höjdfil täcker en karta. Då
används höjden från GPX-filen om den har någon, annars räknas marken som plan.

## Källa och licens

*Digital LiDAR Terrain Model of Sweden, 3 arcseconds, version 2*, sammanställd
av Sonny, <https://sonny.4lima.de>, licens CC BY 4.0
(<https://creativecommons.org/licenses/by/4.0/>). Bygger på Lantmäteriets
*Höjddata, grid 50+*.

*Digital LiDAR Terrain Model of Norway_Mainland, 3 arcseconds, version 2*, sammanställd av Sonny,
<https://sonny.4lima.de>, licens CC BY 4.0. Bygger på Kartverkets *Høydedata, DTM 10 meter*. Rutan
`N61E010.zip` täcker Sjusjøen.
