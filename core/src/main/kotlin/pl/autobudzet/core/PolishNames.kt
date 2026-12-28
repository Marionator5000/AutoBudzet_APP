package pl.autobudzet.core

import pl.autobudzet.core.PrintedText.plain

/**
 * Miasta i częste nazwy ulic, żeby odczyt z wydruku miał polskie litery i nie miał literówek: „RADONSKO” to Radomsko, a „LODZ” to Łódź.
 * Nazwa, której tu nie ma i która do niczego nie jest podobna, zostaje taka, jaką przeczytał aparat.
 */
internal object PolishNames {
    /**
     * [postcode] zawęża poprawki do miast z tej samej części kraju. Miasta mają kody z „00” na końcu, a wsie zwykle nie,
     * więc bez nich wieś zostaje wsią, nawet gdy nazywa się podobnie do miasta.
     */
    fun city(text: String, postcode: String): String? {
        val near = cities.filterValues { postcode.first() in regions.getValue(it) }
        return find(text, near) { read, name -> postcode.endsWith("00") && (isSlip(read, name, SHORTEST) || lost(read, name)) }
    }

    fun street(text: String): String? = find(text, streets) { read, name -> isSlip(read, name, SHORTEST_STREET) }

    /** Czy to dokładnie znana nazwa, a nie coś, co mogło powstać z pomyłki. */
    fun isKnown(text: String): Boolean = squash(text).let { it in cities || it in streets }

    private fun find(text: String, names: Map<String, String>, near: (String, String) -> Boolean): String? {
        val read = squash(text)
        names[read]?.let { return it }
        return names.filterKeys { near(read, it) }.values.distinct().singleOrNull()
    }

    /** Aparat widzi czasem odstęp w środku słowa. */
    fun squash(text: String): String = plain(text).replace(" ", "")

    /** Czy [read] to źle odczytane [name]: pomylone litery o podobnym kształcie albo Ł, które zlało się z „UL.”. */
    private fun isSlip(read: String, name: String, shortest: Int): Boolean {
        if (name.length < SHORTEST) return false
        if (name[0] == 'l' && read == name.drop(1)) return true
        if (name.length < shortest) return false
        if (read.length != name.length) return false
        val wrong = read.indices.filter { read[it] != name[it] }
        return wrong.size <= (if (name.length < LONG) 1 else 2) && wrong.all { i -> SHAPES.any { read[i] in it && name[i] in it } }
    }

    /** „CECHANÓW”: jedna litera zniknęła. */
    private fun lost(read: String, name: String): Boolean = name.length >= SHORTEST && read.length == name.length - 1 && name.indices.any { name.removeRange(it, it + 1) == read }

    private const val SHORTEST = 6

    /** Krótkie ulice są do siebie zbyt podobne: Rolna i Polna, Lisowa i Lipowa. */
    private const val SHORTEST_STREET = 8
    private const val LONG = 9

    /** Litery, które na wydruku z kasy łatwo pomylić; „ł” jest tu jako „l”. */
    private val SHAPES = listOf("iljtf1", "elfhbkr", "oqdcgu0", "mnhw", "vyuw", "bprs8", "zs27", "a4")

