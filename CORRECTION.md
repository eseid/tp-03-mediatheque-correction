# Correction du TP 3

Ce document explique **pourquoi** chaque correction a été faite. Le code, lui, est sur
`main`. Pour voir ce qui a changé ticket par ticket, lancez
`git log --oneline --first-parent main`, puis `git show <commit>` sur la ligne du
ticket.

Une idée revient à chaque ticket : ce qui fait foi, c'est le contrat, `docs/API.md`.
Pas ce que l'API répond aujourd'hui.

## MED-301 - Démarrer l'API et l'appeler

```
./mvnw package -DskipTests
java -jar target/mediatheque-api.jar
```

L'API annonce son port et le nombre de documents (100 132). Hurl se lance depuis un
**second terminal**, puisque le premier est occupé par l'API :

```
hurl --test --variable base=http://localhost:8080 tests-api/
```

`tests-api/health.hurl` vérifie le code `200`, que le `Content-Type` contient
`application/json`, et que `status` vaut `UP`.

**Ce qu'il fallait remarquer.** Les en-têtes de la réponse (`curl -si`, ou `curl.exe -si`
sous PowerShell : `curl` seul y est un autre outil) montraient déjà
`Server: Mediatheque-API/1.4.0`, `X-Powered-By: Java/...` et
`Access-Control-Allow-Origin: *`. On les retrouve en MED-305.

**Piège Windows.** L'archive zip de Hurl n'a pas de dossier racine : extraite telle
quelle, elle mélange ses fichiers avec ceux du dossier de destination.

## MED-302 - Tester l'API à partir du contrat

Trois fichiers, `documents.hurl`, `emprunts.hurl` et `reservations.hurl` : pour chaque
endpoint, le cas nominal et chaque erreur prévue par le contrat (`400`, `404`, `409`),
avec le corps `{"erreur": "..."}`. Deux enchaînements avec `[Captures]` : le code trouvé
par la recherche sert à demander le document, et la date d'une réservation se retrouve
dans la liste des réservations de l'adhérent.

**Les données.** Elles sont en mémoire, et `hurl --test` lance les fichiers **en
parallèle**. Chaque fichier a donc ses propres données : les emprunts utilisent
Mme Leroy et *Le Petit Prince*, les réservations M. Petit et *Les Misérables*. Et il
faut **redémarrer l'API** avant de relancer les tests : au deuxième lancement, le livre
est encore emprunté depuis le premier, et l'emprunt répond `409`.

**Le tri des échecs : qui a tort, le test ou l'API ?**

- **Le test avait tort.** `jsonpath "$.dateEmprunt" isIsoDate` échoue : pour Hurl, une
  date ISO a une heure. Le contrat donne une date seule (`2026-12-02`). On vérifie donc
  le format avec `matches /^\d{4}-\d{2}-\d{2}$/`. C'est typiquement une syntaxe plausible
  proposée par une IA : il faut lancer chaque test et relire chaque valeur attendue dans
  le contrat.
- **L'API avait tort, écart 1.** Une réservation refusée répondait `200`, avec un message
  d'erreur dans le corps. Le contrat dit `409`, et il précise que le portail ne lit que le
  code HTTP : avec `200`, l'usager voyait « réservation enregistrée » et se déplaçait pour
  rien. Corrigé dans `ServeurApi.reserver` : `409`, comme les emprunts le faisaient déjà.
  Si votre test attendait `200` parce que vous aviez recopié la réponse de l'API, il
  passait **et figeait le bug** : la leçon du TP 2, dans un autre contexte.
- **L'API avait tort, écart 2.** Un corps qui vaut `null` (un JSON valide, mais sans
  aucun champ) provoquait une `NullPointerException`, donc un `500`. Le contrat dit `400`
  pour un champ manquant. Corrigé dans `ServeurApi.lireDemande` :
  `if (corps == null || ...)`.

Après chaque modification du code : arrêter l'API, reconstruire le jar, relancer.

## MED-303 - Les tests API dans la CI

Le job `tests-api` refait ce que vous faisiez à la main :

1. `needs: tests-unitaires` : il ne démarre que si les tests unitaires sont verts ;
2. il installe **Hurl 8.1.0** et vérifie l'empreinte SHA-256 de l'archive ;
3. il construit le jar et démarre l'API **en arrière-plan** (`&` à la fin de la
   commande ; sans lui, le step attend l'API pour toujours) ;
4. il attend que `/health` réponde : 30 essais espacés de 2 secondes, une minute au plus.
   Une API Java met quelques secondes à démarrer, et un test lancé trop tôt échoue sans
   raison ;
5. il lance Hurl avec `--report-junit` et `--report-html` ;
6. les rapports sont publiés même si les tests échouent (`if: ${{ !cancelled() }}`), et
   les logs de l'API sont affichés seulement en cas d'échec (`if: failure()`).

