# TP 3 - La médiathèque ouvre son API

**Durée** : un après-midi (environ 3 h 30)
**Socle obligatoire** : tickets MED-301 à MED-305 · **Bonus** : MED-306

## Le contexte

Troisième semaine de mission. Les réservations sont en production. Inès a ajouté une
**API HTTP**, pour que le portail web de la ville puisse chercher dans le catalogue,
emprunter et réserver en ligne. Le contrat de l'API est dans
[docs/API.md](docs/API.md).

Le chef de projet vous a laissé ce message :

> Le portail ouvre dans deux semaines. La mairie exige un scan de sécurité avant la
> mise en ligne. Et Nadia me dit que le samedi, quand tout le monde cherche en même
> temps, « ça rame ». Personne n'a testé l'API autrement qu'en cliquant dans le
> navigateur.

Votre mission : tester l'API comme le portail l'utilisera, et mettre ces tests dans
la CI. Fonctionnel, performance, sécurité.

### Comment lire un ticket

Chaque ticket donne un **objectif** et des **critères d'acceptation**. Si vous bloquez
plus de 10 minutes, ouvrez les indices, un par un.

## Avant de commencer (15 min)

Même environnement qu'aux TP 1 et 2 (JDK 21 et Git, ou GitHub Codespaces), plus deux
outils à **dézipper**, sans installation :

