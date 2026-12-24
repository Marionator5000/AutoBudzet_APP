# Sprzedaż auta i podsumowanie kosztów (uwaga 28)

Stan: **czeka na zatwierdzenie właściciela.** Makiety: strona „Sprzedaż auta” na [planszy](https://claude.ai/artifact/T8QoDzcQhfRWpJdz4pYLZ2) (`SprzForma`, `SprzPodsumowanie`, `SprzDane`, `SprzLista`).

## Po co

Po sprzedaży właściciel chce zapisać cenę i zobaczyć, ile auto naprawdę kosztowało: łącznie, na miesiąc i na kilometr.

## Rozstanie z autem

- „Nie mam już tego auta” otwiera ekran zamiast małego okna. „Sprzedane” pyta o cenę, „Inaczej” (oddane, złomowane) już nie.
- Data i przebieg w dniu rozstania; przebieg jest opcjonalny.
- Gdy trwa kredyt, trzeba wybrać:
  - **Spłacam całość:** kwota jak w „Spłata całości”, do poprawienia według banku. Spłata trafia do historii. Widać, ile zostanie ze sprzedaży, a gdy cena nie pokryje długu, ile trzeba dopłacić.
  - **Dalej spłacam raty:** dochodzą jak dotąd.
  - **Raty już mnie nie dotyczą:** nie dochodzą, a ich plan zostaje.
- Auto, spłata i cena zapisują się razem albo wcale. Potem od razu otwiera się podsumowanie.

## Podsumowanie

- Koszt auta to wszystkie wydatki minus cena sprzedaży.
- Podział: utrata wartości (cena zakupu minus cena sprzedaży), odsetki, jazda i utrzymanie z kategoriami. Części zawsze sumują się do kosztu.
- Na miesiąc: od zakupu do rozstania. Na kilometr: od przebiegu na początku do przebiegu przy rozstaniu; bez przebiegu tej liczby nie ma.
- Gdy raty są dalej spłacane, do kosztu dochodzi pozostały kredyt z odsetkami, w osobnym wierszu. Gdy dług przejął kupujący, liczy się jak część ceny sprzedaży.
- Bez ceny zakupu nie ma utraty wartości: zostają kategorie i przycisk „Uzupełnij zakup”.

## Później

- „Dane auta” pokazują cenę i datę sprzedaży, „Podsumowanie”, „Popraw” i „Mam je znowu”. Cofnięcie usuwa cenę; wpis o spłacie kredytu zostaje w historii.
- Lista aut pokazuje „Sprzedane za…”.
- Cena sprzedaży trafia do kopii zapasowych i do żadnej statystyki wydatków, bo nie jest wydatkiem.

## Czego nie robi

Podsumowania auta, które nadal jest w użyciu, szacowania jego obecnej wartości, porównywania aut, dokumentów sprzedaży.
