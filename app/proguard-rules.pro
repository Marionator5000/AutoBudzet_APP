# Z pliku znika tylko nieużywany kod, a reszta zostaje, jak była. Dzięki temu „Opis błędów” pokazuje prawdziwe nazwy,
# pliki i numery linii; po pełnej optymalizacji nie dałoby się z niego odczytać, gdzie zawiodło. Kod jest i tak publiczny.
-dontobfuscate
-dontoptimize
-keepattributes SourceFile,LineNumberTable

# ML Kit znajduje swoje części po nazwach z manifestu i tworzy je pustym konstruktorem, a stara reguła biblioteki
# firebase-components zostawia same klasy. Bez tego skanowanie wyłącza aplikację.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