**L'empreinte est écrite dans le workflow.** Une empreinte téléchargée au même endroit
que l'archive ne protège de rien : qui remplace l'une remplace l'autre.

**`runs-on: ubuntu-24.04`, et pas `ubuntu-latest`.** `ubuntu-latest` est passé à Ubuntu
26.04, qui ne fournit plus `libxml2.so.2`, dont le binaire de Hurl 8.1.0 a besoin.

**Débrief : pourquoi une version précise de Hurl ?** Pour que la CI donne le même
résultat aujourd'hui et dans six mois. Avec « la dernière version », un changement de
l'outil peut rendre la CI rouge sans que personne ait touché au code. `ubuntu-latest`
vient de le montrer.

## MED-304 - « Ça rame le samedi »

**Hurl ne voit rien.** `tests-api/performance.hurl` vérifie `duration < 300` sur une
recherche de « germinal » : il passe, entre 30 et 40 ms. Une requête seule n'attend
personne.

**JMeter, si.** Le test de charge `perf/recherche.jmx` (50 recherches par usager), sur un
PC Windows :

```
jmeter -n -t perf/recherche.jmx -Jutilisateurs=20 -l resultats.jtl -e -o rapport-jmeter
```

| | 1 usager | 20 usagers |
|---|---|---|
| Avant | P95 48 ms, 31 req/s | **P95 612 ms**, 36 req/s |
| Après | P95 9 ms, 216 req/s | **P95 7 ms**, 490 req/s |

Le P95 est la durée sous laquelle répondent 95 % des requêtes. Le chiffre qui trahit le
problème est le **débit** : 20 fois plus d'usagers, et presque le même nombre de requêtes
par seconde. Les requêtes font la queue. Avant chaque lancement, supprimez `resultats.jtl`
et `rapport-jmeter` : JMeter ajoute les nouveaux résultats à la suite des anciens dans le
`.jtl`, et refuse d'écrire le rapport dans un dossier qui n'est pas vide.

**Les deux causes, qui se multiplient.**
- À chaque recherche, l'API retire les accents des 100 000 titres avant de les comparer.
  Le même calcul, refait à chaque requête.
- Yanis a mis `synchronized` sur la recherche (commit `4363b37`) pour corriger une
  `ConcurrentModificationException` pendant l'import nocturne. L'exception a disparu, mais
  les recherches passent une par une.

**La correction**, dans `Catalogue` :
- le titre sans accents est calculé **une seule fois**, à l'ajout du document ;
- un **verrou lecture/écriture** (`ReentrantReadWriteLock`) remplace `synchronized` : les
  recherches tournent en parallèle, seul l'ajout est exclusif ;
- `parCode` utilise une `Map` indexée par code, au lieu de parcourir la liste.

Il ne fallait surtout pas retirer `synchronized` sans rien mettre à la place : l'exception
revenait. Le test `les_recherches_pendant_un_import_ne_levent_pas_d_exception` le prouve :
un thread importe 5 000 documents pendant que trois autres cherchent. **Ce test échouait
déjà sur le code de départ** : `parCode`, qui sert à chaque emprunt et à chaque
réservation, n'était pas protégé du tout. La correction de Yanis était incomplète, et sans
un test qui reproduit le bug, personne ne pouvait le savoir.

**Un test de concurrence a besoin d'un délai large.** La première version importait 20 000
documents avec 5 secondes de délai. Elle passait en une seconde sur un PC, mais a échoué sur
le runner Windows de GitHub (`TimeoutException`) : chaque ajout attend la fin d'une
recherche, sur une liste de plus en plus longue. Avec 5 000 documents et 30 secondes de
délai, le test reproduit toujours l'exception sur le code de départ, et il ne mesure plus la
vitesse de la machine. Le délai sert seulement à détecter un verrou jamais relâché.

**Dans la CI.** Le job `performance` lance JMeter avec 20 usagers, lit le P95 dans
`rapport-jmeter/statistics.json` (`.Total.pct2ResTime`) et échoue au-dessus de 300 ms, ou
si une requête est en erreur. Le P95, le débit et le taux d'erreur s'affichent dans le
résumé du run. Le rapport est publié même en cas d'échec.

**Débrief : que vaut une mesure sur un runner GitHub ?** Sur le runner, après
correction : **P95 49 ms, 253 req/s**, contre 7 ms et 490 req/s sur le PC. Même code,
sept fois plus lent : la machine est partagée, la mesure est bruitée. Elle détecte une
régression grossière (600 ms au lieu de 7), pas une variation de quelques pour cent. On
compare un runner à lui-même, jamais à la production.

**Piège.** Télécharger JMeter depuis `archive.apache.org` a pris 16 minutes sur le
runner. Le job télécharge depuis `dlcdn.apache.org` (quelques secondes), garde
`archive.apache.org` en secours, et met JMeter en cache.

