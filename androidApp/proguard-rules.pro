# Règles R8 propres à l'application. Les bibliothèques fournissent les leurs.

# Ktor référence des classes facultatives absentes de l'application (journalisation SLF4J,
# outils de la JVM) : elles ne sont jamais chargées sur Android.
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**

# Garde les numéros de ligne dans les rapports de plantage de la Play Console
# (le fichier de correspondance est envoyé avec le bundle).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