    private val byRegion = mapOf(
        '0' to "Warszawa,Ciechanów,Mława,Płońsk,Pułtusk,Ostrołęka,Legionowo,Nowy Dwór Mazowiecki,Wołomin,Radzymin,Marki,Ząbki,Zielonka,Kobyłka,Otwock,Józefów,Sierpc,Piaseczno,Pruszków," +
            "Grodzisk Mazowiecki,Żyrardów,Sochaczew,Mińsk Mazowiecki,Siedlce,Garwolin,Góra Kalwaria,Płock,Grójec,Gostynin,Wyszogród,Drobin,Raciąż,Żuromin,Przasnysz,Maków Mazowiecki,Wyszków,Ostrów Mazowiecka," +
            "Węgrów,Sokołów Podlaski,Łosice,Dęblin,Ryki,Piastów,Milanówek,Błonie,Ożarów Mazowiecki,Łomianki,Konstancin-Jeziorna,Karczew,Sulejówek,Halinów,Tłuszcz,Serock,Zakroczym,Nasielsk,Glinojeck,Bieżuń,Gąbin,Mszczonów",
        '1' to "Olsztyn,Białystok,Suwałki,Łomża,Ełk,Augustów,Giżycko,Kętrzyn,Mrągowo,Szczytno,Ostróda,Iława,Działdowo,Nidzica,Bartoszyce,Lidzbark Warmiński,Morąg,Olecko,Gołdap,Pisz,Sokółka,Bielsk Podlaski," +
            "Hajnówka,Zambrów,Grajewo,Kolno,Siemiatycze,Wysokie Mazowieckie,Mońki,Nowe Miasto Lubawskie,Lubawa,Braniewo,Pasłęk,Orneta,Dobre Miasto,Biskupiec,Węgorzewo,Łapy,Sejny",
        '2' to "Lublin,Zamość,Chełm,Biała Podlaska,Puławy,Świdnik,Kraśnik,Łuków,Biłgoraj,Lubartów,Łęczna,Krasnystaw,Hrubieszów,Tomaszów Lubelski,Radzyń Podlaski,Włodawa,Janów Lubelski,Parczew,Opole Lubelskie," +
            "Międzyrzec Podlaski,Kielce,Ostrowiec Świętokrzyski,Starachowice,Skarżysko-Kamienna,Sandomierz,Końskie,Jędrzejów,Busko-Zdrój,Staszów,Pińczów,Włoszczowa,Opatów,Radom,Kozienice,Pionki,Szydłowiec,Iłża,Zwoleń,Białobrzegi,Przysucha",
        '3' to "Kraków,Tarnów,Nowy Sącz,Oświęcim,Chrzanów,Olkusz,Nowy Targ,Bochnia,Gorlice,Zakopane,Skawina,Wieliczka,Andrychów,Kęty,Wadowice,Trzebinia,Myślenice,Libiąż,Brzesko,Limanowa,Rabka-Zdrój,Miechów," +
            "Dąbrowa Tarnowska,Proszowice,Niepołomice,Sucha Beskidzka,Krynica-Zdrój,Rzeszów,Przemyśl,Stalowa Wola,Mielec,Tarnobrzeg,Krosno,Dębica,Sanok,Jarosław,Jasło,Łańcut,Ropczyce,Przeworsk,Nisko,Leżajsk,Brzozów,Kolbuszowa,Lubaczów,Żywiec",
        '4' to "Katowice,Częstochowa,Sosnowiec,Gliwice,Zabrze,Bytom,Rybnik,Ruda Śląska,Tychy,Dąbrowa Górnicza,Chorzów,Jaworzno,Jastrzębie-Zdrój,Mysłowice,Siemianowice Śląskie,Żory,Tarnowskie Góry,Będzin,Piekary Śląskie," +
            "Racibórz,Świętochłowice,Zawiercie,Wodzisław Śląski,Mikołów,Cieszyn,Bielsko-Biała,Czechowice-Dziedzice,Myszków,Lubliniec,Knurów,Pszczyna,Ustroń,Skoczów,Wisła,Kłobuck,Orzesze,Opole,Kędzierzyn-Koźle,Nysa,Brzeg," +
            "Kluczbork,Prudnik,Strzelce Opolskie,Krapkowice,Namysłów,Głubczyce,Olesno,Zdzieszowice",
        '5' to "Wrocław,Wałbrzych,Legnica,Jelenia Góra,Lubin,Świdnica,Bolesławiec,Oleśnica,Dzierżoniów,Oława,Zgorzelec,Bielawa,Kłodzko,Jawor,Świebodzice,Nowa Ruda,Polkowice,Lubań,Trzebnica,Ząbkowice Śląskie,Strzelin," +
            "Złotoryja,Kamienna Góra,Wołów,Milicz,Syców,Brzeg Dolny,Środa Śląska,Kąty Wrocławskie,Strzegom,Chojnów,Bystrzyca Kłodzka,Karpacz,Szklarska Poręba,Oborniki Śląskie",
        '6' to "Poznań,Kalisz,Konin,Piła,Ostrów Wielkopolski,Gniezno,Leszno,Luboń,Września,Śrem,Swarzędz,Krotoszyn,Turek,Jarocin,Kościan,Wągrowiec,Środa Wielkopolska,Koło,Rawicz,Gostyń,Chodzież,Szamotuły,Nowy Tomyśl," +
            "Pleszew,Kępno,Ostrzeszów,Oborniki,Złotów,Trzcianka,Czarnków,Wolsztyn,Słupca,Grodzisk Wielkopolski,Międzychód,Mosina,Zielona Góra,Gorzów Wielkopolski,Nowa Sól,Żary,Żagań,Świebodzin,Międzyrzecz,Słubice,Sulechów," +
            "Gubin,Lubsko,Wschowa,Kostrzyn nad Odrą,Krosno Odrzańskie,Szprotawa,Głogów",
        '7' to "Szczecin,Koszalin,Stargard,Kołobrzeg,Świnoujście,Szczecinek,Police,Wałcz,Białogard,Goleniów,Gryfino,Nowogard,Gryfice,Świdwin,Choszczno,Barlinek,Myślibórz,Dębno,Kamień Pomorski,Pyrzyce,Drawsko Pomorskie," +
            "Sławno,Darłowo,Złocieniec,Trzebiatów,Połczyn-Zdrój,Międzyzdroje,Słupsk,Ustka,Bytów,Miastko",
        '8' to "Gdańsk,Gdynia,Sopot,Tczew,Wejherowo,Rumia,Starogard Gdański,Chojnice,Kwidzyn,Malbork,Reda,Pruszcz Gdański,Kościerzyna,Lębork,Puck,Władysławowo,Kartuzy,Żukowo,Elbląg,Sztum,Człuchów,Nowy Dwór Gdański," +
            "Bydgoszcz,Toruń,Włocławek,Grudziądz,Inowrocław,Brodnica,Świecie,Chełmno,Nakło nad Notecią,Rypin,Solec Kujawski,Chełmża,Lipno,Golub-Dobrzyń,Wąbrzeźno,Aleksandrów Kujawski,Ciechocinek,Tuchola,Mogilno,Żnin," +
            "Radziejów,Kruszwica,Janikowo,Koronowo,Barcin,Pelplin",
        '9' to "Łódź,Piotrków Trybunalski,Pabianice,Tomaszów Mazowiecki,Bełchatów,Zgierz,Skierniewice,Kutno,Radomsko,Sieradz,Zduńska Wola,Łowicz,Wieluń,Aleksandrów Łódzki,Opoczno,Ozorków,Konstantynów Łódzki,Łask,Głowno," +
            "Koluszki,Rawa Mazowiecka,Brzeziny,Łęczyca,Wieruszów,Poddębice,Krośniewice,Żychlin,Sulejów,Stryków,Tuszyn,Rzgów",
    )
    private val regions: Map<String, List<Char>> = byRegion.flatMap { (region, names) -> names.split(',').map { it to region } }.groupBy({ it.first }, { it.second })
    private val cities = regions.keys.associateBy(::squash)
    private val streets = (
        "Reymonta,Łukasiewicza,Mickiewicza,Słowackiego,Sienkiewicza,Kościuszki,Piłsudskiego,Kopernika,Konopnickiej,Żeromskiego,Prusa,Chopina,Moniuszki,Matejki,Kochanowskiego,Norwida,Asnyka,Orzeszkowej,Kraszewskiego,Fredry," +
            "Krasickiego,Krasińskiego,Tuwima,Staffa,Tetmajera,Wyspiańskiego,Witosa,Sikorskiego,Andersa,Maczka,Hallera,Kilińskiego,Dąbrowskiego,Pułaskiego,Poniatowskiego,Sobieskiego,Jagiellońska,Jagiełły,Batorego,Chrobrego,Łokietka," +
            "Traugutta,Mireckiego,Okrzei,Narutowicza,Korfantego,Paderewskiego,Curie-Skłodowskiej,Skłodowskiej-Curie,Kołłątaja,Staszica,Bema,Czarnieckiego,Żółkiewskiego,Chodkiewicza,Zamoyskiego,Popiełuszki,Wyszyńskiego,Jana Pawła II," +
            "Armii Krajowej,Wojska Polskiego,Powstańców,Powstańców Warszawy,Powstańców Śląskich,Bohaterów,Solidarności,Niepodległości,Wolności,Zwycięstwa,Pokoju,Jedności,3 Maja,1 Maja,11 Listopada,Grunwaldzka,Piastowska,Królewska,Zamkowa," +
            "Rolna,Lisowa,Płaska,Włocławska,Światowa,Warszawska,Krakowska,Gdańska,Poznańska,Wrocławska,Łódzka,Lubelska,Toruńska,Bydgoska,Olsztyńska,Białostocka,Katowicka,Szczecińska,Kielecka,Radomska,Rzeszowska,Wileńska,Lwowska,Mazowiecka,Śląska,Wielkopolska," +
            "Główna,Rynek,Rynkowa,Targowa,Kościelna,Szkolna,Sportowa,Parkowa,Ogrodowa,Kwiatowa,Różana,Słoneczna,Leśna,Polna,Łąkowa,Zielona,Lipowa,Brzozowa,Dębowa,Sosnowa,Świerkowa,Klonowa,Akacjowa,Topolowa,Wierzbowa,Jesionowa,Kasztanowa," +
            "Długa,Krótka,Szeroka,Wąska,Prosta,Nowa,Stara,Górna,Dolna,Boczna,Cicha,Spokojna,Wesoła,Jasna,Piękna,Wiejska,Miejska,Podmiejska,Osiedlowa,Graniczna,Kolejowa,Dworcowa,Lotnicza,Portowa,Rzeczna,Nadrzeczna,Mostowa,Młyńska,Wodna," +
            "Morska,Nadmorska,Jeziorna,Górska,Przemysłowa,Fabryczna,Składowa,Robotnicza,Rzemieślnicza,Budowlanych,Hutnicza,Górnicza,Chemików,Metalowców,Strażacka,Pocztowa,Handlowa,Krucza,Sokola,Łabędzia,Zachodnia,Wschodnia,Północna,Południowa," +
            "Piaskowa,Kamienna,Żwirowa,Gliniana,Polska,Europejska,Obwodowa,Obwodnica,Tysiąclecia,Kazimierza Wielkiego,Wspólna,Żwirki i Wigury,Ofiar Katynia"
        ).split(',').associateBy(::squash)
}
