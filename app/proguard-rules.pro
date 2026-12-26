# Z pliku znika tylko nieużywany kod, a reszta zostaje, jak była. Dzięki temu „Opis błędów” pokazuje prawdziwe nazwy,
# pliki i numery linii; po pełnej optymalizacji nie dałoby się z niego odczytać, gdzie zawiodło. Kod jest i tak publiczny.
-dontobfuscate
-dontoptimize
-keepattributes SourceFile,LineNumberTable
