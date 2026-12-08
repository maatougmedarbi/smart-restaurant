## Limites et améliorations possibles

**Sécurité.** Les services n'ont ni authentification ni chiffrement : n'importe quel client du réseau peut créer un
restaurant ou déclencher un paiement. En production, il faudrait au minimum HTTPS, une authentification centralisée à
l'API Gateway (OAuth2 / JWT), et WS-Security sur le service de paiement pour signer les messages. Les mots de passe de
base de données, passés par variables d'environnement, devraient venir d'un gestionnaire de secrets.

**Évolution du schéma de base.** Les tables sont créées par Hibernate (`ddl-auto: update`). C'est pratique en
développement, mais risqué en production : il faudrait des migrations versionnées (Flyway ou Liquibase).

**Fonctionnalités de l'API REST.** Les listes ne sont pas paginées, ce qui deviendrait un problème avec des milliers de
plats. Il n'y a pas de contrôle de concurrence : deux modifications simultanées d'un même plat s'écrasent (un champ
`@Version` permettrait de le détecter). La lecture d'un plat, appelée à chaque commande, pourrait être mise en cache.

**Limites du paiement simulé.** Le service ne remplace pas un vrai prestataire : pas d'opérations d'annulation ou de
remboursement, et une seule devise réellement utilisée (TND). L'idempotence repose uniquement sur `orderId` : si la même
commande revient avec un montant différent, le service renvoie l'ancienne transaction sans signaler l'incohérence. Une
amélioration serait de renvoyer un fault dédié, ou d'utiliser une clé d'idempotence fournie par l'appelant.

**Tests.** Les tests d'intégration tournent sur H2 et non sur PostgreSQL ; Testcontainers permettrait de tester contre
la vraie base. Il manque aussi des tests de contrat entre l'Order Service et nos services (Pact ou Spring Cloud Contract),
qui détecteraient automatiquement toute rupture des URIs, du JSON ou de l'XSD.

**Observabilité.** Les logs sont en texte simple. Des logs structurés (JSON), des métriques (Prometheus) et des traces
distribuées (OpenTelemetry) permettraient de suivre une commande à travers la gateway, l'Order Service, le Restaurant
Service et le Payment Service.

**Exploitation.** Le build Docker télécharge à chaque fois toutes les dépendances Maven ; un cache de build (BuildKit)
l'accélérerait. Enfin, Spring Boot 3.3 n'étant plus soutenu, une migration vers une version maintenue (3.5 ou plus) serait
nécessaire avant toute mise en production.
