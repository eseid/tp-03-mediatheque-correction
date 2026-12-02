# TP 3 - Notes

## MED-301 - Démarrer l'API et l'appeler

- L'API démarre avec `java -jar target/mediatheque-api.jar` et annonce son port et le
  nombre de documents (100 132). Hurl se lance depuis un second terminal.
- `tests-api/health.hurl` vérifie le code `200`, le `Content-Type` JSON et `status: UP`.
- Déjà visible dans la réponse : `Server: Mediatheque-API/1.4.0`, `X-Powered-By: Java/...`
  et `Access-Control-Allow-Origin: *`. À revoir au scan de sécurité (MED-305).

## MED-302 - Tester l'API à partir du contrat

- `documents.hurl`, `emprunts.hurl`, `reservations.hurl` : chaque endpoint, son cas
  nominal et chaque erreur du contrat (`400`, `404`, `409`) avec le corps `{"erreur"}`.
  Deux enchaînements : le code trouvé par la recherche, la date de réservation.
- **Écart 1** : une réservation refusée répondait `200` au lieu de `409`. Le portail ne
  lit que le code : l'usager voyait « réservation enregistrée ». Corrigé dans `ServeurApi`.
- **Écart 2** : un corps `null` provoquait un `500` (NullPointerException) au lieu de `400`.
  Corrigé dans `ServeurApi.lireDemande`.
- Pièges rencontrés : `isIsoDate` attend une heure, le contrat donne une date seule (le
  test avait tort) ; les données restent en mémoire, il faut redémarrer l'API entre deux
  lancements ; chaque fichier a ses propres données car Hurl les lance en parallèle.

## MED-303 - Les tests API dans la CI

- Job `tests-api` (après `tests-unitaires`, sur `ubuntu-24.04`) : installe Hurl 8.1.0,
  construit le jar, démarre l'API en arrière-plan (`&`), attend `/health` 60 s au plus,
  puis lance Hurl. Rapports JUnit et HTML publiés même en cas d'échec ; logs de l'API
  affichés si le job échoue.
- Empreinte SHA-256 de Hurl écrite dans le workflow, pas téléchargée avec l'archive.
- Pourquoi une version précise : la CI doit donner le même résultat aujourd'hui et dans
  six mois. Avec « la dernière », un changement de Hurl peut rendre la CI rouge sans
  qu'on ait touché au code. `ubuntu-latest` en est l'exemple : passé en 26.04, il ne
  fait plus tourner Hurl 8.1.0.
