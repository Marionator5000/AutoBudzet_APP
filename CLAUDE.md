# Superpowers: moje zasady (mają pierwszeństwo przed skillami)

* Używaj skilla, gdy wyraźnie pasuje do zadania, a nie przy „1% szans”. Na pytania i przy drobnych zmianach odpowiadaj lub działaj od razu.
* brainstorming i writing-plans: tylko przy nowych funkcjach i większych zmianach.
* Testuj to, co zmieniłeś; pełny zestaw testów raz, na końcu. Nie powtarzaj testów, które przeszły, jeśli kod się nie zmienił.
* Przy migracjach i trudnych bugach sprawdzaj tyle, ile trzeba.
* Nie pisz, że coś działa, jeśli tego nie sprawdziłeś.
* Subagentów używaj tylko przy dużych, niezależnych zadaniach.
* Nie rozszerzaj zakresu; inne pomysły wypisz na końcu.

# AutoBudżet: zasady projektu

Prywatna aplikacja na Androida do kosztów auta, dla jednej osoby (Kotlin, Compose, Room). `core` to liczenie i rozumienie danych bez Androida, `app` to ekrany, baza, kopie na Dysku i aktualizacje. Rozmowa z właścicielem: po polsku, prostym językiem, bez żargonu, w formach neutralnych płciowo.

## Wersje i wydania

* Numer jest tylko w `version.properties`: `versionCode=30` to 0.030, a każda następna wersja ma o 1 więcej.
* Opis wersji to sekcja `## 0.0NN` na górze `CHANGELOG.md`: krótko, z punktu widzenia użytkownika.
* **Push do `main` z nowym numerem i opisem od razu wydaje wersję** na telefon (`.github/workflows/wydanie.yml`). Podnoś numer na `main` tylko wtedy, gdy właściciel powie, żeby wydać. Praca w toku idzie na osobną gałąź; ta niczego nie uruchamia.
* Uwagi właściciela i ich stan są w `docs/uwagi.md`; po zrobieniu uzupełnij wiersz.
* Nowy ekran albo większa zmiana wyglądu: najpierw makieta do zatwierdzenia.

## Testy

* Wszystko: `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug`. Jedna klasa: `./gradlew :app:testDebugUnitTest --tests '*NazwaTest'`.
* Testy ekranów zapisują zrzuty w `app/build/zrzuty`; po zmianie wyglądu obejrzyj je.
* Zmiana tabel: nowa wersja bazy, przejście ze starej, plik w `app/schemas` i test przejścia. Zmiana pliku kopii: nowa wersja formatu, a stare kopie nadal muszą się wczytywać.

## Repozytorium jest publiczne

* Nigdy nie dodawaj klucza podpisu, haseł, prawdziwych wpisów, kwot kredytu, numerów rejestracyjnych, VIN, paragonów ani zdjęć. `docs/uwagi.md` też widzi każdy. Testy mają dane zmyślone.
* GitHub Actions: tylko `ubuntu-latest`, jedno zadanie naraz, bez plików wynikowych, LFS i Packages, żeby nie zużywać limitów konta.

## Skille w `.claude/skills`

Kopie z oficjalnego repozytorium Google [android/skills](https://github.com/android/skills) (Apache 2.0), stan `c3391a1` z 24 grudnia 2026, bez zmian w treści. Aktualizacja to podmiana całego katalogu. Zasady z tego pliku mają pierwszeństwo.

* `r8-analyzer`: przy zmianach w zmniejszaniu pliku wydania i po dodaniu biblioteki, która go powiększa. Zamiast samego raportu napisz wnioski po polsku. `app/proguard-rules.pro` celowo ma `-dontobfuscate` i `-dontoptimize`, bo inaczej „Opis błędów” z telefonu byłby nie do odczytania.
* `camerax`: przy zmianach w skanowaniu licznika i paragonu (`ui/scan`).
* `android-permissions-security`: przy zmianach w `AndroidManifest.xml`, zgodach na aparat, mikrofon i powiadomienia oraz w instalowaniu aktualizacji (`update/UpdateInstaller.kt`).
