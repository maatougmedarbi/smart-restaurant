# Smart Restaurant

## Plateforme de commande de repas à microservices REST, gRPC et SOAP

Rapport de mini-projet — Architecture SOA et Services Web

Réalisé par : Maatoug Mohamed Larbi et Sajed Dhiab

Enseignante : Dr. Ing. Ghada Feki

Encadrant : M. Hajlaoui Chiheb

Faculté des Sciences de Monastir — Année universitaire 2026-2027

Décembre 2026

Dépôt Git : https://github.com/maatougmedarbi/smart-restaurant

---

## 1. Introduction

Ce rapport présente Smart Restaurant, une application de commande de repas en ligne réalisée dans le cadre du
mini-projet du module Architecture SOA et Services Web. L'objectif du projet est de concevoir une application
cloud-native découpée en microservices Spring Boot 3, chacun exposé avec le style de service le plus adapté à son
rôle : REST, gRPC ou SOAP. Les services communiquent réellement entre eux, résistent à la panne de leurs voisins et
démarrent ensemble avec une seule commande, `docker compose up`.

Le rapport décrit d'abord le problème traité, puis l'architecture retenue et la justification de chaque protocole.
Il détaille ensuite la conception des trois services, leur conteneurisation, les mécanismes de résilience et la
démarche de test. Il se termine par les difficultés rencontrées, les limites de la solution et les pistes
d'amélioration.

Le travail a été réparti par service, ce que reflète l'historique Git du dépôt :

| Membre | Responsabilités |
|---|---|
| Maatoug Mohamed Larbi | Order Service (gRPC), contrat `.proto`, client REST et client SOAP, résilience (Resilience4j), API Gateway, `docker-compose.yml`, console web et son BFF, README |
| Sajed Dhiab | Restaurant Service (REST), Payment Service (SOAP), contrats OpenAPI, XSD et WSDL, collection Postman |

## 2. Problème traité

Un client souhaite commander des plats auprès d'un restaurant et suivre sa commande jusqu'à la livraison. Pour
cela, la plateforme doit gérer le catalogue des restaurants et de leurs plats, vérifier au moment de la commande
que chaque plat existe, appartient au restaurant choisi et est disponible, calculer le montant, encaisser le
paiement auprès d'un prestataire externe, puis informer le client de chaque étape (confirmation, préparation,
livraison).

Ce domaine se découpe naturellement en trois responsabilités indépendantes, qui évoluent à des rythmes différents
et appartiennent à des acteurs différents :

- **le catalogue** (restaurants et plats), consulté très souvent et modifié par les restaurateurs ;
- **les commandes**, qui orchestrent le processus et suivent un cycle de vie précis ;
- **le paiement**, assuré par un partenaire externe dont on ne maîtrise pas l'interface.

Les ressources métier manipulées sont le restaurant, le plat, la commande (avec ses lignes) et la transaction de
paiement. Une commande passe par les états suivants :

| État | Transitions autorisées |
|---|---|
| PENDING (en attente de paiement) | CONFIRMED, PAYMENT_FAILED, CANCELLED |
| CONFIRMED | PREPARING, CANCELLED |
| PREPARING | OUT_FOR_DELIVERY |
| OUT_FOR_DELIVERY | DELIVERED |
| DELIVERED, PAYMENT_FAILED, CANCELLED | aucune (états finaux) |

Les règles du prestataire de paiement sont simulées : un paiement est refusé si le montant dépasse 500 TND ou si le
client est marqué `BLOCKED`.

## 3. Architecture

### 3.1 Vue d'ensemble

L'application comprend trois services métier, une API Gateway et trois bases PostgreSQL. Une console web,
présentée en section 8, s'y ajoute en complément.

![Architecture de Smart Restaurant](architecture.svg)

*Figure 1 — Architecture de Smart Restaurant et flux d'appels*

| Service | Style | Rôle | Port(s) | Base |
|---|---|---|---|---|
| api-gateway | nginx | Point d'entrée unique : REST, gRPC et SOAP | 8080 | aucune |
| restaurant-service | REST/JSON | Catalogue : restaurants et plats | 8081 | restaurant-db |
| order-service | gRPC | Création et suivi des commandes, orchestration | 9090 (gRPC), 8082 (Actuator) | order-db |
| payment-service | SOAP | Prestataire de paiement simulé | 8083 | payment-db |