## MED-305 - Le scan de sécurité de la mairie

Le scan **baseline** d'OWASP ZAP est passif : ZAP parcourt l'API et lit les réponses, il
n'envoie aucune attaque. On le lance d'abord **non bloquant**, pour relever les alertes
réelles avant de les traiter. Premier scan : 9 alertes `WARN-NEW`, aucune `FAIL`.

| Règle | Alerte | Décision |
|---|---|---|
| 10036 | Version de l'API dans `Server` | Corrigée : en-tête supprimé. Le support a `/health` et les logs |
| 10037 | `X-Powered-By: Java/...` | Corrigée : en-tête supprimé |
| 10021 | `X-Content-Type-Options` absent | Corrigée : `nosniff` sur toutes les réponses |
| 10098 | CORS `*` | Corrigée : seule l'origine du portail (docs/API.md), avec `Vary: Origin` |
| 10020, 10038 | Pas d'anti-cadre ni de CSP sur `/` | Corrigées : une CSP (`default-src 'none'`, complétée plus bas) et `X-Frame-Options: DENY` |
| 10063 | Pas de `Permissions-Policy` sur `/` | Corrigée : caméra, micro, position et paiement interdits |
| 90004 | Pas de COEP sur `/` | Corrigée : COEP, COOP et CORP |
| 10049 | Contenu stockable en cache | Voir ci-dessous : **ignorée**, avec justification |

Les en-têtes de la page d'accueil peuvent tout interdire, car elle n'a ni script ni
ressource externe.

**L'alerte ignorée.** On a ajouté `Cache-Control: no-store`, car la disponibilité d'un
document change à chaque emprunt. ZAP signale alors, **sous le même numéro 10049**, un
contenu qui ne peut pas être mis en cache. C'est voulu : on l'ignore dans
`.zap/rules.tsv`, avec la raison écrite. Ce fichier veut de vraies **tabulations** entre
ses trois colonnes, pas des espaces.

**Une dixième alerte, au scan suivant.** Relancé après ces corrections, le scan relève
**10055** (« CSP: Failure to Define Directive with No Fallback »), absente du premier scan
puisqu'il n'y avait pas encore de CSP. Trois directives ne se replient pas sur
`default-src` : `frame-ancestors`, `form-action` et `base-uri`. Absentes, elles autorisent
tout. La CSP devient
`default-src 'none'; frame-ancestors 'none'; form-action 'none'; base-uri 'none'`. Une
correction peut faire apparaître une nouvelle alerte : on relance le scan jusqu'à
`WARN-NEW: 0`.

**Les en-têtes testés à chaque push.** `tests-api/securite.hurl` vérifie ces en-têtes en
quelques millisecondes, bien avant le scan : on voit tout de suite si quelqu'un en retire
un, sur l'API comme sur les réponses d'erreur.

**Le scan bloquant.** Dans le job `securite-api` : `fail_action: true` (le job échoue si
une alerte non ignorée apparaît), `allow_issue_writing: false` (sinon l'action ouvre une
issue à chaque scan), et l'action est épinglée par SHA de commit, comme Trivy au TP 1.
Docker est nécessaire pour faire tourner ZAP : le scan ne tourne que dans la CI.

**Débrief : le scan est vert, l'API est-elle sûre ?** Non. La baseline lit des en-têtes.
La vraie faille de cette API, aucun scanner ne la voit : il n'y a **aucune
authentification**. N'importe qui peut emprunter ou réserver au nom de n'importe quel
adhérent, avec un simple `curl`. C'est une règle métier absente, pas un en-tête manquant.

## Pour aller plus loin - un bug que personne n'a cherché

En préparant la correction, `reservations.hurl` a échoué **une fois** avec un `500`, puis
est repassé tout seul. On aurait pu relancer jusqu'au vert. La cause : les dépôts en
mémoire (`EmpruntRepositoryEnMemoire`, `ReservationRepositoryEnMemoire`) sont de simples
`ArrayList`, alors que le serveur traite les requêtes sur 32 threads. Un emprunt enregistré
pendant qu'une autre requête lit la liste : `ConcurrentModificationException`, donc `500`.
Ce bug n'est pas corrigé dans ce dépôt.

- C'est **le même bug que le catalogue** de MED-304, ailleurs : corriger un endroit ne
  corrige pas une classe de problème.
- Plus grave : vérifier « le document est-il emprunté ? » puis enregistrer l'emprunt n'est
  pas atomique. Deux emprunts simultanés du même document peuvent réussir tous les deux.
- **Un test instable est souvent un vrai bug.** C'est le parallélisme de `hurl --test` qui
  l'a fait apparaître.
- Quel test l'aurait trouvé à coup sûr ? Un test de concurrence, comme celui du
  catalogue. Le test de charge JMeter l'aurait-il vu ? Non : il ne fait que lire.
