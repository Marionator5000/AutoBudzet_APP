# Kategorie i podpowiedzi – plan wykonania

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Dwupoziomowe kategorie, jeden formularz wydatku z pozycjami i podpowiedzi kategorii; wydanie 0.009.

**Architecture:** Lista wbudowanych kategorii, słownik i zamiana starych danych są w `:core`. `Service` znika, a `Expense` dostaje pozycje. Baza przechodzi na wersję 4 jedną migracją SQL z zamianą jednoznaczną; dokładniejsze propozycje liczy Kotlin i zapisuje dopiero po zatwierdzeniu.

**Tech Stack:** bez nowych zależności.

**Spec:** `docs/superpowers/specs/2026-12-23-kategorie-design.md`

## Global Constraints

- Obowiązują ograniczenia z planów etapów 1–3. Żaden wpis nie może zmienić kwoty, daty, godziny ani przebiegu.
- Numery wbudowanych kategorii są stałe: główna `n * 1000`, podkategoria `n * 1000 + k`, „Inne” 9000. Własne mają numery powyżej 9000 albo dotychczasowe.
- Kopie w formatach 1–3 i pliki CSV z wersji 0.006–0.008 muszą się wczytać.

## Review Focus

1. Stary plik CSV wczytany po zamianie kategorii: żadnych powtórzeń (zadanie 2).
2. Wpis serwisowy z kilkoma pozycjami i warsztatem: po migracji ta sama suma, kolejność i warsztat (zadanie 3).
3. Kopia sprzed zmiany odtworzona po zmianie daje to samo co migracja bazy (zadania 2 i 3).
4. Tekst bez polskich znaków, z wielkiej litery i ucięty w połowie słowa nadal podpowiada (zadanie 1).
5. Usunięcie przedostatniej pozycji wraca do zwykłego wydatku bez utraty kwoty (zadanie 4).

---

### Task 1: Kategorie i podpowiedzi

**Files:** Create `core/.../BuiltInCategories.kt`, `CategorySuggester.kt`; Modify `Model.kt`; Test `CategorySuggesterTest.kt`

**Produces:** `Category(id, name, builtIn, parentId: Long? = null)`; `object BuiltInCategories { val all: List<Category>; const val FUEL = 1000L; PURCHASE = 2000L; SERVICE = 4000L; OTHER = 9000L }`; `fun mainId(categoryId: Long, categories: List<Category>): Long`; `data class Suggestion(val category: Category, val main: Category, val hint: String?, val whole: Boolean)`; `class CategorySuggester(categories, entries) { fun suggest(text: String, limit: Int = 3): List<Suggestion> }`

- [ ] Testy: klocki, KLOCKI, „kloc”, „plyn do spryskiwaczy”, „przegląd” → dwie z wyjaśnieniem, wpisywane wcześniej ma pierwszeństwo, nieznane → „Inne”, za krótki tekst → nic; każda podkategoria podpowiada się po własnej nazwie → FAIL → implementacja → PASS → commit

### Task 2: Wydatek z pozycjami, obliczenia, kopia, CSV i import

**Files:** Modify `Model.kt`, `History.kt`, `Statistics.kt`, `Frequent.kt`, `BackupFormat.kt` (`VERSION = 4`), `CsvFormat.kt`, `ImportPlan.kt`; Create `LegacyCategories.kt`; testy tych plików

**Produces:** `ExpenseItem(categoryId, amountGr, description: String?)`; `Expense(id, carId, date, odometerKm, items, place: String?, time)`; `GroupCost(id, name, amountGr, parts: List<GroupCost>)`; `Stats.grPerKmWithPurchase`, `Stats.hasPurchase`; `Statistics.build(..., withPurchase: Boolean = false)`; `LegacyCategories.newId(old: Category): Long`

- [ ] Testy → FAIL → implementacja → PASS → commit

### Task 3: Baza w wersji 4

**Files:** Modify `Rows.kt`, `EntryDao.kt`, `AppDatabase.kt` (`MIGRATION_3_4`), `EntryRepository.kt`; Test `MigrationTest.kt`, `EntryRepositoryTest.kt`

- [ ] Testy: migracja z 1, 2 i 3; wynik równy odtworzeniu starej kopii; wbudowane kategorie uzupełniają się przy otwarciu i po odtworzeniu → FAIL → implementacja → PASS → commit

### Task 4: Formularz wydatku

**Files:** Modify `ExpenseViewModel.kt`, `ExpenseFields.kt`, `EntryScreen.kt`, `AddMenu.kt`, `Icons.kt`, `AppNav.kt`, `ReminderViewModel.kt`; Create `CategoryPicker.kt`; Delete `ServiceViewModel.kt`, `ServiceFields.kt`; testy

- [ ] Testy według makiet KatPodpowiedz, KatPrzeglad, KatFaktura, KatLista → FAIL → implementacja → PASS → zrzuty → commit

### Task 5: Statystyki, kategorie w „Więcej” i ekran „Nowe kategorie”

**Files:** Modify `StatsScreen.kt`, `StatsViewModel.kt`, `Charts.kt`, `CategoriesScreen.kt`, `HistoryScreen.kt`; Create `core/.../CategoryReview.kt`, `ui/more/CategoryReviewScreen.kt`; testy

- [ ] Testy według makiet KatStatystyki, KatZamiana → FAIL → implementacja → PASS → zrzuty → commit

### Task 6: Wydanie 0.009

- [ ] Prywatny plik właściciela przechodzi całą drogę (import w starej postaci, zamiana, ponowny import bez powtórzeń) → niezależna recenzja → pełny zestaw → wydanie, stan uwag 10 i 11