### 3.2 Principes de découpage

Chaque service est une application Spring Boot autonome (Java 17, Spring Boot 3.3) avec **sa propre base de
données**, jamais partagée : un service ne lit pas les tables d'un autre, il passe toujours par son API. Les
services sont **sans état** : toutes les données sont en base, ce qui permet de redémarrer ou de remplacer un
conteneur sans rien perdre. Ils se trouvent par **le DNS de Docker Compose** : l'Order Service appelle simplement
`http://restaurant-service:8081` et `http://payment-service:8083/ws`.

L'Order Service est l'orchestrateur. La création d'une commande se déroule ainsi :

1. le client appelle `CreateOrder` (gRPC) ;
2. pour chaque plat, l'Order Service appelle `GET /api/v1/dishes/{id}` sur le Restaurant Service (REST) pour
   vérifier son existence, son restaurant, sa disponibilité et lire son prix ;
3. il calcule le total et enregistre la commande à l'état `PENDING` ;
4. il appelle l'opération `ProcessPayment` du Payment Service (SOAP), avec l'identifiant de la commande comme
   référence ;
5. la commande devient `CONFIRMED` (paiement accepté), `PAYMENT_FAILED` (paiement refusé) ou reste `PENDING`
   (prestataire indisponible) ; chaque changement est diffusé aux clients abonnés à `WatchOrder`.

Le projet comporte donc **deux appels inter-services réels avec deux protocoles différents** : gRPC vers REST, et
gRPC vers SOAP.

### 3.3 L'API Gateway

L'énoncé demande « Spring Cloud Gateway ou équivalent ». Nous avons choisi **nginx**, car la gateway doit transmettre
à la fois du REST (HTTP/1.1) et du gRPC (HTTP/2) sur un même port. nginx sait relayer le gRPC en clair (`grpc_pass`),
y compris les flux de longue durée, alors que Spring Cloud Gateway impose HTTP/2 avec TLS pour router du gRPC.
nginx ne demande aucune ligne de code, seulement un fichier de configuration, et son image est beaucoup plus
légère qu'une application Java.

La gateway route `/api/v1/` vers le Restaurant Service, les appels gRPC (`/smartrestaurant.order.v1.OrderService/`,
ainsi que la réflexion et le health check gRPC) vers l'Order Service, et `/ws` vers le Payment Service. Les noms des
services sont résolus à chaque requête par le DNS de Docker : la gateway démarre même si un service est arrêté et
répond alors par une erreur 502, au lieu de refuser de démarrer.

## 4. Choix et justification des protocoles

### 4.1 REST pour le catalogue

Les restaurants et les plats sont des **ressources** que l'on crée, lit, modifie et supprime : c'est exactement le
modèle de REST, où l'URI désigne la ressource et le verbe HTTP l'action. REST apporte un JSON simple, lisible et
consommable par n'importe quel client web ou mobile, l'usage natif de HTTP (codes de statut, en-tête `Location`,
mise en cache possible des lectures, le menu changeant peu) et un contrat documenté sans outillage lourd grâce à
OpenAPI. Ces lectures sont aussi très fréquentes, puisque chaque commande vérifie ses plats : un protocole léger est
préférable.

### 4.2 gRPC pour les commandes

Les commandes sont un échange **interne**, entre la gateway, l'Order Service et les applications du restaurant ou
du livreur, avec un besoin de **suivi en temps réel**. gRPC répond à ces deux besoins :

- un **contrat strict** (`.proto`) à partir duquel le code client et serveur est généré, sans écart possible ;
- des messages binaires (Protocol Buffers) sur **HTTP/2**, plus compacts et plus rapides à traiter que du JSON ;
- le **streaming serveur**, utilisé par `WatchOrder` : le serveur pousse chaque changement de statut au client,
  sans que celui-ci ait à interroger le service en boucle ;
- des **codes de statut** standard et des **deadlines** fixées par le client, qui conviennent bien à un service
  appelé par d'autres programmes.

