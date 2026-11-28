# Auto Mining Bot + AutoPay (Fabric, Minecraft 1.21.11)

Mod kliencki: auto-kopanie wybranych bloków/rud w boxie 3D + AutoPay (/pay) z GUI.

## Jak zbudować .jar (najprościej, bez instalowania czegokolwiek)
1. Utwórz repozytorium na GitHubie i wrzuć do niego zawartość tego folderu.
2. Zakładka **Actions** -> workflow **build** -> po zakończeniu pobierz artefakt **AutoMiningBot-jar**.
3. Wrzuć `auto-mining-bot-1.0.0.jar` (nie `-sources`) do `.minecraft/mods` razem z Fabric Loader 0.18.2+ i Fabric API.

## Budowanie lokalnie
Java 21 + Gradle 9.2+: `gradle build` -> `build/libs/auto-mining-bot-1.0.0.jar`

## Użycie
- `/pos1`, `/pos2` – zaznaczają pozycje (stoisz w miejscu rogu), razem tworzą box 3D (granice = cząsteczki)
- `/bot gui` (lub samo `/bot`) – GUI: KOPANIE (lista wszystkich bloków, szukajka, "Wszystkie rudy"), BOX, AUTOPAY, USTAWIENIA
- `/bot start`, `/bot stop`, `/bot status`
- AutoPay: nick, kwota, komenda (domyślnie /pay), interwał (domyślnie 300 s). START i TEST wymagają potwierdzenia (drugie kliknięcie).
- Config: `config/autominingbot.json`

Bot kopie najbliższy zaznaczony blok w boxie; jeśli coś blokuje drogę, kopie przeszkodę (tunel; można wyłączyć).
Zatrzymuje się przy niskim HP / lawie. Używa aktualnie trzymanego narzędzia.
