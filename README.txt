AutoWystaw 1.1 - Fabric 1.21.11 (client-side)

BUDOWANIE
1. https://fabricmc.net/develop/template/ -> Minecraft 1.21.11, mappings: Yarn (jeśli jest wybór),
   package "pl.autowystaw", mod id "autowystaw". Fabric API zaznaczone.
2. Wrzuć do projektu (nadpisując):
   src/main/java/pl/autowystaw/AutoWystaw.java, ConfigScreen.java, mixin/InGameHudMixin.java
   src/main/resources/fabric.mod.json, autowystaw.mixins.json, assets/autowystaw/lang/*.json
3. ./gradlew build -> jar w build/libs/ (bez "-sources"). Do .minecraft/mods + Fabric API.
4. Jeśli istnieje stary config/autowystaw.json - skasuj go.

OBSŁUGA
- /aw  (lub /autowystaw)  -> otwiera GUI (albo klawisz Prawy Shift)
- /aw start, /aw stop     -> włącz/wyłącz (albo klawisz R)
- /aw add <ilość> <cena> <sekundy> -> dodaje item z ręki, np. /aw add 1 9999 60
- /aw list, /aw clear
Mod wybiera slot hotbara z itemem (np. 1 = 16 pereł) i wpisuje /wystaw <ilość> <cena>, np. /wystaw 1 9999.
Po czasie zdejmuje ofertę przez /ah -> enderchest -> item i wystawia znowu.
