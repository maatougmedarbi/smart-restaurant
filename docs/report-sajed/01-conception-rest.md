## Conception REST : le Restaurant Service

Le Restaurant Service gère les restaurants, leurs menus et leurs plats. Il expose une API REST/JSON versionnée sous
`/api/v1`, sur le port 8081. C'est aussi lui que l'Order Service interroge, avant chaque commande, pour savoir si un plat
existe, s'il est disponible et quel est son prix.

### Ressources et URIs

L'API manipule deux ressources : les **restaurants** et les **plats** (*dishes*). Les URIs sont des noms au pluriel ;
l'action est portée par le verbe HTTP, jamais par l'URI (pas de `/getDish` ni de `/createRestaurant`).

| Verbe | URI | Rôle |
|---|---|---|
| GET / POST | `/api/v1/restaurants` | Lister (filtre `?cuisineType=`) / créer |
| GET / PUT / DELETE | `/api/v1/restaurants/{id}` | Lire / remplacer / supprimer (avec ses plats) |
| GET / POST | `/api/v1/restaurants/{restaurantId}/dishes` | Menu d'un restaurant (filtre `?available=`) / ajouter un plat |
| GET / PUT / DELETE | `/api/v1/dishes/{id}` | Lire / remplacer / supprimer un plat |
| PATCH | `/api/v1/dishes/{id}/availability` | Modifier uniquement la disponibilité |

Un plat appartient toujours à un restaurant : on le crée et on le liste donc **sous** son restaurant. Une fois créé, il
possède une URI canonique courte, `/api/v1/dishes/{id}`. C'est cette URI que l'Order Service utilise, car il ne connaît
que l'identifiant du plat commandé. `PUT` remplace la ressource entière ; `PATCH` ne modifie qu'une partie (ici la
disponibilité), ce qui évite de renvoyer tout le plat pour changer un seul champ.

### Codes de statut

Chaque réponse utilise le code HTTP qui décrit réellement le résultat, au lieu de toujours renvoyer 200 :

- **200 OK** pour une lecture ou une mise à jour réussie ;
- **201 Created** pour une création, avec un en-tête `Location` qui donne l'URI de la nouvelle ressource ;
- **204 No Content** pour une suppression (il n'y a rien à renvoyer) ;
- **400 Bad Request** pour une requête invalide (validation, JSON mal formé, identifiant non numérique) ;
- **404 Not Found** pour un restaurant ou un plat inexistant, et aussi pour une URL inconnue ;
- **500** uniquement pour une erreur inattendue, avec un message générique : la trace de l'exception va dans les logs,
  jamais au client.

Ainsi, un client (l'Order Service, Postman, un futur front) peut réagir au code sans analyser le texte de la réponse.

### Validation et format d'erreur unique

Les corps de requête sont des **DTO** (des `record` Java) annotés avec Bean Validation : nom du restaurant obligatoire
(2 à 100 caractères), adresse obligatoire, nom du plat obligatoire, prix supérieur ou égal à 0,01, catégorie parmi
`STARTER`, `MAIN`, `DESSERT`, `DRINK`. Le contrôleur déclenche la validation avec `@Valid`.

Toutes les erreurs passent par **un seul** `@RestControllerAdvice`, qui les traduit dans un format JSON identique :

```json
{ "timestamp": "2026-12-07T13:52:24Z", "status": 400, "error": "Bad Request",
  "message": "Validation failed", "path": "/api/v1/restaurants/1/dishes",
  "fieldErrors": [ { "field": "price", "message": "must be greater than or equal to 0.01" } ] }
```

Les contrôleurs et les services se contentent de lever des exceptions (par exemple `ResourceNotFoundException`) ; ils ne
construisent jamais eux-mêmes une réponse d'erreur. Une catégorie inconnue comme `PASTA` n'est pas détectée par Bean
Validation mais par Jackson, au moment de lire le JSON : un gestionnaire dédié la transforme aussi en 400 avec le champ
fautif dans `fieldErrors`, au lieu d'une erreur 500.

### DTO plutôt qu'entités

Les entités JPA (`Restaurant`, `Dish`) ne sortent jamais de la couche service. L'API renvoie des DTO, ce qui :

- découple le contrat JSON du schéma de la base : on peut renommer une colonne sans casser l'Order Service ;
- évite d'exposer des champs internes ou des relations (la liste des plats d'un restaurant, par exemple) ;
- évite le chargement paresseux (*lazy loading*) pendant la sérialisation JSON (`open-in-view` est désactivé).

Le prix est un `BigDecimal` en base comme en JSON (`12.50`), car un `double` produit des erreurs d'arrondi inacceptables
pour de l'argent.

### Documentation OpenAPI et versioning

La documentation est générée depuis le code par springdoc : Swagger UI sur `/swagger-ui.html` et le document OpenAPI sur
`/v3/api-docs`. Une copie YAML est versionnée dans `contracts/openapi/restaurant-v1.yaml` : c'est le contrat partagé avec
l'Order Service.

Le numéro de version est placé dans l'URI (`/api/v1`). C'est la solution la plus visible et la plus simple à router dans
l'API Gateway : une future version incompatible pourrait être servie sous `/api/v2` pendant que les clients existants
continuent d'utiliser `/api/v1`.

### Aspects cloud-native et tests

Toute la configuration vient de variables d'environnement (`SERVER_PORT`, `DB_URL`, `DB_USER`, `DB_PASSWORD`) ; sans
identifiants de base, le service refuse de démarrer (*fail fast*). Les logs vont sur la sortie standard, et
`/actuator/health` sert de sonde de santé à Docker Compose. Les données de départ (3 restaurants, plats 1 à 12) sont
insérées au démarrage si la base est vide, avec des identifiants stables dont dépendent l'Order Service et la démo.

Le service compte **22 tests** : des tests unitaires des règles métier (Mockito, sans base de données) et un test
d'intégration MockMvc qui démarre toute l'application sur une base H2 en mémoire et vérifie les codes, l'en-tête
`Location` et le format d'erreur.