### 4.3 SOAP pour le paiement

Dans un vrai projet, SOAP s'impose rarement par goût : il s'impose parce que **le prestataire l'expose ainsi**.
Beaucoup de banques et de systèmes de paiement historiques proposent encore des services SOAP, et l'application
doit s'y adapter. Notre Payment Service joue le rôle de ce partenaire externe. SOAP présente d'ailleurs de vrais
atouts pour des échanges financiers : un contrat strict et typé (XSD), un WSDL qui décrit entièrement le service, des
erreurs standardisées (SOAP Fault) et des standards de sécurité attendus dans le domaine bancaire (WS-Security).
En contrepartie, SOAP est verbeux et lourd à tester à la main, ce qui reste acceptable pour un appel unique par
commande, où la rigueur du contrat compte plus que la légèreté.

### 4.4 Synthèse

| Critère | REST (catalogue) | gRPC (commandes) | SOAP (paiement) |
|---|---|---|---|
| Consommateur | clients web, Order Service | applications internes | Order Service |
| Format | JSON | Protocol Buffers (binaire) | XML (enveloppe SOAP) |
| Contrat | OpenAPI 3 | `order.proto` | XSD puis WSDL |
| Point fort utilisé | ressources et verbes HTTP | streaming, deadlines | contrat strict, SOAP Fault |
| Erreurs | codes HTTP + JSON commun | codes de statut gRPC | SOAP Fault |

## 5. Conception des services

### 5.1 Restaurant Service (REST)

L'API, versionnée sous `/api/v1`, manipule deux ressources. Les URIs sont des noms au pluriel ; l'action est portée
par le verbe, jamais par l'URI.

| Verbe | URI | Rôle |
|---|---|---|
| GET, POST | `/api/v1/restaurants` | lister (filtre `?cuisineType=`), créer |
| GET, PUT, DELETE | `/api/v1/restaurants/{id}` | lire, remplacer, supprimer |
| GET, POST | `/api/v1/restaurants/{id}/dishes` | menu d'un restaurant (filtre `?available=`), ajouter un plat |
| GET, PUT, DELETE | `/api/v1/dishes/{id}` | lire, remplacer, supprimer un plat |
| PATCH | `/api/v1/dishes/{id}/availability` | modifier uniquement la disponibilité |

Chaque réponse utilise le code HTTP qui décrit le résultat : 200 pour une lecture ou une mise à jour, 201 avec un
en-tête `Location` pour une création, 204 pour une suppression, 400 pour une requête invalide, 404 pour une
ressource inconnue, et 500 uniquement pour une erreur inattendue, avec un message générique.

Les corps de requête sont des DTO (`record` Java) validés par Bean Validation (`@Valid`) : nom et adresse
obligatoires, prix d'au moins 0,01, catégorie parmi `STARTER`, `MAIN`, `DESSERT`, `DRINK`. Toutes les erreurs
passent par **un seul** `@RestControllerAdvice`, qui produit un format JSON commun
(`timestamp`, `status`, `error`, `message`, `path`, `fieldErrors`). Les entités JPA ne sortent jamais de la couche
service : l'API renvoie des DTO, ce qui découple le contrat JSON du schéma de la base. Le prix est un `BigDecimal`,
car un `double` produit des erreurs d'arrondi inacceptables pour de l'argent.

La documentation est générée par springdoc (Swagger UI sur `/swagger-ui.html`) et une copie est versionnée dans
`contracts/openapi/restaurant-v1.yaml`. La version figure dans l'URI : une future version incompatible pourrait
être servie sous `/api/v2` pendant que les clients existants restent sur `/api/v1`.

### 5.2 Order Service (gRPC)

Le contrat `contracts/proto/order.proto` (package `smartrestaurant.order.v1`) a été écrit avant le code ; les
classes Java en sont générées à chaque build. Il définit quatre RPC :

| RPC | Type | Rôle |
|---|---|---|
| `CreateOrder` | unaire | valider les plats (REST), calculer le total, payer (SOAP) |
| `GetOrder` | unaire | lire une commande |
| `UpdateOrderStatus` | unaire | faire avancer la commande (préparation, livraison, annulation) |
| `WatchOrder` | streaming serveur | recevoir le statut courant puis chaque changement |

