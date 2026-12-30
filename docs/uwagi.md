# AutoBudżet – uwagi właściciela

Wspólna lista rzeczy do wdrożenia. Nowe uwagi dopisujemy na dole, z kolejnym numerem. Numerów nie zmieniamy.

**Stan:** ⬜ czeka · 🔨 w trakcie · ✅ gotowe (z numerem wersji)

| Nr | Uwaga | Jak to rozumiem | Etap | Stan |
|---|---|---|---|---|
| 1 | Na dole duże koło z plusem, a po naciśnięciu krótka lista najczęstszych wydatków | Koło zamiast szerokiego przycisku. Lista: tankowanie, do 4 najczęstszych kategorii z ostatniego roku, inny wydatek, serwis. Wybór otwiera formularz z wybraną kategorią | 2 | ✅ 0.005 |
| 2 | Ekrany wydatków podobne do siebie, przebieg zawsze w tym samym miejscu, na górze | Wszystkie trzy formularze zaczynają się tak samo: przebieg, pod nim data i kwota. Przy wydatku przebieg zostaje opcjonalny | 2 | ✅ 0.005 |
| 3 | Automatyczne uzupełnianie rat kredytu w tym samym dniu miesiąca | Podajesz kwotę, dzień, pierwszą ratę i liczbę rat; aplikacja sama dodaje wpis. Gdy miesiąc nie ma takiego dnia, rata wpada ostatniego dnia miesiąca | 3 | ✅ 0.010 |
| 4 | Powiadomienie o uzupełnieniu licznika po automatycznej racie | W dniu raty powiadomienie „Dodano ratę. Jaki jest teraz przebieg?”; dotknięcie otwiera ten wpis | 3 | ✅ 0.010 |
| 5 | Lista wydatków i serwisu, żeby nie wpisywać za każdym razem | Gotowe pozycje serwisu do dotknięcia (olej, filtry, klocki…), a najczęściej używane na początku. Przy wydatku podpowiedzi opisów użytych wcześniej w tej kategorii | 2 | ✅ 0.005 |
| 6 | Skanowanie licznika kilometrów i paragonu przy tankowaniu, z autouzupełnianiem | Dwa zdjęcia: licznik uzupełnia przebieg, paragon uzupełnia litry, cenę i kwotę. Odczyt w telefonie, zawsze do potwierdzenia. Skan licznika jest nowy, paragon był w planie | 4 | ✅ 0.013 |
| 7 | Powiadomienie o za dużym lub za małym wpisanym przebiegu | Ostrzeżenie pod polem w trakcie wpisywania i pytanie przed zapisem. „Za duży” to więcej niż 1000 km i więcej niż dwa razy Twoje zwykłe tempo od ostatniego wpisu | 2 | ✅ 0.005 |
| 8 | Ostrzeżenie, gdy wpisywany przebieg jest dawny, np. sprzed 500 km | „Ten przebieg jest sprzed 500 km. Sprawdź, czy data też jest z tamtego dnia.” Pokazuje się także przy poprawnym wpisie wstecz, ale wtedy nie pyta przed zapisem | 2 | ✅ 0.005 |
| 9 | Godziny w arkuszu CSV | Kolumna „godzina” w pliku, zapamiętywana także przy nowych wpisach z dzisiejszą datą. W samej aplikacji godzina na razie nie jest pokazywana | 3 | ✅ 0.008 |
| 10 | Nowy podział na kategorie, z dwoma poziomami | 8 kategorii i „Inne”, a w każdej opcjonalna podkategoria. Szczegóły w części „Uwaga 10” poniżej | przed ratami | ✅ 0.009 |
| 11 | Podpowiedzi, do jakiej kategorii coś należy | Wpisujesz np. „klocki”, a aplikacja proponuje „Serwis i naprawy → Klocki hamulcowe”. Uczy się też z wcześniejszych wpisów. Szczegóły w części „Uwaga 11” poniżej | razem z 10 | ✅ 0.009 |
| 12 | Dodawanie podobne do Drivvo: dymek nad kołem i trzy przyciski | Myjnia, Tankowanie i Pozostałe; koło zmienia się w „×”. „Pozostałe” otwiera listę wszystkich kategorii, z której wybiera się podkategorię. Zastępuje listę najczęstszych z uwagi 1 | razem z 10 | ✅ 0.009 |
| 13 | Linia po lewej stronie historii i podsumowania miesiąca oraz roku | Pionowa linia łączy ikony wpisów. Między miesiącami karta: suma, przejechane kilometry i o ile procent więcej lub mniej niż miesiąc wcześniej. Taka sama karta dla roku | razem z ratami | ✅ 0.010 |
| 14 | Nie da się zmienić kolorów na jasne | „Więcej” → „Wygląd”: Jasny, Ciemny albo jak telefon | od razu | ✅ 0.011, usunięte w 0.012 (uwaga 20) |
| 15 | Nie widać godziny wpisu | Pole „Godzina” w każdym formularzu i godzina w historii. Dziś podpowiada się bieżąca, przy innym dniu zostaje pusta | od razu | ✅ 0.011; w historii od 0.015 sama data (uwaga 21) |
| 16 | Na górze „Tankowanie” i ikona aparatu zamiast „Nowy wpis” | Tytuł mówi, co się dodaje, a zakładki do przełączania znikają. Aparat dojdzie razem ze skanowaniem | od razu, aparat w etapie 4 | ✅ 0.013 |
| 17 | Skanowanie jednym ciągiem | Najpierw licznik, zatwierdzenie, od razu paragon, zatwierdzenie i pola się wypełniają. Zdjęcia się nie zapisują | 4 | ✅ 0.013 |
| 18 | Wygląd nie do końca się podoba | Wybrane połączenie odmian 7 i 9: kolorowe ikony kategorii i zakładki na dole. Makiety na stronie „Nowy wygląd” | przed etapem 4 | ✅ 0.012 |
| 19 | Na górze auto, które jest wybrane | Nazwa auta i przebieg nad każdą z czterech zakładek; dotknięcie otwiera „Dane auta”. Na razie jest jedno auto, więc bez przełączania | razem z 18 | ✅ 0.012 |
| 20 | Na razie bez trybu ciemnego | Aplikacja jest zawsze jasna, a wybór „Wygląd” z uwagi 14 znika | razem z 18 | ✅ 0.012 |
| 21 | Układ wpisu w historii jak w Drivvo | Pod nazwą przebieg, a przy tankowaniu także spalanie i litry. Po prawej, pod kwotą, sama data; godzina jest w otwartym wpisie | od razu | ✅ 0.015 |
| 22 | Kilka aut, każde z oddzielnymi wpisami i kopią | Przełączanie paskiem na górze, osobny folder kopii dla każdego auta. [Projekt](superpowers/specs/2026-12-23-kilka-aut-design.md) | 5 | ✅ 0.016 |
| 23 | Przy dodawaniu auta od razu jakie to auto, przebieg i zakup za gotówkę albo na raty | Trzy kroki. Wkład własny w złotych i procentach, każda rata dzielona na kredyt i odsetki | 5 | ✅ 0.017 |
| 24 | Kilka aut naraz w raportach | Zaznaczanie aut w statystykach: koszty razem, spalanie i koszt kilometra osobno | 5 | ✅ 0.018 |
| 25 | Zamiast OC i AC, OC, AC, Assistance i NNW jedna pozycja „Ubezpieczenie” | Zaznacza się, co polisa obejmuje, a cena jest jedna za całość. Dawne wpisy przechodzą same, kwoty się nie zmieniają | od razu po 0.017 | ✅ 0.018 |
| 26 | Usuwanie auta i osobno: auta już nie mam, bo na przykład sprzedane | „Nie mam już tego auta” zachowuje historię, statystyki i kopie, wyłącza przypomnienia i da się cofnąć. „Usuń auto” kasuje dane z telefonu po pytaniu; stan zostaje odłożony, a kopie na Dysku nietknięte | od razu | ✅ 0.019 |
| 27 | Wcześniejsza spłata kredytu, nadpłaty, a przy równych ratach kwota spłacana i odsetki | Nadpłata z wyborem: krótszy kredyt albo niższa rata. Spłata całości. Odsetki razem albo rata przy zakupie i harmonogram każdej raty. [Projekt](superpowers/specs/2026-12-24-nadplaty-design.md) | 6 | ✅ 0.020 |
| 28 | Sprzedaż auta (pomysł wybrany z listy) | Cena sprzedaży, kredyt i podsumowanie: ile auto kosztowało łącznie, na miesiąc i na kilometr. [Projekt](superpowers/specs/2026-12-24-sprzedaz-design.md) | 6 | ✅ 0.021 |
| 29 | Prostszy zakup; raty mają uwzględniać zmiany stopy procentowej; zapłacone raty na liście do sprawdzenia | Rata jest propozycją na miesiąc, a jej zmiana przechodzi na następne. Oprocentowanie liczy się samo. Lista zapłaconych rat trafia do historii po akceptacji. [Projekt](superpowers/specs/2026-12-24-prostszy-zakup-design.md) | 6 | ✅ 0.022 |
| 30 | Aplikacja sama się wyłącza i telefon każe czyścić pamięć podręczną; nie da się zaktualizować | Przyczyny nie udało się odtworzyć. Opis błędu zapisuje się w telefonie i można go skopiować, ekran awaryjny po dwóch błędach na starcie, limit czekania na usługi Google przed aktualizacją | 6 | ✅ 0.024, aktualizacja i kopia działają na telefonie; dokładny błąd Google nieznany, zapisze się, jeśli wróci |
| 31 | Zmiana nazwy pakietu, żeby zarejestrować aplikację na darmowym koncie Google | Nowa nazwa `pl.autobudzet5000.app`, na telefonie dalej AutoBudżet. Nowa aplikacja instaluje się obok starej, a historia wraca z kopii na Dysku albo z wybranego pliku | 6 | ✅ 0.025, historia przeniesiona |
| 32 | Obecny wygląd nie do końca pasuje; makiety poprawione własnoręcznie w dwóch turach | Krój Inter, marginesy 15, zaokrąglenia 10, jaśniejsze karty i pola, cieńsze obwódki, ciaśniejsza historia, niższy pasek zakładek, duże liczby bez odstępu, „Dodaj auto” w „Więcej” | 7 | ✅ 0.026, do oceny na telefonie |
| 33 | Po poprawieniu liczby rat historia nadal pokazuje starą | Historia pokazuje obecną liczbę. „Zmień raty” pyta, czy to poprawiona pomyłka (odsetki w dodanych ratach liczą się od nowa), czy zmiana z banku (zostają) | od razu | ✅ 0.026 |
| 34 | Zapisany wpis bez aparatu i bez uwagi, że przebieg jest sprzed iluś kilometrów | Uwagi pojawiają się dopiero po zmianie przebiegu albo daty | od razu | ✅ 0.026 |
| 35 | Dotknięcie wpisu w historii ma pokazać podgląd, edycję i usuwanie, a podgląd ma wyglądać inaczej niż dodawanie, z kanistrem pokazującym, ile było paliwa | Makiety 19–22, poprawione własnoręcznie: dotknięcie wpisu otwiera od razu podgląd z koszem i ołówkiem, bez przycisków w historii i na dole. Kanister pokazuje, jaką część baku zatankowano (litry przez pojemność baku z „Danych auta”) | 7 | ✅ 0.027 |
| 36 | Wygoda na co dzień: klawiatura od razu, ostatnie kategorie, „Dodaj podobny”, lupa, skróty z ikony | Klawiatura od razu i ostatnia cena są w 0.028. Zostały ostatnie kategorie, lupa i skróty; „Dodaj podobny” wypadł z makiet | 7 | 🔨 reszta po ustaleniu wyglądu |
| 37 | Dotknięcie podsumowania miesiąca albo roku w historii ma pokazać statystyki z tego okresu | Także nagłówek z bieżącym miesiącem i „cały rok”. Statystyki doliczają wtedy raty i zakup, żeby suma była taka sama jak w historii | od razu | ✅ 0.027 |
| 38 | Formularze tankowania i wydatku mają wyglądać tak jak podgląd; aparat na dole pośrodku, więcej miejsca na stację | Makiety 7, 8 i 9: kwota u góry, liczby na kreskach, pasek daty ze strzałkami, kategoria na kolorowym pasku, kursor od razu w kwocie, ostatnia cena na szaro. Bez podpowiedzi „Ostatnio … km” i bez spalania; zostaje ostrzeżenie o podejrzanym przebiegu | 7 | ✅ 0.028 |
| 39 | Data i godzina w drugiej linijce wszędzie tak samo jak na ekranie 20 | Jeden pasek w podglądach i formularzach. W formularzu strzałki zmieniają dzień, a dotknięcie otwiera kalendarz i godzinę | 7 | ✅ 0.028 |
| 40 | W tytule wydatku nazwa podkategorii zamiast „Wydatek” | Bez podkategorii jest w nim kategoria główna, a przy kilku pozycjach to samo, co potem w historii | 7 | ✅ 0.028 |
| 41 | Bez napisów „opcjonalnie” na wszystkich ekranach | Pola nadal można zostawić puste | 7 | ✅ 0.028 |
| 42 | Kwota kredytu do spłaty jest trochę inna niż w banku | Aplikacja zgaduje oprocentowanie z kwot rat i liczy każdy miesiąc tak samo, a bank liczy po swojemu. Makiety 23 i 24: wpisanie kwoty z banku, różnica trafia do odsetek w zapłaconych ratach. Osobny błąd: podział tych samych rat zależał od kolejności, w jakiej je poprawiano. Samo oprocentowanie z początku kredytu nie wystarcza, bo później się zmienia | od razu | ✅ 0.029 |
| 43 | Wpis z serwisu z wieloma rzeczami naraz: filtry, klocki, akumulator, robocizna | Makiety 25 i 26: zaznaczenie wszystkiego z faktury, potem same kwoty; jedna pusta kwota liczy się z sumy | 7 | ✅ 0.029 |
| 44 | Mikrofon obok aparatu: powiedziane liczby same trafiają do pól | Makiety 27–30. Rozpoznawanie mowy z telefonu; tankowanie, zwykły wydatek i cała faktura z serwisu. Ostrzeżenie, gdy liczby się nie zgadzają | 7 | ✅ 0.030 |
| 45 | Skille Google (R8, CameraX, zgody) i mniejszy plik aktualizacji | Skille w `.claude/skills`, zasady projektu w `CLAUDE.md`. Plik 15,7 zamiast 25,8 MB: znika nieużywany kod, a „Opis błędów” dalej pokazuje dokładne miejsce | 7 | ✅ 0.031 |
| 46 | Bilet parkingowy z aparatu wypełnia opłatę za parking | Makiety 31–33. Kwota, data, godzina, miejsce i postój; bilet wjazdowy bez kwoty. Sprawdzone na zmyślonych biletach, na prawdziwych jeszcze nie | 8 | ✅ 0.032 |
| 47 | Po dotknięciu plusa cztery przyciski w półkolu: Myjnia, Tankowanie, Parking, Pozostałe | Zamiast dymka z uwagi 12, tak samo na wszystkich czterech zakładkach | 8 | ✅ 0.033 |
| 48 | Więcej różnych statystyk i czytelniejsze wykresy | Makiety 34–38: zakładki Ogółem, Koszty, Paliwo i Przebieg, wykresy z podziałką, średnią i dotykaniem słupków, jeden miesiąc na tle innych. Porównanie rok do roku czeka na pełny poprzedni rok | 8 | ✅ 0.034 |
| 49 | Zdjęcia prawdziwego licznika, zrobione najbliżej, jak się dało | Sprawdzone tym samym odczytem, którego używa aplikacja. Aparat przybliża licznik dwukrotnie, a licznik dzienny ze zgubioną kropką nie myli się z przebiegiem | 8 | ✅ 0.035 |
| 50 | Z paragonu za paliwo ma się sam wpisać adres stacji | Sieć, ulica i miasto; adres stacji, a nie siedziby. Słownik miast i ulic poprawia literówki aparatu. Sprawdzone na prawdziwych paragonach jednej sieci | 8 | ✅ 0.035 |
| 51 | Pełny audyt aplikacji, a potem poprawki, które nie wymagają decyzji właściciela | Raport jest prywatny. Zrobione: uszkodzony plik z wpisami, brak miejsca w telefonie, podgląd wydatku drugiego auta, „Cofnij” wszędzie, gdzie jest obiecane, „Gdzie” w podglądzie, pytanie przy dziwnej cenie litra i przy „Zrobione”, duża czcionka, telefon w poziomie, pamiętanie zakładek i drobiazgi | 9 | ✅ 0.036 |
| 52 | Spójność wyglądu: jeden styl formularzy, czcionek, kolorów i liczb | Makiety 39–49: wszystkie formularze w stylu tankowania, odstęp w tysiącach, osobny kolor błędu i usuwania | 9 | ✅ 0.037 |
| 53 | Próby na prawdziwym telefonie z listy w audycie | Lista ośmiu prób. Dobrze: pisanie liczb, odsetki w racie, okienko z klawiaturą, kopia i mówienie. Źle: odczyt licznika na żywo (uwaga 57). Czekają: bilet i przypomnienie po nocy | 9 | 🔨 w trakcie |
| 54 | Mówienie zwykłymi zdaniami, bez podawania haseł | „Przebieg mam 8450, zatankowałem 19 litrów po 6,78”. Większość takich zdań działała już wcześniej, ale podpowiedź tego nie mówiła. Doszły „do pełna”, „wczoraj”, „w sobotę” i miejsce z samego zdania. Przy okazji zniknęła zamiana litrów z kwotą w zdaniach bez „po”, na przykład „40 litrów na Orlenie 6,08” | 9 | ✅ 0.038 |
| 55 | Godzina przypomnienia przy dacie terminu | Wiersz „Godzina” pod datą, na początek 9:00. Telefon budzi aplikację dokładnie o tej porze, także po ponownym włączeniu | 9 | ✅ 0.038 |
| 56 | Więcej statystyk, w tym koszt kilometra w czasie razem z kosztem auta; do tego przegląd statystyk w innych aplikacjach | Ekrany 50–53: nowa zakładka „Auto” z kosztem kilometra w czasie, prognozą, porównaniem lat i utratą wartości; w „Paliwie” odstępy między tankowaniami, lato i zima, stacje i rekordy; w „Ogółem” koszt na dzień, prognoza roku i koszt samego posiadania | 10 | ✅ 0.038 |
| 57 | Aparat nadal nie odczytuje przebiegu, a zoom jest za mały; przycisk „zrób zdjęcie”, które program sam przeanalizuje | Makiety 54–56: zoom do 8 razy, zdjęcie z zaznaczoną liczbą, a gdy program nie jest pewien, dotknięcie liczby na zdjęciu albo wpisanie jej obok | 11 | ✅ 0.039, czeka na próbę w aucie |
| 58 | Statystyki z innych aplikacji, których u nas jeszcze nie ma (zrzuty ekranu) | Makiety 57–60: podział kosztów na kole i koszt kategorii na dzień, paliwo w miesiącach z prognozą, ostatni bak na tle roku, tankowania do pełna, stan licznika z kropkami prac i każdy wykres na cały ekran | 11 | ✅ 0.040 |
| 59 | Raport PDF do sprzedaży auta: cała historia, co i kiedy było robione, trochę statystyk, wykresów i tabel z kosztami | Makiety 61–64: „Więcej” → „Raport do sprzedaży”, wybór zawartości, plik do obejrzenia i wysłania. Zakup, kredyt i raty nigdy nie trafiają do raportu, a rejestracja, VIN, miejsca i notatki tylko po włączeniu | 11 | ✅ 0.040 |
| 60 | „Wydane od zakupu” wlicza cały kredyt, który nie jest jeszcze spłacony | Liczą się tylko wydane pieniądze: wkład, opłaty i zapłacone raty, a pod wykresem jest dług do spłaty. Tak samo w sumie kilku aut. Koszt kilometra nadal ma całą cenę auta | 11 | 🔨 zrobione, czeka na wydanie |

