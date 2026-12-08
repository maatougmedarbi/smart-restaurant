## Pourquoi REST pour les restaurants et SOAP pour les paiements

### REST pour le catalogue des restaurants

Les restaurants et les plats sont des **ressources** que l'on crée, lit, modifie et supprime : c'est exactement le modèle
de REST, où les URIs désignent les ressources et les verbes HTTP les actions. Ce choix apporte :

- **la légèreté** : du JSON simple, lisible et facile à consommer par l'Order Service, Postman ou un futur front web ou
  mobile ;
- **l'usage natif de HTTP** : codes de statut, en-tête `Location`, et possibilité de mettre en cache les lectures
  (le menu change peu) ;
- **un contrat documenté** sans outillage lourd, grâce à OpenAPI et Swagger UI ;
- **la souplesse** : ajouter un champ optionnel au JSON ne casse pas les clients existants.

Ces lectures sont aussi très fréquentes : chaque commande vérifie ses plats. Un protocole léger est donc préférable.

### SOAP pour le paiement

Dans un vrai projet, le choix de SOAP pour le paiement s'impose rarement par goût : il s'impose parce que **le prestataire
l'expose ainsi**. Beaucoup de banques, de systèmes de paiement et d'applications d'entreprise historiques (*legacy*)
proposent des services SOAP, et l'application doit s'y adapter. Notre Payment Service joue le rôle de ce partenaire
externe.

SOAP présente aussi de vrais avantages pour des échanges financiers :

- **un contrat strict et typé** (XSD) : le montant est un `xs:decimal`, la méthode et le statut sont des énumérations
  fermées ; tout message non conforme est rejeté automatiquement ;
- **un WSDL** qui décrit entièrement le service et permet de générer le code client dans de nombreux langages ;
- **des erreurs standardisées** (SOAP Faults avec un code Client ou Server) ;
- **des standards de sécurité et de fiabilité** (WS-Security pour signer et chiffrer les messages, par exemple), attendus
  dans les environnements bancaires.

En contrepartie, SOAP est plus verbeux (enveloppe XML), plus lourd à mettre en place et moins pratique à tester à la main
que REST. C'est un compromis acceptable pour un service appelé une fois par commande, où la rigueur du contrat compte plus
que la légèreté.

### Ce que montre l'association des deux

Le projet illustre l'intérêt d'une architecture orientée services : chaque service utilise le protocole adapté à son
rôle, et l'Order Service les orchestre. Les contrats (OpenAPI pour REST, XSD/WSDL pour SOAP) sont la frontière entre les
deux moitiés du projet : tant qu'ils sont respectés, chaque service peut évoluer indépendamment.
