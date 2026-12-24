# Nadpłaty, wcześniejsza spłata i odsetki w ratach (uwaga 27)

Stan: **zatwierdzone przez właściciela, wydane w 0.020.** Makiety: strona „Nadpłaty i spłata” na [planszy](https://claude.ai/artifact/T8QoDzcQhfRWpJdz4pYLZ2) (`SplKarta`, `SplNadplata`, `SplCalosc`, `SplOdsetki`, `SplHarmonogram`).

## Po co

Właściciel chce zapisywać nadpłaty i wcześniejszą spłatę kredytu, a przy równych ratach podać i widzieć, ile spłaca kredytu, a ile odsetek.

## Nadpłata

- Kwota i data. Najwyżej tyle, ile zostało do spłaty; większa prowadzi do „Spłać całość”.
- Właściciel wybiera, co zmieni bank, i przed zapisem widzi skutek obu możliwości:
  - **Krótszy kredyt:** rata i plan bez zmian, kredyt kończy się wcześniej, ostatnia rata jest mniejsza.
  - **Niższa rata:** liczba rat bez zmian, nowa rata wynika z pozostałego kredytu i oprocentowania. Kwotę można poprawić według banku.
- W historii to wpis „Nadpłata kredytu” w podkategorii „Rata”, w całości spłacający kredyt.
- Nadpłata z przeszłości zmienia podział późniejszych rat na kredyt i odsetki, także poprawiony ręcznie; formularz mówi, ilu rat to dotyczy. Kwoty rat z historii się nie zmieniają.
- Gdy wcześniejsza nadpłata skróciła już kredyt, „niższa rata” liczy się na tyle rat, ile naprawdę zostało.
- Poprawienie, usunięcie i przywrócenie nadpłaty w historii liczy podział późniejszych rat od nowa.
- Raty wpisane ręcznie dostają numery, gdy rata maleje, bo po kwocie nie dałoby się ich już poznać.
- Usunięcie nadpłaty nie przywraca poprzedniej, wyższej raty. Gdy obecna rata nie spłaci kredytu, mówi o tym ekran „Zakup auta i raty”, a poprawia się ją w „Zmień raty”.

## Spłata całości

- Podpowiedziana kwota to pozostały kredyt i odsetki od ostatniej raty, licząc dni. Jest przybliżona; po wpisaniu kwoty z banku różnica trafia do odsetek.
- Nie da się wybrać dnia, po którym w historii są jeszcze raty: najpierw trzeba usunąć te, których nie było.
- Ten wpis zamyka kredyt, także gdy bank chce trochę mniej, niż wynika z historii (najwyżej 2%; większa różnica to raczej nadpłata albo pomyłka), i mimo późniejszych poprawek. Poprawka jego kwoty zmienia odsetki.
- Jest dostępna także przy dawnym aucie, którego raty są zatrzymane.
- W historii to wpis „Spłata kredytu”. Raty przestają dochodzić. Usunięcie wpisu przywraca je.

## Równe raty

- Przy zakupie wpisuje się odsetki razem albo ratę, zależnie od umowy; drugie liczy się samo, tak jak wkład w złotych i procentach.
- **Harmonogram rat:** każda rata z datą, kredytem, odsetkami i tym, co zostanie. Zapłacone pochodzą z historii, przyszłe są wyliczone.

## Warunek

Bez kwoty kredytu nie wiadomo, ile zostało, więc przyciski prowadzą wtedy najpierw do „Uzupełnij zakup”.

## Czego nie robi

Raty malejące, prowizja za wcześniejszą spłatę jako osobne pole (można ją dopisać jako „Prowizja”), zwrot kosztów z banku.