## Uwaga 10: kategorie

### Podział podany przez właściciela

| Kategoria | Co wchodzi |
|---|---|
| **1. Paliwo i ładowanie** | benzyna, diesel, LPG, prąd |
| **2. Zakup i finansowanie** | cena auta, wpłata własna, raty kredytu lub leasingu, prowizje, PCC |
| **3. Ubezpieczenie i formalności** | OC, AC, assistance, NNW, badanie techniczne, rejestracja, tablice |
| **4. Serwis i naprawy** | przegląd okresowy, wymiana oleju, filtry, klocki, akumulator, naprawy, diagnostyka |
| **5. Opony i koła** | zakup opon i felg, wymiana sezonowa, wyważanie, przechowywanie, łatanie |
| **6. Eksploatacja i czystość** | płyn do spryskiwaczy, AdBlue, wycieraczki, żarówki, myjnia, kosmetyki |
| **7. Parkingi i opłaty drogowe** | parking, abonament, autostrady, winiety, promy, mandaty |
| **8. Akcesoria i wyposażenie** | dywaniki, uchwyt na telefon, bagażnik, fotelik, kamera |

Do tego „Inne” jako awaryjny worek. Jeśli zacznie się zapełniać, brakuje jakiejś kategorii.

**Sporne przypadki**

