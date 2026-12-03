# TP 3 - Notes

Exemple de `NOTES.md` attendu : quelques lignes par ticket.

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

## MED-304 - « Ça rame le samedi »

Mesures sur un PC Windows (JMeter, 50 recherches de `germinal` par usager) :

| | 1 usager | 20 usagers |
|---|---|---|
| Avant | P95 48 ms, 31 req/s | **P95 612 ms**, 36 req/s |
| Après | P95 9 ms, 216 req/s | **P95 7 ms**, 490 req/s |

- Le test Hurl `duration < 300` passait avant la correction (32 à 43 ms) : une requête
  seule n'attend personne. Le débit qui ne monte pas avec 20 usagers montre la file d'attente.
- Causes : `synchronized` sur la recherche (une à la fois) et le titre sans accents
  recalculé pour les 100 000 documents à chaque requête.
- Correction : titre normalisé calculé à l'ajout, verrou lecture/écriture à la place de
  `synchronized`. Le test `les_recherches_pendant_un_import_ne_levent_pas_d_exception`
  prouve que la `ConcurrentModificationException` du commit 4363b37 ne revient pas. Il a
  montré que **`parCode()` la levait encore** : Yanis ne l'avait pas protégé.
- Job `performance` : échoue si le P95 dépasse 300 ms ou si une requête est en erreur.
  Sur un runner partagé, la mesure est bruitée : elle détecte une régression grossière,
  pas une variation fine. Mesuré sur le runner (run #33, après correction) : **P95 49 ms,
  253 req/s**, contre 7 ms et 490 req/s sur le PC. Même code, sept fois plus lent : on
  compare un runner à lui-même, jamais à la production.
- Installer JMeter depuis `archive.apache.org` a pris 16 minutes sur le runner : le job
  utilise `dlcdn.apache.org` (secours : l'archive) et met JMeter en cache.

## MED-305 - Le scan de sécurité de la mairie

Premier scan (non bloquant) : 9 alertes `WARN-NEW`, aucune `FAIL`.

| Règle | Alerte | Décision |
|---|---|---|
| 10036 | Version dans `Server` | Corrigée : en-tête supprimé (le support a `/health`) |
| 10037 | `X-Powered-By: Java/...` | Corrigée : en-tête supprimé |
| 10021 | `X-Content-Type-Options` absent | Corrigée : `nosniff` partout |
| 10098 | CORS `*` | Corrigée : origine du portail seulement (docs/API.md), `Vary: Origin` |
| 10020, 10038 | Anti-cadre, CSP absents sur `/` | Corrigées : `default-src 'none'; frame-ancestors 'none'`, `X-Frame-Options: DENY` |
| 10063 | Permissions Policy absente sur `/` | Corrigée : caméra, micro, position, paiement interdits |
| 90004 | COEP absent sur `/` | Corrigée : COEP, COOP, CORP (la page n'a aucune ressource externe) |
| 10049 | Contenu stockable en cache | Corrigée par `Cache-Control: no-store` ; ZAP signale alors le contenu *non* stockable sous le même numéro : **ignorée** dans `.zap/rules.tsv`, avec la justification |

Scan bloquant après ces corrections : **une nouvelle alerte**, que le premier scan ne
pouvait pas voir puisqu'il n'y avait pas de CSP.

| Règle | Alerte | Décision |
|---|---|---|
| 10055 | CSP : directive sans repli non définie | Corrigée : `form-action 'none'; base-uri 'none'` ajoutés. Ces directives, comme `frame-ancestors`, ne se replient pas sur `default-src` : absentes, elles autorisent tout |

- `tests-api/securite.hurl` vérifie ces en-têtes à chaque push, avant même le scan.
- Le scan est ensuite bloquant (`fail_action: true`). Une correction peut faire apparaître
  une nouvelle alerte : on relance le scan jusqu'à `WARN-NEW: 0`.
- Le scan est vert : l'API n'est pas sûre pour autant. La baseline est passive, elle lit des
  en-têtes. La vraie faille : **aucune authentification**, n'importe qui emprunte ou réserve
  au nom de n'importe quel adhérent avec un simple `curl`. Aucun scanner ne le voit.
