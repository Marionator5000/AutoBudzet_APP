# Sprzedaż auta i podsumowanie kosztów (uwaga 28)

Stan: **zatwierdzone przez właściciela, wydane w 0.021.** Makiety: strona „Sprzedaż auta” na [planszy](https://claude.ai/artifact/T8QoDzcQhfRWpJdz4pYLZ2) (`SprzForma`, `SprzPodsumowanie`, `SprzDane`, `SprzLista`).

## Po co

Po sprzedaży właściciel chce zapisać cenę i zobaczyć, ile auto naprawdę kosztowało: łącznie, na miesiąc i na kilometr.

## Rozstanie z autem

- „Nie mam już tego auta” otwiera ekran zamiast małego okna. „Sprzedane” pyta o cenę, „Inaczej” (oddane, złomowane) już nie.
- Data i przebieg w dniu rozstania; przebieg jest opcjonalny.
- Gdy trwa kredyt, trzeba wybrać:
  - **Spłacam całość:** kwota jak w „Spłata całości”, do poprawienia według banku. Spłata trafia do historii. Widać, ile zostanie ze sprzedaży, a gdy cena nie pokryje długu, ile trzeba dopłacić.
  - **Dalej spłacam raty:** dochodzą jak dotąd.
  - **Raty już mnie nie dotyczą:** nie dochodzą, a ich plan zostaje.
  - Bez kwoty kredytu nie ma „Spłacam całość”, bo nie wiadomo, ile zostało; ekran mówi, gdzie ją podać.
- Raty należne do dnia rozstania dochodzą przy zapisie, także gdy dzień poprawiono na późniejszy. O raty z historii po tym dniu ekran pyta przed zapisem.
- Auto, spłata i cena zapisują się razem albo wcale. Potem od razu otwiera się podsumowanie.

## Podsumowanie

- Koszt auta to wszystkie wydatki minus cena sprzedaży.
- Podział: utrata wartości (cena zakupu minus cena sprzedaży), odsetki, jazda i utrzymanie z kategoriami. Części zawsze sumują się do kosztu.
- Na miesiąc: od zakupu do rozstania. Na kilometr: od przebiegu na początku do przebiegu przy rozstaniu, a gdy go nie podano, do ostatniego znanego. Przed upływem miesiąca nie ma kosztu miesięcznego.
- Gdy raty są dalej spłacane, do kosztu dochodzi pozostały kredyt z odsetkami, w osobnym wierszu. Cena sprzedaży to cała wartość auta: gdy dług przejmuje kupujący, jest w niej zawarty, a ekran pokazuje, ile zostanie do ręki.
- Prowizja, PCC i wszystko, co zapłacono za auto ponad cenę, to osobna część „Opłaty przy zakupie”. Gdy nie podano kwoty kredytu, odsetki są policzone w przybliżeniu; podsumowanie to mówi i prosi o uzupełnienie zakupu.
- Gdy w historii brakuje części ceny auta, podsumowanie dolicza ją w osobnym wierszu. Różnica do 2% ceny to zaokrąglenia banku i zmniejsza koszt kredytu.
- Bez ceny zakupu nie ma utraty wartości: zostają odsetki, jazda i przycisk „Uzupełnij zakup”.

## Później

- „Dane auta” pokazują cenę i datę sprzedaży, „Podsumowanie”, „Popraw” i „Mam je znowu”. Cofnięcie usuwa cenę; wpis o spłacie kredytu zostaje w historii.
- Lista aut pokazuje „Sprzedane za…”.
- Cena sprzedaży trafia do kopii zapasowych i do żadnej statystyki wydatków, bo nie jest wydatkiem.

## Czego nie robi

Podsumowania auta, które nadal jest w użyciu, szacowania jego obecnej wartości, porównywania aut, dokumentów sprzedaży.