- **Przegląd:** to dwie różne rzeczy. Obowiązkowe badanie techniczne na stacji kontroli to kategoria 3, a przegląd serwisowy u mechanika to 4. W aplikacji nazwy „Badanie techniczne” i „Przegląd serwisowy”, bo samo „przegląd” będzie się mylić.
- **Serwis czy eksploatacja:** jeśli rzecz zwykle uzupełnia się lub wymienia samemu, bez narzędzi, to 6. Jeśli dotyczy mechaniki auta, to 4, nawet gdy olej wymienia się samodzielnie.
- **Eksploatacja czy akcesoria:** to, co się zużywa, to 6. To, co zostaje w aucie na dłużej, to 8.
- **Opony:** zakup i wymiana są razem, więc od razu widać pełny koszt opon.

**Dwa poziomy:** kategoria i opcjonalna podkategoria, np. „Opony i koła → Wymiana sezonowa”. Wydatek dodaje się szybko, a szczegóły zostają dla chętnych.

### Do ustalenia przed budową (propozycje)

1. **Kolejność.** Kategorie przed ratami, bo raty i wpłaty należą do kategorii 2. Odwrotna kolejność oznacza dwie przebudowy bazy.
2. **Serwis z kilkoma pozycjami.** Na jednej fakturze może być olej (4) i wymiana opon (5). Propozycja: kategorię ma każda pozycja, a nie cały wpis.
3. **Tankowanie, wydatek i serwis** zostają trzema formularzami. Zmienia się to, do której kategorii trafia koszt w statystykach.
4. **Własne kategorie** zostają. Użytkownik może też dodać własną podkategorię.
5. **Koszt kilometra „z zakupem”** to wszystko razem z kategorią 2, a „jazda” to wszystko bez niej.
6. **Terminy:** wzór „Przegląd” zmienia nazwę na „Badanie techniczne”, a obok powstaje „Przegląd serwisowy”.

