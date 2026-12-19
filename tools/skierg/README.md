# SkiErg till spelet

Välj **Spela via SkiErg** på startskärmen. Då kommer farten från hur fort du
drar. Spelet lyssnar efter
SkiErgens fart på UDP-port `47321` på den här datorn. Ett litet hjälpprogram
läser SkiErgen och skickar farten dit, så spelet bryr sig inte om hur
SkiErgen är ansluten.

Utan SkiErg är **mellanslag ett drag**: ju tätare du trycker, desto fortare
går det (cirka 40 tryck i minuten ger normal fart).

## Concept2 SkiErg med PM5 (Bluetooth)

1. Välj **Spela via SkiErg** på startskärmen.
2. Tryck på **Anslut SkiErg** (ovanför farten, under kartan).
3. Första gången installerar spelet Bluetooth-stödet (Python-biblioteket
   `bleak`) om det saknas. Det tar ungefär en minut och behöver internet.
   Python 3 måste finnas på datorn (python.org).
4. Slå på mätaren så att skärmen tänds. Spelet söker och listar mätarna i
   närheten. Tryck på din.
5. Dra i SkiErgen: fönstret visar farten när den kommer fram. Tryck **Klar**.

Spelet kommer ihåg mätaren och ansluter till den själv nästa gång du väljer
SkiErg. Tappar mätaren anslutningen försöker spelet igen av sig självt. Mätaren
får inte vara ansluten till en annan app samtidigt (till exempel ErgData).

Första gången frågar macOS om programmet du startar spelet från (IntelliJ
eller Terminal) får använda Bluetooth. Svara ja. Svarade du nej: öppna
Systeminställningar → Integritet och säkerhet → Bluetooth och slå på det.

Bluetooth-delen sköts av `src/main/resources/skierg/skierg_bridge.py`, som
spelet startar själv. Det går också att köra för hand:

```sh
pip install bleak
python3 src/main/resources/skierg/skierg_bridge.py
```

Det är inte provat mot en riktig SkiErg än. Det följer Concept2:s beskrivning
av PM5:ans Bluetooth (fart och tempo i "additional status"). Fungerar det inte,
skriv vad fönstret säger.

## Prova utan SkiErg

```sh
python3 src/main/resources/skierg/skierg_bridge.py --demo
```

skickar en påhittad fart som går upp och ner, så du ser att spelet tar emot
den. `bleak` behövs inte för det. Startar du spelet med
`-Dskierg.demo=true` visar **Anslut SkiErg** en påhittad mätare.

## Fart

Du åker exakt så långt på kartan som SkiErgen säger: 2:00 per 500 m på
SkiErgen är 500 m på kartan på 2 minuter, och spelet går i verklig tid. Innan
du startar kan du välja att åka fortare än du drar, från +5 % till +300 %
i steg om 5 %. Vid +100 % blir 2:00 på SkiErgen 1:00 per 500 m på kartan, vid
+300 % 0:30. Spår och lutning
ändrar inte farten.

## Annan anslutning

Andra program kan skicka till spelet också. Skicka UDP-meddelanden till
`127.0.0.1:47321` som text:

```text
speed=4.21 spm=38
```

`speed` är farten i m/s och `spm` tempot i drag per minut. Skicka några gånger
i sekunden. Kommer inget på 3 sekunder räknas det som att du slutat dra.
