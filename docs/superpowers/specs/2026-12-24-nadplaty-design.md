# Nadpłaty, wcześniejsza spłata i odsetki w ratach (uwaga 27)

Stan: **czeka na zatwierdzenie właściciela.** Makiety: strona „Nadpłaty i spłata” na [planszy](https://claude.ai/artifact/T8QoDzcQhfRWpJdz4pYLZ2) (`SplKarta`, `SplNadplata`, `SplCalosc`, `SplOdsetki`, `SplHarmonogram`).

## Po co

Właściciel chce zapisywać nadpłaty i wcześniejszą spłatę kredytu, a przy równych ratach podać i widzieć, ile spłaca kredytu, a ile odsetek.

## Nadpłata

- Kwota i data. Najwyżej tyle, ile zostało do spłaty; większa prowadzi do „Spłać całość”.
- Właściciel wybiera, co zmieni bank, i przed zapisem widzi skutek obu możliwości:
  - **Krótszy kredyt:** rata i plan bez zmian, kredyt kończy się wcześniej, ostatnia rata jest mniejsza.
  - **Niższa rata:** liczba rat bez zmian, nowa rata wynika z pozostałego kredytu i oprocentowania. Kwotę można poprawić według banku.
- W historii to wpis „Nadpłata kredytu” w podkategorii „Rata”, w całości spłacający kredyt.

## Spłata całości

- Podpowiedziana kwota to pozostały kredyt i odsetki od ostatniej raty, licząc dni. Jest przybliżona; po wpisaniu kwoty z banku różnica trafia do odsetek.
- W historii to wpis „Spłata kredytu”. Raty przestają dochodzić. Usunięcie wpisu przywraca je.

## Równe raty

- Przy zakupie wpisuje się odsetki razem albo ratę, zależnie od umowy; drugie liczy się samo, tak jak wkład w złotych i procentach.
- **Harmonogram rat:** każda rata z datą, kredytem, odsetkami i tym, co zostanie. Zapłacone pochodzą z historii, przyszłe są wyliczone.

## Warunek

Bez kwoty kredytu nie wiadomo, ile zostało, więc przyciski prowadzą wtedy najpierw do „Uzupełnij zakup”.

## Czego nie robi

Raty malejące, prowizja za wcześniejszą spłatę jako osobne pole (można ją dopisać jako „Prowizja”), zwrot kosztów z banku.
