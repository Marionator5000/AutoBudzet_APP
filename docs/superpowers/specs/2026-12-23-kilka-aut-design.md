# Kilka aut, zakup przy dodawaniu i osobne kopie (uwagi 22–24)

Stan: **zatwierdzony przez właściciela.** Makiety: strona „Kilka aut” na [planszy](https://claude.ai/artifact/T8QoDzcQhfRWpJdz4pYLZ2) (`AutaWybor`, `AutaKrok1`–`3`, `AutaRata`, `AutaZakup`, `AutaStat`, `AutaKopie`).

## Po co

Właściciel chce prowadzić kilka aut, każde z osobną historią i kopią, a koszty porównywać i sumować w statystykach. Dodając auto, chce od razu zapisać, za ile i jak je kupił, także ile płaci kredytu, a ile odsetek.

## Decyzje właściciela

- Każde auto ma oddzielne wpisy i oddzielną kopię.
- W statystykach można włączyć kilka aut naraz.
- Przy dodawaniu auta: jakie to auto, przebieg na początku i obecny, gotówka albo raty, wkład własny także w procentach.
- Każda rata jest dzielona na kredyt i odsetki.

## Kopie

| Sposób | Za i przeciw | |
|---|---|---|
| Osobny plik dla każdego auta | Cofnięcie i uszkodzenie dotyczy jednego auta; na nowym telefonie trzeba zebrać kilka plików | **Wybrane** |
| Jeden plik ze wszystkimi | Prostszy, ale cofnięcie jednego auta cofa wszystkie | |

- W folderze `AutoBudżet_APP` każde auto ma podfolder ze swoją nazwą. Aplikacja poznaje go po stałym numerze auta, a nie po nazwie, więc zmiana nazwy niczego nie psuje.
- Limity jak dotąd (10 dziennych, 3 sprzed aktualizacji, najpełniejsza zawsze zostaje), ale liczone osobno dla każdego auta.
- Nowa kopia powstaje tylko dla auta, w którym coś się zmieniło.
- „Odtwórz wszystkie auta” bierze najnowszą kopię każdego. Odtworzenie jednego nie rusza pozostałych. Obecny stan zostaje w telefonie, jak dotąd.
- Kopia auta zawiera też własne podkategorie, których używa. Przy odtwarzaniu brakujące się dopisują, a istniejące nie zmieniają.
- Kopie sprzed tej zmiany nadal się odtwarzają, jako jedno auto.

## Auta

- Obecne auto staje się pierwszym. Nic nie trzeba wpisywać od nowa.
- Dotknięcie paska na górze przełącza auto albo dodaje nowe. Historia, terminy, raty, podpowiedzi i skanowanie dotyczą wybranego.
- Powiadomienia przychodzą dla wszystkich aut, z nazwą auta, a dotknięcie przełącza na właściwe.
- Własne podkategorie są wspólne.
- CSV ma nową kolumnę `auto`. Starszy plik bez niej wczytuje się do wybranego auta.
- Przebieg „teraz” jest punktem wyjścia dla terminów i podpowiedzi, dopóki nie ma nowszego wpisu.

## Zakup

- **Gotówka:** cena trafia do historii jako „Cena auta” w dniu zakupu.
- **Raty:** wkład własny jako „Wpłata własna” w dniu zakupu, raty jak dotąd.
- **Pomiń:** zakup można uzupełnić później, także dla obecnego auta.
- Wkład w złotych i w procentach to jedna wartość: wpisanie jednej liczy drugą.
- Kwota kredytu to cena minus wkład, ale można ją poprawić, bo bank czasem dolicza prowizję.

## Podział raty

Z kwoty kredytu, raty i liczby rat wynika oprocentowanie. Odsetki w racie to pozostały kredyt razy miesięczne oprocentowanie, reszta raty spłaca kredyt; ostatnia rata wyrównuje grosze.

- Pozostały kredyt liczy się z tego, co jest w historii, więc nadpłata albo poprawiony podział zmienia następne raty same.
- Rata jest nadal jednym wpisem, z dwiema pozycjami: „Rata” (kredyt) i nową podkategorią „Odsetki”. Dzięki temu statystyki pokazują je osobno bez wyjątków.
- Raty dodane wcześniej: po podaniu kwoty kredytu aplikacja pyta, czy je też podzielić. Sumy się nie zmienią.
- Gdy suma rat jest niższa niż kredyt, formularz mówi, że liczby się nie zgadzają.
- Przy zmiennym oprocentowaniu podział jest przybliżeniem; każdą ratę można poprawić.

## Statystyki kilku aut

- Zaznaczenie aut na górze, domyślnie samo wybrane.
- Suma, słupki i podział na kategorie obejmują zaznaczone auta. Słupki mają kolor auta.
- Spalanie i koszt kilometra są osobno dla każdego auta, bo wspólna średnia nic by nie mówiła.

## Czego nie robi

Nie pobiera danych z banku, nie liczy RRSO, nie obsługuje leasingu z wykupem ani współdzielenia auta między telefonami.

## Kolejność wydań

1. **0.016:** kilka aut i osobne kopie. Przebudowa bazy, więc najwięcej testów: przejście z obecnej wersji i wszystkie starsze kopie.
2. **0.017:** dodawanie auta w trzech krokach, przebieg „teraz” jako punkt wyjścia dla terminów, zakup i podział rat.
3. **0.018:** statystyki kilku aut.