### Dokąd przejdą dotychczasowe wpisy (propozycja)

| Teraz | Po zmianie |
|---|---|
| Tankowanie | 1 |
| OC/AC | 3 → OC i AC |
| Przegląd | 3 → Badanie techniczne |
| Opony | 5, bez podkategorii |
| Myjnia | 6 → Myjnia |
| Parking, Autostrady, Mandaty | 7 → podkategoria o tej samej nazwie |
| Serwis | 4, a pozycje o oponach 5 |
| Inne i własne kategorie | według nazwy i opisu, z podglądem do zatwierdzenia; reszta zostaje w „Inne” |

Przed zamianą aplikacja robi kopię, a żaden wpis nie zmienia kwoty, daty ani przebiegu.

## Uwaga 11: podpowiedzi kategorii (propozycja)

- Działa w telefonie, bez internetu: lista słów dla każdej podkategorii i Twoje wcześniejsze wpisy, które mają pierwszeństwo.
- To tylko propozycja do dotknięcia. Aplikacja nigdy nie zmienia kategorii sama.
- Gdy słowo pasuje do dwóch miejsc, pokazuje oba z wyjaśnieniem, np. „przegląd”: „Badanie techniczne (stacja kontroli)” i „Przegląd serwisowy (mechanik)”.
- Gdy nic nie pasuje, proponuje „Inne”.
