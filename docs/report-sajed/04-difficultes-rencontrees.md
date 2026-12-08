## Difficultés rencontrées

**Des versions imposées mais plus soutenues.** Le projet impose Spring Boot 3.3, dont le support open source s'est
terminé en juin 2025 (version 3.3.13). Spring Initializr ne propose plus cette version : les fichiers `pom.xml` ont donc
été écrits à la main. Il a aussi fallu choisir des bibliothèques compatibles : springdoc-openapi 2.6 (les versions 2.7 et
suivantes visent Spring Boot 3.4 et provoquent une erreur au démarrage) et, pour générer les classes JAXB, un plugin
compatible Jakarta (`org.jvnet.jaxb:jaxb-maven-plugin` 4), les anciens plugins `javax` ne fonctionnant plus avec
Spring Boot 3.

**Deux JDK sur le même poste.** `java -version` affichait Java 17, mais Maven utilisait Java 21, car la variable
`JAVA_HOME` pointait encore vers ce JDK. Le problème aurait pu rester invisible jusqu'au build Docker (qui utilise Java 17).
Il a été corrigé en faisant pointer `JAVA_HOME` vers le JDK 17, et `mvn -v` est devenu un contrôle systématique.

**Des téléchargements corrompus.** Sur notre connexion, des téléchargements HTTPS échouaient avec l'erreur TLS
`bad_record_mac`, aussi bien pour les dépendances Maven que pour les images Docker. Pour Maven, nous l'avons contourné en
relançant le build, en forçant TLS 1.2 et en limitant les téléchargements parallèles ; une fois les dépendances dans le
cache local, le problème disparaît. Cela nous a appris à télécharger les images Docker à l'avance, avant la démonstration.

**Des conflits d'environnement local.** Le port 5432 était déjà utilisé par le PostgreSQL d'un autre projet. La base de
test a donc été lancée sur le port 5433, sans modifier une ligne de code : il a suffi de changer la variable `DB_URL`, ce
qui illustre concrètement l'intérêt d'une configuration par variables d'environnement. Sous PowerShell, `curl` est un
alias d'une autre commande (il faut taper `curl.exe`), et le caractère `@` doit être mis entre guillemets.

**Des cas d'erreur subtils.** Depuis Spring 6.1, une URL inconnue lève une exception (`NoResourceFoundException`) qu'un
gestionnaire d'erreurs générique aurait transformée en 500. Notre `@RestControllerAdvice` réutilise le statut que portent
les exceptions de Spring : une URL inconnue donne bien un 404 au format habituel. De même, une catégorie de plat inconnue
est rejetée par Jackson et non par Bean Validation ; un gestionnaire dédié la transforme en 400 avec le champ fautif.

**Le travail à deux.** Les deux moitiés du projet ont été développées en parallèle. Il a fallu figer les contrats (URIs,
JSON, XSD, noms des variables d'environnement) avant de coder, garantir des identifiants de plats stables (1 à 12) dont
dépend l'Order Service, et respecter un ordre de fusion : l'XSD d'abord, puis le code. Les branches et les Pull Requests,
relues par l'autre membre du binôme avant fusion, rendent cette coordination visible dans l'historique Git.