Quelques choix de conception :

- **L'argent n'est jamais un nombre flottant** : les montants circulent en texte décimal (`"12.50"`) dans le
  contrat et en `BigDecimal` dans le code.
- **L'évolution du contrat est prévue** : on n'ajoute que de nouveaux champs avec de nouveaux numéros, un numéro de
  champ n'est jamais réutilisé (il est marqué `reserved` en cas de suppression), et un changement incompatible
  donnerait un nouveau package `v2`. Chaque énumération commence par une valeur `UNSPECIFIED = 0`, comme le veut
  proto3.
- **Les erreurs utilisent les codes de statut gRPC** : les exceptions métier sont traduites en un seul endroit
  (`@GrpcAdvice`).

| Situation | Code gRPC |
|---|---|
| commande vide, quantité nulle, plat d'un autre restaurant | `INVALID_ARGUMENT` |
| commande ou plat inconnu | `NOT_FOUND` |
| plat indisponible, transition de statut interdite | `FAILED_PRECONDITION` |
| service appelé indisponible ou circuit breaker ouvert | `UNAVAILABLE` |
| erreur inattendue | `INTERNAL` (sans détail technique) |

Un paiement refusé n'est **pas** une erreur : la commande est renvoyée normalement avec le statut
`PAYMENT_FAILED` et un message explicatif.

`WatchOrder` s'appuie sur un mécanisme de publication interne : chaque changement de statut est publié, et le
flux de chaque client abonné reçoit l'événement. Le flux se termine de lui-même quand la commande atteint un état
final, et l'abonnement est supprimé si le client annule l'appel.

**Deadline côté client.** Chaque appel gRPC est lancé avec une deadline : le client indique combien de temps il
accepte d'attendre (option `-max-time` de grpcurl, `withDeadlineAfter` dans les tests et dans le BFF). Passé ce
délai, l'appel se termine par `DEADLINE_EXCEEDED`. La commande n'est pas perdue pour autant : elle est enregistrée
et sera confirmée plus tard.

La création d'une commande n'est volontairement pas une seule transaction : aucune connexion à la base n'est
gardée pendant les appels réseau, qui peuvent durer plusieurs secondes. La commande est enregistrée `PENDING`
avant le paiement, car son identifiant sert de référence de paiement.

### 5.3 Payment Service (SOAP)

Le service a été construit **contract-first** :

1. l'**XSD** (`contracts/soap/payment.xsd`) décrit les quatre messages des deux opérations, `ProcessPayment` et
   `VerifyPayment`, ainsi que les énumérations de méthode (CARD, CASH, WALLET) et de statut (APPROVED, REJECTED) ;
   il a été commité avant toute ligne de Java, ce que l'historique Git permet de vérifier ;
2. les **classes Java sont générées** à partir de l'XSD à chaque build (`jaxb-maven-plugin`) et ne sont jamais
   modifiées à la main ;
3. le **WSDL est généré** au démarrage à partir du même XSD et servi sur `/ws/payment.wsdl`.

Un intercepteur valide chaque requête contre l'XSD : un message mal formé est rejeté avant d'atteindre la logique
métier. Il faut distinguer deux situations. **Un refus de paiement est une réponse normale** : si le montant dépasse
500 TND ou si le client est `BLOCKED`, le service répond `status = REJECTED`. **Un SOAP Fault signale une requête
invalide** : il porte le code `Client` et un message qui commence par un code lisible par l'appelant
(`INVALID_AMOUNT`, `INVALID_REQUEST`, `TRANSACTION_NOT_FOUND`). Comme l'impose SOAP 1.1, un fault est renvoyé avec
le code HTTP 500.

Enfin, le service est **idempotent** : la colonne `orderId` est unique, et une commande déjà traitée renvoie la
transaction existante au lieu d'en créer une nouvelle. C'est ce qui rend les nouvelles tentatives de l'Order
Service sans danger : un client n'est jamais débité deux fois.

Côté Order Service, l'appel SOAP passe par un `WebServiceTemplate` de Spring WS, avec des classes JAXB générées à
partir du même XSD. L'appel REST passe par un `RestClient`.

