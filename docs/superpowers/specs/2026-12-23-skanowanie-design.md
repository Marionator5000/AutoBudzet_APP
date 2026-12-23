# Skanowanie licznika i paragonu (uwagi 6, 16 i 17)

Makiety: strona „Nowy wygląd”, dolny rząd (`NowySkan1`–`NowySkan4`), zatwierdzone przez właściciela. Wydanie 0.013.

## Po co

Przy dystrybutorze wpisanie pięciu liczb zajmuje chwilę i łatwo o pomyłkę. Aparat ma je odczytać, a człowiek tylko potwierdzić.

## Jak to działa

1. Ikona aparatu jest na górze formularza: w tankowaniu, wydatku i racie. W poprawianym wpisie też.
2. **Licznik.** Kierujesz ramkę na przebieg. Liczba, która powtórzy się w kilku kolejnych klatkach, pokazuje się na dole. „Zatwierdź” wpisuje ją do formularza i przechodzi dalej, „Pomiń” przechodzi bez wpisywania.
3. **Paragon**, tylko przy tankowaniu. Odczytuje litry, cenę, kwotę, datę i godzinę. „Zatwierdź” wypełnia formularz.
4. Pola można poprawić. Nic nie zapisuje się samo.

Przy wydatku i racie skanowanie kończy się na liczniku.

## Zasady odczytu

**Licznik.** Obok przebiegu są inne liczby: godzina, temperatura, zasięg, licznik dzienny. Dlatego:
- liczy się tylko tekst w ramce,
- przebieg ma być nie mniejszy niż ostatni i nie większy niż ostatni + 5000 km; gdy pasuje kilka liczb, wygrywa największa cyfra na ekranie,
- gdy nie ma ostatniego przebiegu, wystarczy liczba od 4 do 6 cyfr,
- pokazuje się dopiero liczba odczytana tak samo w 3 klatkach,
- gdy powtarza się liczba, która nie pasuje, ekran mówi, dlaczego jej nie bierze.

**Paragon.** Pewność daje mnożenie: litry × cena = kwota, z dokładnością do 2 groszy. Trójka, która się zgadza, wygrywa z każdą inną.
- Wartość paliwa musi potwierdzać reszta paragonu: suma albo powtórzona kwota, na przykład przy karcie.
- Rabat liczy się tylko wtedy, gdy jego wydrukowana kwota tłumaczy całą różnicę między pozycją a sumą. Rabat razem z innymi zakupami trzeba wpisać ręcznie.
- Paragon z hot-dogiem bez rabatu: kwota paliwa to wartość pozycji, a nie suma całego paragonu.
- Faktura z ceną netto i AdBlue odpadają.
- Lekko przekrzywiony obraz jest najpierw prostowany.
- Data musi się powtórzyć w dwóch klatkach, nie być z przyszłości ani starsza niż rok. Godzina tylko razem z datą, bo sama mogłaby być godziną otwarcia stacji.
- Stacja: tylko taka, którą właściciel już kiedyś wpisał i której nazwa jest na paragonie.
- Gdy coś się nie zgadza, nic się nie pokazuje. Lepiej wpisać ręcznie niż dostać złą liczbę.

## Czego nie robi

- Nie zapisuje zdjęć ani odczytanego tekstu, także w kopii.
- Nie wysyła zdjęć ani odczytanego tekstu; odczyt działa w telefonie, także bez zasięgu. Sama biblioteka wysyła do Google techniczne statystyki swojego działania ([warunki ML Kit](https://developers.google.com/ml-kit/terms)).
- Nie czyta faktur za serwis ani innych paragonów.

## Jak zbudowane

| Sposób | Za i przeciw | Wybór |
|---|---|---|
| Odczyt w telefonie, biblioteka Google z modelem w aplikacji | Działa bez internetu od pierwszego użycia; aplikacja większa o kilka MB | **Wybrane** |
| To samo, model pobierany przez Usługi Google | Mniejsza aplikacja, ale pierwszy odczyt wymaga internetu | Nie |
| Odczyt w internecie | Lepszy przy trudnych zdjęciach, ale płatny i wysyła zdjęcia | Nie |

- `:core`: `ScannedText` (wiersze z położeniem), `OdometerReader`, `ReceiptReader`. Czyste obliczenia, bez Androida, więc całość zasad ma testy na zmyślonych tekstach.
- `:app`: podgląd z aparatu (CameraX) i rozpoznawanie tekstu (ML Kit) za jednym małym interfejsem, żeby ekran dało się testować bez aparatu.
- Zgoda na aparat przy pierwszym użyciu. Po odmowie ekran mówi, jak ją włączyć, a formularz działa jak dotąd.
- Pliki tylko dla procesorów telefonów (`arm64-v8a` i `armeabi-v7a`). Drugi jest na zapas, bo bez pasującego pliku aktualizacja by się nie zainstalowała.

## Ryzyko

Bez prawdziwego telefonu nie sprawdzę, jak biblioteka czyta wyświetlacz w aucie właściciela. Dlatego 0.013 jest pierwszą próbą: właściciel mówi, co się nie odczytało, a zasady się dopasuje. Prawdziwe zdjęcia i paragony nigdy nie trafiają do repozytorium.
