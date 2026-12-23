# Kategorie i podpowiedzi – projekt

Uwagi 10 i 11 z `docs/uwagi.md`. Podział, sporne przypadki i dwa poziomy podał właściciel; pełna tabela jest w tamtym pliku. Zatwierdzone 23.12.2026 na podstawie makiet „Kategorie i podpowiedzi”: „Zróbmy tak, jak są podzielone kategorie”.

## Po co

Koszty mają trafiać tam, gdzie naprawdę należą, a wybór kategorii nie ma wymagać zastanawiania się. „Inne” ma być puste.

## Jak to działa

- Są dwa rodzaje wpisów: **tankowanie** i **wydatek**. Serwis jest kategorią, a nie osobnym formularzem.
- Wydatek ma jedną lub więcej pozycji. Pozycja to kwota, kategoria z opcjonalną podkategorią i opcjonalny opis. Olej i wymiana opon z jednej faktury trafiają do dwóch kategorii.
- W polu „Co to było?” wpisuje się np. „klocki”, a aplikacja pokazuje do trzech propozycji. Dotknięcie wybiera kategorię; sama się nie zmienia nigdy.
- Podpowiedzi działają bez internetu: najpierw to, co użytkownik wpisywał wcześniej, potem lista słów. Gdy słowo pasuje do dwóch miejsc, widać oba z wyjaśnieniem. Gdy nic nie pasuje, propozycją jest „Inne”.
- Koło z plusem otwiera dymek z trzema przyciskami: Myjnia, Tankowanie i Pozostałe (uwaga 12). „Pozostałe” prowadzi do listy kategorii, a wybrana podkategoria otwiera formularz.
- „Wybierz z listy” pokazuje wszystkie kategorie z podkategoriami, a na górze pole z tymi samymi podpowiedziami. Tam też dodaje się własną podkategorię.
- Paliwo i ładowanie wypełnia się z tankowań, więc nie ma go na liście przy wydatku.

## Statystyki

- Podział kosztów według ośmiu kategorii; dotknięcie rozwija podkategorie.
- „Koszt jazdy” to wszystko poza „Zakup i finansowanie”, a „koszt z zakupem” to wszystko. Gdy są wpisy z tej kategorii, pojawia się druga liczba i przełącznik „Licz też zakup auta”, domyślnie wyłączony.

## Dotychczasowe wpisy

| Teraz | Po zmianie |
|---|---|
| Tankowanie | Paliwo i ładowanie |
| OC/AC | Ubezpieczenie i formalności → OC i AC |
| Przegląd | Ubezpieczenie i formalności → Badanie techniczne |
| Opony | Opony i koła |
| Myjnia | Eksploatacja i czystość → Myjnia |
| Parking, Autostrady, Mandaty | Parkingi i opłaty drogowe → ta sama podkategoria |
| Serwis | wydatek z tymi samymi pozycjami w „Serwis i naprawy” |
| Inne | Inne |
| Własna kategoria | podkategoria w „Inne”, z tą samą nazwą |

Potem ekran „Nowe kategorie” proponuje dokładniejsze miejsca, np. „Inne: Tablice” → „Ubezpieczenie i formalności → Tablice”. Zmiany zapisują się dopiero po zatwierdzeniu, a stan sprzed nich zostaje w telefonie. Kwoty, daty, godziny i przebiegi się nie zmieniają. Stare kopie i stare pliki CSV nadal się wczytują.

## Podejścia

- **Jeden formularz wydatku (wybrane).** Każdy koszt da się wpisać tylko w jeden sposób. Wymaga połączenia serwisu z wydatkiem.
- **Serwis osobno.** Mniej zmian, ale te same klocki dałoby się wpisać dwojako, a podpowiedź odsyłałaby do innego formularza.

## Poza zakresem

Własne kategorie główne, wspólne reguły dla wielu aut, raty (następny etap; rata będzie zwykłym wydatkiem w „Zakup i finansowanie”).

## Decyzje własne

- Podkategorie ułożone z tabeli właściciela; dodane „OC i AC” (częsta wspólna składka) i „Rozrząd”, „Klocki i tarcze” jako jedna.
- W CSV każda pozycja ma osobny wiersz, żeby w Excelu dało się sumować kategorie; kolumna `wpis` łączy pozycje jednego wydatku.
- Przy imporcie wpis jest powtórzeniem także wtedy, gdy w międzyczasie zmieniono mu kategorię na dokładniejszą.