## 6. Conteneurisation, cloud-native et résilience

### 6.1 Docker et Docker Compose

Chaque service Java possède un **Dockerfile multi-stage** : une première étape compile le projet avec Maven (et
génère le code à partir des contrats), une seconde ne garde que le JAR sur une image JRE Alpine légère, exécutée par
un utilisateur non root. La gateway, qui n'a rien à compiler, part directement de l'image nginx Alpine. Le `docker-compose.yml` déclare un **réseau dédié**, un **volume nommé** par base de données,
un **healthcheck** pour chaque conteneur (`/actuator/health` pour les services, `pg_isready` pour les bases) et
l'**ordre de démarrage** avec `depends_on: condition: service_healthy` : les bases démarrent d'abord, puis le
Restaurant et le Payment Service, puis l'Order Service, et enfin la gateway.

L'application démarre entièrement avec **une seule commande**, `docker compose up --build`, sur une machine qui ne
possède que Docker : la compilation se fait dans les images.

### 6.2 Principes cloud-native

- **Configuration externalisée** : URL, ports et identifiants viennent de variables d'environnement. Sans fichier
  `.env`, Compose utilise des valeurs de développement (bases locales jetables) ; pour un vrai déploiement, on copie
  `.env.example` en `.env`, qui est ignoré par Git. Aucun secret réel n'est dans le dépôt.
- **Services sans état**, **logs sur la sortie standard** (lisibles avec `docker compose logs`) et **endpoints de
  santé** Spring Boot Actuator.
- **Découverte de services** par le DNS de Docker Compose, sans adresse IP codée en dur.

### 6.3 Résilience

Chaque appel réseau de l'Order Service est protégé par trois mécanismes Resilience4j : un **timeout** explicite,
un **retry avec backoff exponentiel** et un **circuit breaker**.

| Paramètre | Appel REST (restaurant) | Appel SOAP (paiement) |
|---|---|---|
| Timeouts | connexion 2 s, lecture 3 s | connexion 2 s, lecture 3 s |
| Retry | 3 tentatives, 200 ms puis ×2 | 3 tentatives, 300 ms puis ×2 |
| Circuit breaker | ouvert si 50 % d'échecs sur 4 appels, pendant 10 s | identique |
| Repli | `UNAVAILABLE` (impossible de valider une commande sans ses plats) | commande gardée `PENDING` |
| Pourquoi le retry est sûr | `GET` est idempotent | paiement idempotent par `orderId` |

Pour le paiement, la méthode de repli garde la commande à l'état `PENDING` avec le message « Payment service
unavailable, order kept pending » : la commande n'est pas perdue. Une tâche planifiée reprend ensuite, toutes les
15 secondes, les commandes en attente depuis plus de 30 secondes : dès que le prestataire est de retour, elles sont
payées et passent `CONFIRMED`, et les clients abonnés à `WatchOrder` le voient sans rien faire.

Ces mécanismes se démontrent par une panne simulée :

1. `docker compose stop payment-service` : les nouvelles commandes restent `PENDING`, puis le circuit `payment`
   passe `OPEN` (visible sur `/actuator/circuitbreakers`) et le repli répond immédiatement. Après
   `docker compose start payment-service`, les commandes passent `CONFIRMED` en une trentaine de secondes.
2. Avec `PAYMENT_SIMULATED_DELAY_MS=5000`, chaque tentative dépasse le timeout de 3 s : après trois tentatives, le
   repli s'applique, et les journaux du Payment Service montrent que les tentatives répétées n'ont créé qu'une seule
   transaction.
3. `docker compose stop restaurant-service` : `CreateOrder` répond `UNAVAILABLE`, puis le circuit `restaurant`
   s'ouvre et la réponse devient immédiate.

## 7. Tests et démarche qualité

Le code de chaque service est organisé en couches (contrôleur ou endpoint, service, dépôt, clients). Chaque service
possède des tests unitaires sur sa logique métier et au moins un test d'intégration de son style de service ; ils
utilisent une base H2 en mémoire et ne demandent pas Docker.