| Outil | Windows | Linux, macOS |
|---|---|---|
| [Hurl 8.1.0](https://github.com/Orange-OpenSource/hurl/releases/tag/8.1.0) | `hurl-8.1.0-x86_64-pc-windows-msvc.zip` | l'archive `.tar.gz` de votre système |
| [JMeter 5.6.3](https://jmeter.apache.org/download_jmeter.cgi) | `apache-jmeter-5.6.3.zip` | `apache-jmeter-5.6.3.tgz` |

Dézippez-les par exemple dans `C:\outils\` (Windows) ou `~/outils/`. Vérifiez :

**Windows (PowerShell)**

```powershell
C:\outils\hurl-8.1.0-x86_64-pc-windows-msvc\hurl.exe --version
C:\outils\apache-jmeter-5.6.3\bin\jmeter.bat --version
```

**Linux, macOS, Git Bash**

```bash
~/outils/hurl-8.1.0-<votre-systeme>/bin/hurl --version
~/outils/apache-jmeter-5.6.3/bin/jmeter --version
```

Ensuite, comme d'habitude : **forkez** ce dépôt, clonez **votre fork**, activez les
workflows dans l'onglet **Actions**. Une branche par ticket, une Pull Request vers le
`main` de votre fork.

## MED-301 - Démarrer l'API et l'appeler · 20 min

**Objectif** : faire tourner l'API sur votre poste, et écrire votre premier test Hurl.

**Windows (PowerShell)**

```powershell
.\mvnw.cmd package -DskipTests
java -jar target\mediatheque-api.jar
```

**Linux, macOS, Git Bash, Codespaces**

```bash
./mvnw package -DskipTests
java -jar target/mediatheque-api.jar
```

Ouvrez http://localhost:8080 dans un navigateur, et cliquez sur les liens. L'API
tourne tant que la fenêtre du terminal est ouverte : lancez vos tests depuis un
**second** terminal.

Créez le dossier `tests-api/` à la racine du projet, et dedans un fichier
`health.hurl`. Un fichier Hurl décrit des requêtes, chacune suivie de ce qu'on attend
de la réponse. Commencez par celle-ci :

```hurl
GET {{base}}/health
HTTP 200
[Asserts]
jsonpath "$.status" == "UP"
```

`{{base}}` est une variable, donnée au lancement. Le même test pourra ainsi viser
votre poste ou la CI :

```bash
hurl --test --variable base=http://localhost:8080 tests-api/
```

**Critères d'acceptation**
- Le fichier `tests-api/health.hurl` passe.
- Il vérifie aussi que la réponse est bien du JSON (en-tête `Content-Type`).

## MED-302 - Tester l'API à partir du contrat · 40 min

**Objectif** : vérifier que l'API respecte [docs/API.md](docs/API.md), endpoint par
endpoint.

Comme au TP 2 avec les spécifications : la valeur attendue vient du **contrat**, pas
de ce que l'API répond aujourd'hui. Si les deux ne sont pas d'accord, c'est l'API qui
a tort.

**Étape 1 : lire le contrat.** Ouvrez `docs/API.md`. Pour chaque endpoint, repérez ce
qu'il répond quand tout va bien, et les codes d'erreur qu'il peut renvoyer. Gardez
sous la main le tableau des données de démonstration, en bas du contrat : vos tests
s'appuient dessus. Voici ce qu'il y a à couvrir :

| Endpoint | Cas nominal | Erreurs prévues par le contrat |
|---|---|---|
| `GET /api/documents?titre=...` | `200`, une liste | `400` |
| `GET /api/documents/{code}` | `200`, un document | `404` |
| `POST /api/emprunts` | `201`, l'emprunt | `400`, `404`, `409` |
| `POST /api/reservations` | `201`, la réservation | `404`, `409` |
| `GET /api/adherents/{numero}/reservations` | `200`, une liste | `404` |

**Étape 2 : écrire les tests.** Dans `tests-api/`, à côté de `health.hurl`, créez un
fichier par partie du contrat : `documents.hurl`, `emprunts.hurl` et
`reservations.hurl`. Un fichier peut contenir plusieurs requêtes : elles s'exécutent
dans l'ordre, l'une après l'autre.

Une requête `POST` porte son corps JSON juste sous la ligne de la requête. Un cas
d'erreur se teste comme un cas nominal, avec le code attendu et le corps d'erreur :

```hurl
# Emprunter un document disponible
POST {{base}}/api/emprunts
{ "adherent": "A-0002", "document": "L-00002" }
HTTP 201
[Asserts]
jsonpath "$.document" == "L-00002"

# Un document qui n'existe pas
GET {{base}}/api/documents/X-99999
HTTP 404
[Asserts]
jsonpath "$.erreur" exists
```

Pour chaque valeur attendue, demandez-vous : « est-ce écrit dans le contrat ? ». Ne
copiez pas une réponse de l'API pour en faire un test.

**Étape 3 : lancer et trier les échecs.** Lancez tous les tests avec la commande de
MED-301. Pour chaque test en échec, relisez le contrat :

- le test ne correspond pas au contrat : corrigez le test ;
- l'API ne fait pas ce que dit le contrat : vous avez trouvé un écart. Corrigez-le dans
  le code de l'API, `src/main/java/fr/tilleuls/mediatheque/api/ServeurApi.java`.

Après une modification du code, arrêtez l'API (`Ctrl+C`), reconstruisez-la avec
`package`, puis relancez-la. Notez chaque écart trouvé dans `NOTES.md`.

**Critères d'acceptation**
- Chaque endpoint du contrat a au moins un test du cas nominal.
- Chaque code d'erreur décrit dans le contrat (`400`, `404`, `409`) est testé au
  moins une fois, avec le corps `{"erreur": ...}`.
- Au moins un test enchaîne deux requêtes : il réutilise une valeur de la première
  réponse dans la seconde.
- Les écarts entre l'API et le contrat sont corrigés **dans le code**, pas dans les
  tests.

<details>
<summary>Indice 1</summary>

Hurl sait passer des paramètres (`[Query]`), compter les éléments d'une liste
(`jsonpath "$" count == 20`) et capturer une valeur pour la réutiliser
(`[Captures]`). Voir la [documentation de Hurl](https://hurl.dev/docs/hurl-file.html).
</details>

<details>
<summary>Indice 2</summary>

Vos tests passent une fois, puis échouent si vous les relancez ? Les données sont en
mémoire : un document emprunté le reste jusqu'au redémarrage de l'API. Et
`hurl --test` lance les fichiers **en parallèle** : deux fichiers ne doivent pas
emprunter le même document.
</details>

<details>
<summary>Indice 3</summary>

Relisez la phrase du contrat : « le portail ne lit pas le texte de l'erreur ». Que
voit un usager si l'API répond `200` à une demande refusée ?
</details>

**Question pour le débrief** : que se passait-il, côté portail, pour un usager dont la
réservation était refusée ?

## MED-303 - Les tests API dans la CI · 30 min

**Objectif** : à chaque push, la CI démarre l'API et lance vos tests Hurl.

**Critères d'acceptation**
- Un job `tests-api`, qui ne démarre que si `tests-unitaires` est vert. Il tourne sur
  `runs-on: ubuntu-24.04`, pas sur `ubuntu-latest` : le binaire de Hurl 8.1.0 a besoin
  d'une bibliothèque (`libxml2.so.2`) qu'Ubuntu 26.04, l'image actuelle de
  `ubuntu-latest`, ne fournit plus.
- Il installe Hurl dans une **version précise** (pas « la dernière »).
- Il construit le jar, démarre l'API en arrière-plan, et attend qu'elle réponde sur
  `/health` (60 secondes au maximum) avant de lancer les tests.
- Le job échoue si un test échoue. Les logs de l'API sont affichés quand le job
  échoue.
- Un rapport JUnit et un rapport HTML sont téléchargeables depuis le run, **même
  quand les tests échouent**.

<details>
<summary>Indice 1</summary>

Sur le runner Linux : `java -jar target/mediatheque-api.jar > api.log 2>&1 &` démarre
l'API en arrière-plan. Une boucle `for i in $(seq 1 30)` avec
`curl -sf http://localhost:8080/health` et `sleep 2` permet d'attendre.
</details>

<details>
<summary>Indice 2</summary>

Hurl produit des rapports avec `--report-junit` et `--report-html`. Pour un step qui
ne tourne qu'en cas d'échec : `if: failure()`. Pour un step qui tourne dans tous
les cas : `if: ${{ !cancelled() }}`.
</details>

**Question pour le débrief** : pourquoi installer une version précise de Hurl, plutôt
que la dernière ?

## MED-304 - « Ça rame le samedi » · 40 min

**Objectif** : vérifier l'exigence de performance du contrat (moins de 300 ms, avec
une vingtaine d'usagers en même temps), trouver pourquoi elle n'est pas tenue, et la
surveiller dans la CI.

**Étape 1 : un test de temps de réponse.** Ajoutez à vos tests Hurl une recherche
d'un titre que la médiathèque n'a pas (`titre=germinal`), avec l'assertion
`duration < 300`. Lancez-le.

**Étape 2 : un test de charge.** Le plan JMeter [perf/recherche.jmx](perf/recherche.jmx)
simule des usagers qui cherchent dans le catalogue. Ouvrez-le dans l'interface de
JMeter (`jmeter.bat` ou `jmeter`, sans argument) pour voir comment il est construit.
Puis lancez-le en ligne de commande, d'abord avec **1** usager, puis avec **20** :

**Windows (PowerShell)**

```powershell
C:\outils\apache-jmeter-5.6.3\bin\jmeter.bat -n -t perf\recherche.jmx -Jutilisateurs=20 -l resultats.jtl -e -o rapport-jmeter
```

**Linux, macOS, Git Bash**

```bash
~/outils/apache-jmeter-5.6.3/bin/jmeter -n -t perf/recherche.jmx -Jutilisateurs=20 -l resultats.jtl -e -o rapport-jmeter
```

Ouvrez `rapport-jmeter/index.html`. Relevez le temps de réponse au 95e percentile
(P95) et le débit (requêtes par seconde). Supprimez `resultats.jtl` et
`rapport-jmeter` avant chaque nouveau lancement.

**Étape 3 : trouver et corriger.** Puis relancez les mesures.

**Étape 4 : dans la CI.** Un job `performance` lance le plan avec 20 usagers.

**Critères d'acceptation**
- Dans `NOTES.md` : le P95 et le débit, avec 1 et 20 usagers, avant et après la
  correction.
- Après correction, le P95 avec 20 usagers est sous les 300 ms, sur votre poste.
- La correction ne réintroduit pas le bug que le code actuel corrigeait.
- Le job `performance` échoue si le P95 dépasse 300 ms. Le rapport HTML de JMeter
  est téléchargeable depuis le run.

<details>
<summary>Indice 1</summary>

Avec 20 usagers au lieu d'un seul, le débit a-t-il beaucoup augmenté ? Si le débit
plafonne quand on ajoute des usagers, les requêtes s'attendent les unes les autres.
</details>

<details>
<summary>Indice 2</summary>

`git log -p -- src/main/java/fr/tilleuls/mediatheque/catalogue/Catalogue.java`.
Lisez le message du dernier commit : quel problème corrigeait-il ? Il ne faut pas le
faire revenir.
</details>

<details>
<summary>Indice 3</summary>

À chaque recherche, que recalcule `rechercherParTitre` pour les 100 000 documents,
alors que ça pourrait l'être une seule fois ?
</details>

<details>
<summary>Indice 4</summary>

Le rapport HTML de JMeter s'accompagne d'un fichier `statistics.json`. Le P95 de
l'ensemble des requêtes y est dans `.Total.pct2ResTime`. `jq` est installé sur les
runners GitHub.
</details>

**Questions pour le débrief** : pourquoi le test Hurl de l'étape 1 n'a-t-il rien vu ?
Peut-on se fier à une mesure de performance faite sur un runner GitHub ?

## MED-305 - Le scan de sécurité de la mairie · 35 min

**Objectif** : scanner l'API avec OWASP ZAP dans la CI, traiter chaque alerte, puis
rendre le scan bloquant.

**Critères d'acceptation**
- Un job `securite-api`, qui ne démarre que si `tests-api` est vert, démarre l'API et
  lance le scan *baseline* de ZAP avec l'action `zaproxy/action-baseline`.
- Le rapport du scan est téléchargeable depuis le run.
- Chaque alerte est traitée : **corrigée** dans le code, ou **ignorée avec une
  justification écrite** dans un fichier de règles `.zap/rules.tsv`.
- Une fois toutes les alertes traitées, le job **échoue** si une nouvelle alerte
  apparaît.
- Dans `NOTES.md` : pour chaque alerte, ce que vous avez décidé et pourquoi.

<details>
<summary>Indice 1</summary>

Lisez la [documentation de l'action](https://github.com/zaproxy/action-baseline) :
regardez les options `rules_file_name`, `fail_action` et `allow_issue_writing`. Sans
cette dernière, l'action ouvre une *issue* dans votre dépôt à chaque scan.
</details>

<details>
<summary>Indice 2</summary>

Dans `rules.tsv`, une ligne par règle : l'identifiant de la règle, `IGNORE`, `WARN`
ou `FAIL`, puis un commentaire. Les colonnes sont séparées par des **tabulations**.
L'identifiant de chaque règle figure dans le rapport.
</details>

<details>
<summary>Indice 3</summary>

Relisez la section « Règles communes » de [docs/API.md](docs/API.md) : **qui** a
besoin d'appeler l'API depuis un navigateur ?
</details>

**Question pour le débrief** : le scan est vert. L'API est-elle sûre ?

## MED-306 (bonus) - Des dépendances à jour · 25 min

**Objectif** : être prévenu, par une Pull Request, quand une dépendance ou une action
GitHub a une nouvelle version.

**Critères d'acceptation**
- Dependabot surveille les dépendances Maven **et** les actions GitHub du workflow,
  une fois par semaine.
- Les mises à jour mineures et correctives sont regroupées en une seule Pull Request.
- Au moins une Pull Request de Dependabot a été ouverte sur votre fork, et la CI a
  tourné dessus.
- Dans `NOTES.md` : votre position, argumentée. Faut-il merger automatiquement une
  mise à jour corrective quand la CI est verte ?

**Question pour le débrief** : qu'est-ce que votre CI vérifie vraiment, quand elle
passe au vert sur une Pull Request de Dependabot ?

## Ce que vous rendez

- Le lien vers votre fork, avec le workflow final sur `main`.
- Un fichier `NOTES.md` à la racine : pour chaque ticket, 3 ou 4 lignes. Ce que
  vous avez trouvé, ce que vous avez changé, pourquoi, et les mesures demandées.
