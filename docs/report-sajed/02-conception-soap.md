## Conception SOAP : le Payment Service

Le Payment Service simule un prestataire de paiement externe, du type de ceux qu'exposent encore de nombreuses banques et
plateformes de paiement. Il offre un web service SOAP sur `POST /ws` (port 8083), avec deux opérations :
**ProcessPayment** (payer une commande) et **VerifyPayment** (relire une transaction).

### Contract-first : de l'XSD au WSDL

Le service a été construit *contract-first* : le contrat a été écrit avant le code, et c'est le code qui en découle.

1. **L'XSD** (`contracts/soap/payment.xsd`) décrit les quatre messages (`ProcessPaymentRequest`,
   `ProcessPaymentResponse`, `VerifyPaymentRequest`, `VerifyPaymentResponse`) et deux énumérations (`PaymentMethod` :
   CARD, CASH, WALLET ; `PaymentStatus` : APPROVED, REJECTED). Il a été commité **avant** toute ligne de Java, ce que
   l'historique Git permet de vérifier.
2. **Les classes Java sont générées** à chaque build à partir de l'XSD, par le plugin Maven `jaxb-maven-plugin` 4
   (compatible Jakarta). Elles ne sont jamais écrites ni modifiées à la main : le code ne peut donc pas s'écarter du
   contrat.
3. **Le WSDL est généré** au démarrage à partir du même XSD (`DefaultWsdl11Definition`) et servi sur
   `/ws/payment.wsdl`. Chaque paire `XxxRequest` / `XxxResponse` devient une opération du port `PaymentPort`. Une copie
   est versionnée dans `contracts/soap/payment.wsdl`.

L'XSD décrit **les données** (la forme des messages) ; le WSDL décrit **le service** (opérations, messages échangés,
adresse). Écrire le contrat d'abord a permis aux deux membres du binôme de travailler en parallèle : l'Order Service
pouvait coder son client SOAP pendant que le service était encore en construction.

Côté code, un `@Endpoint` joue le rôle d'un contrôleur REST : chaque méthode est choisie, grâce à `@PayloadRoot`, selon
l'élément racine du corps SOAP. Un `PayloadValidatingInterceptor` valide chaque requête et chaque réponse contre l'XSD :
un message mal formé (élément manquant, méthode de paiement inconnue) est rejeté avant même d'atteindre la logique métier.

### Règles métier : réponse REJECTED ou SOAP Fault

Il faut distinguer deux situations très différentes.

- **Un refus de paiement est une réponse normale.** Si le montant dépasse le plafond (`PAYMENT_MAX_AMOUNT`, 500 TND par
  défaut) ou si le client est `BLOCKED`, le service répond normalement avec `status = REJECTED` et un message explicatif.
  La requête était correcte ; c'est la décision du prestataire qui est négative.
- **Un SOAP Fault signale une requête invalide.** Le client a envoyé quelque chose qui ne peut pas être traité. Le fault a
  le code `Client` (l'erreur vient de l'appelant) et un `faultstring` qui commence toujours par un code, suivi de deux
  points, que l'Order Service peut analyser :

| Code | Cas |
|---|---|
| `INVALID_AMOUNT` | montant inférieur ou égal à 0 |
| `INVALID_REQUEST` | client vide, devise qui n'a pas 3 lettres, ou message non conforme à l'XSD |
| `TRANSACTION_NOT_FOUND` | VerifyPayment avec un identifiant inconnu |

Exemple : `<faultcode>SOAP-ENV:Client</faultcode>` et
`<faultstring xml:lang="en">INVALID_AMOUNT: amount must be greater than 0</faultstring>`, renvoyés avec le code HTTP 500
comme l'impose SOAP 1.1. Les exceptions métier portent l'annotation `@SoapFault` : Spring WS les convertit
automatiquement en faults.

### Idempotence : ne jamais débiter deux fois

Chaque transaction acceptée ou refusée est enregistrée dans la base du service, et la colonne `orderId` est **unique**.
Si ProcessPayment reçoit une commande déjà traitée, il renvoie la transaction existante (même `transactionId`) au lieu
d'en créer une nouvelle.

C'est indispensable avec un Order Service résilient : en cas de lenteur, il abandonne l'appel au bout d'un délai
(*timeout*) puis réessaie (*retry*). Sans idempotence, le premier appel, qui a peut-être abouti, et le second produiraient
deux débits pour une seule commande. Si deux tentatives arrivent exactement en même temps, la contrainte d'unicité de la
base rejette la seconde insertion, et le service renvoie la transaction déjà enregistrée.

Enfin, la variable `PAYMENT_SIMULATED_DELAY_MS` fait « dormir » ProcessPayment, ce qui permet de démontrer en direct le
timeout et le retry de l'Order Service.

### Tests

Le service compte **18 tests** : des tests unitaires des règles (approbation, plafond, client bloqué, faults,
idempotence) et des tests d'intégration qui envoient de vrais messages SOAP avec `MockWebServiceClient`. Deux d'entre eux
passent par le vrai serveur HTTP, pour vérifier que le WSDL est bien servi et qu'un fault arrive avec le code HTTP 500.