| Service | Tests | Contenu |
|---|---|---|
| restaurant-service | 22 | règles métier (Mockito) ; intégration MockMvc : codes HTTP, `Location`, format d'erreur |
| payment-service | 18 | règles (plafond, client bloqué, faults, idempotence) ; vrais messages SOAP, WSDL servi |
| order-service | 30 | logique des commandes et des transitions ; serveur gRPC en mémoire appelé avec une deadline ; résilience des deux clients (retry, circuit breaker, repli) |
| web-bff | 11 | traduction des codes gRPC, deadline, relais du flux en Server-Sent Events |

Les 81 tests passent. Pour les tests manuels, une collection Postman couvre le REST et le SOAP (36 requêtes,
66 assertions) et un script grpcurl (`scripts/grpc-scenarios.sh`) enchaîne les scénarios gRPC principaux, y compris
le flux `WatchOrder` et chaque code d'erreur.

Le travail a suivi un flux Git simple : une branche et une Pull Request par fonctionnalité, et des contrats figés et
fusionnés avant le code qui en dépend.

## 8. Console web et BFF (complément)

Pour faciliter la démonstration, une console web (React et TypeScript) permet de manipuler et de tester les trois
services depuis un navigateur : tableau de bord de santé et des circuit breakers, gestion du catalogue, création
et suivi en direct des commandes, envoi de messages SOAP, et 38 scénarios de bout en bout exécutables en un clic.

Un navigateur ne peut pas appeler un service gRPC directement : gRPC repose sur HTTP/2 avec des *trailers*, que le
JavaScript d'un navigateur ne peut pas lire. Plutôt que de modifier l'Order Service, nous avons appliqué le patron
**Backend For Frontend** vu en cours (chapitre 7) : un petit service Spring Boot, `web-bff`, propre à ce client. Il
expose les opérations de commande en HTTP/JSON, appelle l'Order Service avec un vrai client gRPC, traduit les codes
gRPC en codes HTTP (`NOT_FOUND` en 404, `FAILED_PRECONDITION` en 409, `UNAVAILABLE` en 503…) et relaie le flux
`WatchOrder` au navigateur en Server-Sent Events. Les services principaux ne dépendent pas de la console.

## 9. Difficultés rencontrées

**Des versions imposées mais plus soutenues.** Spring Boot 3.3 n'est plus proposé par Spring Initializr : les
`pom.xml` ont été écrits à la main, et il a fallu choisir des bibliothèques compatibles, comme springdoc-openapi 2.6
(les versions suivantes visent Spring Boot 3.4) ou un plugin JAXB compatible Jakarta.

**L'environnement local.** Maven utilisait Java 21 alors que `java -version` affichait Java 17, car `JAVA_HOME`
pointait vers un autre JDK. Des téléchargements HTTPS échouaient par intermittence, pour les dépendances Maven comme
pour les images Docker. Le port 5432 était déjà occupé par le PostgreSQL d'un autre projet, et le port 8080 par
Oracle. Les deux cas se sont réglés sans toucher au code, en changeant une variable
d'environnement (`DB_URL`, `GATEWAY_PORT`), ce qui illustre concrètement l'intérêt d'une configuration externalisée.

**Une seule commande, sans secret dans le dépôt.** Notre premier `docker-compose.yml` exigeait de copier
`.env.example` en `.env` avant le lancement, ce qui ne respectait pas l'exigence d'un démarrage en une seule
commande. Nous avons choisi des valeurs par défaut de développement dans Compose, qui ne protègent que des bases
locales jetables, tout en gardant le fichier `.env` pour les vrais mots de passe.

**Ne jamais débiter deux fois.** Réessayer un paiement après un timeout est dangereux : la première tentative a
peut-être abouti. Il a fallu concevoir ensemble l'idempotence du Payment Service par `orderId` et l'enregistrement
de la commande avant le paiement, pour disposer de cet identifiant.

**Des commandes bloquées en attente.** Le repli gardait la commande `PENDING` quand le paiement était
indisponible, mais rien ne la reprenait ensuite. La tâche planifiée décrite en section 6.3 a corrigé ce problème.

