# AutoBudżet – projekt aplikacji

Zatwierdzony 23 grudnia 2026.

Punkty oznaczone **(moja decyzja)** to szczegóły, o które nie pytałem wprost. Jeśli któryś Ci nie pasuje, zmieniamy go.

## 1. Po co i dla kogo

AutoBudżet to prywatna aplikacja na Androida do zapisywania kosztów jednego auta na benzynę. Ma zastąpić Drivvo, w którym kopia danych wymaga abonamentu, a w wersji darmowej są reklamy.

**Najważniejsze:** historia, wpisywanie wydatków, statystyki.
**Sukces:** bezproblemowa obsługa i niezawodność.

**Czego nie robimy:** reklam, opłat, kont użytkowników, serwera, wersji na iPhone'a, publikacji w Google Play, widżetu, przychodów, ewidencji tras, blokady PIN-em, obsługi elektryków.

**Co byłoby porażką, nawet gdyby reszta działała:**
- utrata wpisu,
- błędne obliczenie,
- kopia, która przestała się robić, a aplikacja tego nie pokazała.

## 2. Wybrane rozwiązania

**Kopia danych**

| Sposób | Za i przeciw | Decyzja |
|---|---|---|
| A. Własny folder na Dysku Google | Automatyczna, widoczna, 10 kopii; wymaga jednorazowej konfiguracji | **Wybrane przez Ciebie** |
| B. Kopia wbudowana w Androida | Bez konfiguracji; tylko ostatnia kopia, niewidoczna, bez gwarancji wykonania | Odrzucone |
| C. Ręczny zapis pliku | Prosta; łatwo zapomnieć | Odrzucone |

**Technologia (moja decyzja)**

| Sposób | Za i przeciw | Decyzja |
|---|---|---|
| Aplikacja natywna w Kotlinie | Najpewniejsze powiadomienia, praca w tle i aparat | **Wybrane** |
| Technologia na Androida i iPhone'a | Potrzebna tylko przy wersji na iPhone'a, której nie będzie | Odrzucone |
| Strona działająca jak aplikacja | Słabsze powiadomienia i kopie w tle | Odrzucone |

## 3. Wygląd

