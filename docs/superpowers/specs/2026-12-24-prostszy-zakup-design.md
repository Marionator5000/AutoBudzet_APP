# Prostszy zakup i raty ze zmienną stopą (uwaga 29)

Stan: **zatwierdzone przez właściciela, wydane w 0.022.** Makiety: strona „Prostszy zakup i raty” na [planszy](https://claude.ai/artifact/T8QoDzcQhfRWpJdz4pYLZ2) (`ZakProsty`, `ZakLista`, `ZakJedna`, `ZakRata`).

## Po co

Rata kredytu zmienia się razem ze stopą procentową, a dziś aplikacja zakłada jedną kwotę i jedno oprocentowanie na cały kredyt. Wpisywanie zakupu ma być krótsze, a raty zapłacone przed dodaniem auta mają trafić do historii po sprawdzeniu.

## Zasada

- Rata jest propozycją na dany miesiąc. Zmieniona kwota obowiązuje od tej raty, aż ktoś zmieni ją znowu.
- Po zmianie stopy bank liczy ratę od nowa na tyle samo rat. Dlatego oprocentowanie wynika z długu, kwoty raty i liczby pozostałych rat i nikt go nie wpisuje.
- Sprawdzone na 1500 losowych kredytach ze zmianami stopy i nadpłatami: odsetki różnią się od wyliczonych przez bank najwyżej o 4 grosze na racie. Prawdziwy bank liczy odsetki za dni, więc różnica może sięgnąć kilku złotych na racie; suma raty jest zawsze dokładna.
- Kwota zmieniona tylko w jednej racie nie zmienia oprocentowania. Za zmianę stopy uchodzi ta, po której następna rata jest taka sama, a gdy każda jest inna, zmiana najwyżej o 15%. Nadpłaty zostają osobno. Ta, która skraca kredyt, i ta, po której bank obniżył ratę, mają inny opis, bo inaczej wpływają na liczbę rat.
- Zmiana stopy większa niż do 40% rocznie to raczej pomyłka w kwocie, więc nie zmienia oprocentowania.

## Zakup

- Cena auta i data, wkład własny w złotych albo procentach, pierwsza rata, liczba rat, data pierwszej raty.
- Kwota kredytu to cena minus wkład. Pod „Popraw” można ją zmienić, na przykład o prowizję.
- Znika pole „Odsetki razem”.

## Zapłacone raty

- Gdy od pierwszej raty minął już jakiś termin, po „Dalej” jest lista rat z datami i kwotami. Do historii trafiają dopiero po „Dodaj … do historii”, razem z autem i wpłatą własną albo wcale.
- Dotknięcie raty pozwala zmienić kwotę, domyślnie razem z następnymi, albo zaznaczyć, że jej nie było.
- Raty, które już są w historii, są na liście oznaczone i nie dodadzą się drugi raz. Za ratę uchodzi też wpis z tego samego miesiąca, inny najwyżej o jedną czwartą. Wpisane ręcznie dostają numery.
- Wpłaty z historii w podkategorii „Rata”, których aplikacja nie umie dopasować, są wymienione nad listą, żeby nie dodać ich drugi raz.
- Pod listą widać, ile wyniesie następna rata.
- To samo działa w „Uzupełnij zakup” dla obecnego auta.

## Co miesiąc

- W dniu raty aplikacja dodaje ją jak dotąd, z ostatnią kwotą, i wysyła powiadomienie.
- Po jego dotknięciu można zmienić kwotę. „Od teraz taka rata co miesiąc” jest zaznaczone, gdy kwota się zmieniła; bez tego zmiana dotyczy tylko tej raty.
- Gdy na przyszłość umówiono już inną ratę, poprawka ostatniej domyślnie jej nie zmienia.
- Zmiana dawnej raty obejmuje też późniejsze raty z historii, które miały tę samą kwotę, a ekran mówi, ile ich jest.
- Od razu widać nowy podział na kredyt i odsetki oraz ile zostało.

## Dotychczasowe dane

Raty z historii i ich podział zostają bez zmian. Obecne raty działają dalej z tą samą kwotą. Oprocentowanie wpisane kiedyś ręcznie zostaje do najbliższej zmiany raty.

## Czego nie robi

Pobierania stóp procentowych z internetu, rat malejących, zgadywania przyszłych zmian raty.