**Comprendre l'interaction retry et circuit breaker.** Un test supposait qu'un deuxième appel en échec ferait trois
nouvelles tentatives. En réalité, le circuit s'ouvre au quatrième échec, au milieu des tentatives : les suivantes
sont refusées immédiatement. Il a fallu comprendre l'ordre des deux mécanismes (le retry englobe le circuit breaker)
pour écrire des tests justes, et traduire ce refus en `UNAVAILABLE`.

**Des cas d'erreur subtils.** Depuis Spring 6.1, une URL inconnue lève une exception qu'un gestionnaire générique
aurait transformée en 500 ; une catégorie de plat inconnue est rejetée par Jackson et non par Bean Validation. Les
deux cas sont traités pour renvoyer respectivement 404 et 400.

**Le travail à deux en parallèle.** Il a fallu figer les contrats (URIs, JSON, XSD, `.proto`, noms des variables
d'environnement) et des identifiants de plats stables avant de coder, et respecter un ordre de fusion : le contrat
d'abord, le code ensuite.

## 10. Limites et pistes d'amélioration

**Sécurité.** Aucun service n'est authentifié ni chiffré. En production, il faudrait HTTPS et gRPC sur TLS, une
authentification centralisée à la gateway (OAuth2 ou JWT) et WS-Security pour signer les messages de paiement. Les
mots de passe devraient venir d'un gestionnaire de secrets.

**Passage à l'échelle de WatchOrder.** Les abonnements au flux sont gardés en mémoire dans l'instance qui les reçoit.
Avec plusieurs instances de l'Order Service, un changement traité par l'une ne serait pas vu par les clients
connectés à une autre. Un courtier de messages (Kafka ou RabbitMQ) diffusant les événements de commande lèverait
cette limite. De même, la tâche de reprise des paiements tournerait sur chaque instance ; l'idempotence évite un
double débit, mais un verrou partagé éviterait le travail en double.

**Cohérence entre services.** Il n'y a pas de transaction distribuée : la cohérence entre la commande et le paiement
est obtenue à terme, grâce à l'état `PENDING`, à la reprise automatique et à l'idempotence. Une commande payée puis
annulée n'est pas remboursée, car le prestataire simulé ne propose pas d'opération de remboursement ; un patron Saga
avec compensation serait la suite logique. Par ailleurs, la deadline du client n'est pas propagée aux appels REST et
SOAP, qui gardent leurs propres timeouts.

**API et données.** Les listes REST ne sont pas paginées, deux modifications simultanées d'un même plat s'écrasent
(un champ `@Version` le détecterait) et le schéma des bases est créé par Hibernate ; des migrations versionnées
(Flyway) seraient nécessaires en production.

**Tests et exploitation.** Les tests d'intégration tournent sur H2 et non sur PostgreSQL : Testcontainers
permettrait de tester contre la vraie base, et des tests de contrat (Pact) détecteraient toute rupture des URIs, du
JSON ou de l'XSD. Une intégration continue (GitHub Actions), des logs structurés et un traçage distribué
(OpenTelemetry) suivraient une commande à travers tous les services. Enfin, Spring Boot 3.3 n'étant plus soutenu,
une migration vers une version maintenue serait nécessaire avant une mise en production.

## 11. Conclusion

Smart Restaurant répond au problème posé par un découpage en trois services autonomes, chacun exposé avec le style
adapté à son rôle : REST pour un catalogue consulté par des clients web, gRPC pour des commandes internes suivies en
temps réel, SOAP pour l'interopérabilité avec un prestataire de paiement. Les contrats, écrits avant le code, ont
permis aux deux membres du binôme de travailler en parallèle. L'Order Service orchestre deux appels réels, REST et
SOAP, protégés par des timeouts, des retries, des circuit breakers et un repli, ce qui permet au système de rester
utilisable quand un service tombe et de se rétablir seul à son retour.

Ce projet nous a surtout appris que le choix d'un protocole découle de l'usage, et que la fiabilité d'un système
distribué se construit à plusieurs niveaux : contrats stricts, idempotence, timeouts et gestion explicite des
pannes. Les pistes présentées, en particulier la messagerie asynchrone et la sécurité, constitueraient les
prochaines étapes vers un déploiement réel.