Styl „Duże cyfry” z [makiet](https://claude.ai/artifact/T8QoDzcQhfRWpJdz4pYLZ2): jasne tło, największe liczby, czerwony przycisk. Na razie tylko tryb jasny (uwaga 20). Cały interfejs po polsku.

- Po otwarciu widać **historię**.
- Na górze wąski pasek z nazwą auta i przebiegiem, na dole menu: Historia, Statystyki, plus, Terminy, Więcej (uwagi 18 i 19).
- Każda kategoria główna ma swój kolor, ten sam na wszystkich ekranach.
- Na dole duże koło z plusem; otwiera krótką listę najczęstszych wpisów (uwaga 1 z `docs/uwagi.md`).
- Zakładki, które jeszcze nie działają, są ukryte do czasu ich zbudowania **(moja decyzja)**.
- Makiety obejmują wszystkie główne ekrany: historię, statystyki, terminy, „Więcej”, tankowanie, wydatek, serwis, pierwsze uruchomienie i dane auta. Ekrany rat i zdjęć paragonów pokażę Ci przed etapami 3 i 4.

## 4. Co można zapisać

**Auto.** Wymagane: nazwa, paliwo, przebieg. Opcjonalne: marka, model, rok, rejestracja, VIN, pojemność baku. Aplikacja obsługuje jedno auto; dane są przygotowane na więcej w przyszłości.

**Tankowanie.** Data, przebieg całkowity, cena za litr, kwota, litry, stacja, „Do pełna”, „Pominąłem poprzednie tankowanie”.
- Wpisujesz dwie z trzech wartości (cena, kwota, litry), trzecia liczy się sama. Domyślnie liczą się litry.
- Wartości, które wpiszesz, nigdy nie są poprawiane przez aplikację.
- Stacja podpowiada się z ostatnio używanych.

**Wydatek.** Data, kategoria, kwota, opcjonalnie opis i przebieg. Kategorie: OC/AC, parking, myjnia, autostrady, mandaty, opony, przegląd, inne oraz własne.

**Serwis.** Data, przebieg, opcjonalnie warsztat, lista pozycji z kwotami (np. olej, filtr, robocizna). Suma liczy się sama.

**Zakup auta.** Opłata wstępna, zapłata za auto, raty miesięczne. Dla rat podajesz kwotę, dzień miesiąca, początek i liczbę rat. Aplikacja sama dodaje wpis w dniu raty, a wpis można poprawić lub usunąć **(moja decyzja)**.

**Edycja.** Dotknięcie wpisu otwiera go do poprawy. Usunięcie wymaga potwierdzenia i przez chwilę można je cofnąć **(moja decyzja)**.

## 5. Zasady liczenia

**Spalanie**
- Od pełnego baku do pełnego: wszystkie litry wlane po poprzednim pełnym tankowaniu, łącznie z obecnym, podzielone przez przejechane kilometry i pomnożone przez 100.
- Częściowe tankowanie nie ma własnego spalania; jego litry wchodzą do następnego pełnego.
- „Pominąłem poprzednie” unieważnia odcinek, który kończy się tym wpisem. Jeśli bak jest pełny, od niego zaczyna się nowy odcinek.
- Średnia za okres to suma litrów podzielona przez sumę kilometrów z ważnych odcinków, a nie średnia ze średnich. Odcinek należy do okresu, w którym się zakończył.

**Przebieg**
- Aplikacja porównuje wpis z sąsiednimi według daty, także przy wpisach wstecz.
- Jeśli przebieg nie pasuje, pokazuje ostrzeżenie, ale pozwala zapisać. Zapisany niższy przebieg oznacza nowy licznik: dystans i spalanie liczą się od niego na nowo **(moja decyzja)**.

**Koszt 1 km, zawsze dwie liczby**
- *Koszt jazdy:* paliwo, wydatki i serwis.
- *Koszt z zakupem:* to samo oraz opłata wstępna, zapłata za auto i raty.
- Kwoty liczą się w miesiącu zapłaty. Gdy odczytów przebiegu jest za mało, zamiast liczby widać „za mało danych”.

**Sumy**
- Suma miesiąca w historii obejmuje wszystkie wpisy, razem z ratami **(moja decyzja)**.
- W statystykach zakup auta jest domyślnie wyłączony i można go włączyć przełącznikiem, żeby duża wpłata nie zasłoniła reszty wykresu **(moja decyzja)**.

## 6. Statystyki i eksport

- Okresy: miesiąc, rok, własny zakres.
- Liczby: suma, przejechane kilometry, średnie spalanie, oba koszty 1 km.
- Wykresy: spalanie, cena paliwa, koszty miesięczne, podział na kategorie.
- Eksport do CSV, który otwiera się poprawnie w polskim Excelu: średniki, przecinki dziesiętne, polskie znaki. Zapis we wskazanym miejscu telefonu lub na Dysku.

## 7. Terminy

- Gotowe wzory: przegląd, OC/AC, olej, opony, rozrząd; do tego własne.
- Termin ma datę, przebieg albo jedno i drugie; liczy się to, co nastąpi pierwsze. Może się powtarzać co określoną liczbę miesięcy lub kilometrów.
- Bieżący przebieg jest szacowany z tempa jazdy z ostatnich 90 dni **(moja decyzja)**.
- Powiadomienie: 7 dni albo 300 km wcześniej, a potem drugi raz w dniu terminu, o 9:00 **(moja decyzja)**. Zaległe terminy są wyróżnione na liście.
- „Zrobione” ustawia następny termin i proponuje dodanie wpisu.

## 8. Kopia na Dysku Google

- Folder „AutoBudżet_APP”, automatycznie raz dziennie, jeśli coś się zmieniło. Zostaje 10 ostatnich kopii.
- Przycisk „Zrób kopię teraz” jest potrzebny do testów i przed zmianą telefonu **(moja decyzja)**.
- Kopia z największą liczbą wpisów zostaje zawsze, ponad limit, żeby świeża instalacja nie wypchnęła pełnej historii. Usuwane kopie trafiają do kosza na Dysku.
- Osobna kopia powstaje przed każdą aktualizacją; zostają 3 ostatnie i nie wypychają kopii codziennych **(moja decyzja)**.
- Kopia zawiera wszystko poza zdjęciami paragonów.
- Po wysłaniu aplikacja sprawdza, czy plik na Dysku jest zgodny z oryginałem. Starsze kopie usuwa dopiero wtedy.
- Pusta aplikacja nigdy nie robi kopii, więc świeża instalacja nie nadpisze dobrych danych.
- „Więcej” pokazuje datę ostatniej kopii. Po 3 dniach bez udanej kopii ostrzeżenie pojawia się też w historii.
- Przy pierwszym uruchomieniu wybierasz: zacznij od nowa albo odtwórz z kopii. Przed odtworzeniem obecny stan zapisuje się w telefonie i można do niego wrócić z listy kopii.
- Aplikacja ma dostęp tylko do plików, które sama utworzyła.

## 9. Import z Drivvo

1. Przesyłasz tutaj zrzuty ekranu 44 wpisów, z widoczną datą, przebiegiem, litrami, ceną i kwotą.
2. Przygotowuję z nich plik i oddaję go Tobie. Nie trafia do repozytorium.
3. Aplikacja pokazuje podgląd (liczba wpisów i suma), a zapis następuje po Twoim potwierdzeniu. Powtórzone wpisy są pomijane i wymienione na liście.
4. Porównujemy spalanie z Drivvo. Różnica większa niż 0,1 l/100 km wymaga wyjaśnienia **(moja decyzja)**.

## 10. Wersje i aktualizacje

- Pierwsza wersja ma numer **0.001**, każda następna jest większa o **0.001**. Po 0.999 jest 1.000.
- Każdy plik, który dostajesz do instalacji, ma nowy numer, także przy drobnej poprawce. Numer nigdy się nie powtarza i jest widoczny w „Więcej”.
- Nowa wersja powstaje po każdym etapie, a później tylko przy błędzie lub nowej funkcji. Każda ma krótką listę zmian po polsku.
- Aplikacja raz dziennie sprawdza GitHuba i pokazuje pasek „Jest nowa wersja”. Dotykasz, robi się kopia, potwierdzasz instalację. Nic nie instaluje się samo.
- Jeśli kopia przed aktualizacją się nie uda, aplikacja pyta, czy kontynuować.
- Zepsutą wersję zastępuje następna z poprawką. Android nie pozwala wrócić do starszej bez odinstalowania.
- Klucz podpisu trzymasz w menedżerze haseł i w drugim miejscu. Bez niego nie da się wydać aktualizacji.
- Przed pierwszą instalacją zakładasz darmowe hobbystyczne konto deweloperskie Google i rejestrujesz w nim aplikację oraz telefon.

## 11. Testowanie

- **Ja:** automatyczne testy wszystkich zasad liczenia, zapisu, kopii, importu i przejścia ze starszej wersji na nowszą, przy każdej zmianie.
- **Ty:** na Galaxy A41 według krótkiej listy do każdej wersji. Błędy zgłaszasz tutaj, opisem i zrzutem ekranu.
- **Przed wpisaniem prawdziwych danych:** próbne wpisy, kopia, usunięcie aplikacji, odtworzenie z Dysku.
- **Wydanie blokuje:** utrata wpisu, błędne obliczenie, awaria, niedziałająca kopia.
- **Drivvo można porzucić,** gdy spalanie po imporcie się zgadza i kopia została poprawnie odtworzona.

## 12. Etapy

| Etap | Co powstaje | Czego potrzebuję od Ciebie |
|---|---|---|
| 0 | Makiety, wybór stylu | Gotowe |
| 1 | Auto, tankowania, wydatki, serwis, historia, kopia na Dysku, aktualizacje | Repozytorium (gotowe), konfiguracja Google, test odtworzenia kopii |
| 2 | Statystyki, wykresy, CSV, import z Drivvo | Zrzuty ekranu z Drivvo |
| 3 | Terminy, raty z powiadomieniem o przebiegu (uwagi 3 i 4), zakup auta, drugie paliwo (LPG) | Dane rat i daty terminów |
| 4 | Zdjęcia paragonów i licznika z odczytem w telefonie, zawsze do potwierdzenia (uwaga 6) | Zdjęcia paragonów za paliwo |
| Później | PDF, waluty, porównywanie aut | – |

Terminu nie ma. Projekt jest skończony, gdy Ty tak uznasz.

**Ryzyko do sprawdzenia na samym początku etapu 1:** połączenie z Dyskiem bez wygasania po 7 dniach. Jeśli się nie uda, wracam do Ciebie z wyborem między B i C, zanim powstanie reszta.

## 13. Prywatność

- Dane są w telefonie i na Twoim Dysku. Aplikacja łączy się tylko z Dyskiem Google i GitHubem, bez statystyk użycia i śledzenia.
- W repozytorium nie ma Twoich danych: żadnych wpisów, paragonów, rejestracji, VIN ani klucza podpisu. Testy używają danych zmyślonych.

## 14. Limity GitHuba

Na tym samym koncie jest ważniejsza, prywatna aplikacja. AutoBudżet nie może zużywać jej limitów, dlatego:

- repozytorium pozostaje publiczne; po zmianie na prywatne każde budowanie zaczęłoby zużywać wspólny limit konta,
- budowanie tylko na standardowych maszynach Linux, najwyżej jedno naraz (`concurrency`), z limitem czasu,
- pliki APK trafiają wprost do Releases, bez zapisywania artefaktów Actions,
- nie używamy Git LFS, GitHub Packages, Codespaces, przeglądów Copilota ani większych maszyn.

## 15. Uwagi techniczne dla wykonawcy

- Android 8.0 (API 26) i nowszy; telefon docelowy: Galaxy A41, Android 12. Kotlin, Jetpack Compose, Room, WorkManager.
- Nazwa wyświetlana „AutoBudżet”, identyfikator `pl.autobudzet.app` (nie wolno go później zmienić).
- `versionName` = „0.001”, `versionCode` = numer × 1000, czyli 1, 2, 3…; tag wydania `v0.001`.
- Kwoty w groszach, litry w mililitrach, bez liczb zmiennoprzecinkowych w zapisie. Zasady z punktu 5 w osobnym module bez zależności od Androida.
- Dysk: `AuthorizationClient`, zakres `drive.file`, projekt Google Cloud w stanie „In production”. Kopia z numerem wersji formatu; kopii z nowszej wersji aplikacja nie odtwarza, tylko prosi o aktualizację. Kopia wbudowana Androida wyłączona, żeby nie mieszać dwóch źródeł.
- Import i eksport CSV mają ten sam układ kolumn.
- Budowanie i podpisywanie w GitHub Actions, klucz w sekretach repozytorium.
- Do wykonawcy należą: struktura kodu, biblioteki wykresów, dokładne teksty komunikatów, układ kolumn CSV.
