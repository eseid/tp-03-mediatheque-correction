# MED-302 : emprunts (docs/API.md). Ce fichier est le seul à emprunter : Mme Leroy (A-0003)
# et Le Petit Prince (L-00002) ne servent nulle part ailleurs (fichiers lancés en parallèle).

# Mme Leroy emprunte Le Petit Prince, disponible au démarrage
POST {{base}}/api/emprunts
{ "adherent": "A-0003", "document": "L-00002" }
HTTP 201
[Asserts]
jsonpath "$.adherent" == "A-0003"
jsonpath "$.document" == "L-00002"
# Le contrat donne des dates sans heure (2026-11-26) : isIsoDate, qui attend une heure,
# ne convient pas.
jsonpath "$.dateEmprunt" matches /^\d{4}-\d{2}-\d{2}$/
jsonpath "$.dateRetourPrevue" matches /^\d{4}-\d{2}-\d{2}$/

# Le document n'est plus disponible
GET {{base}}/api/documents/L-00002
HTTP 200
[Asserts]
jsonpath "$.disponible" == false

# Document déjà emprunté : règle métier, 409
POST {{base}}/api/emprunts
{ "adherent": "E-0001", "document": "L-00002" }
HTTP 409
[Asserts]
jsonpath "$.erreur" isString

# Adhérent inconnu : 404
POST {{base}}/api/emprunts
{ "adherent": "Z-9999", "document": "L-00002" }
HTTP 404
[Asserts]
jsonpath "$.erreur" isString

# Document inconnu : 404
POST {{base}}/api/emprunts
{ "adherent": "A-0003", "document": "X-99999" }
HTTP 404
[Asserts]
jsonpath "$.erreur" isString

# Champ manquant : 400
POST {{base}}/api/emprunts
{ "adherent": "A-0003" }
HTTP 400
[Asserts]
jsonpath "$.erreur" isString

# JSON invalide : 400
POST {{base}}/api/emprunts
Content-Type: application/json
```
{ "adherent":
```
HTTP 400
[Asserts]
jsonpath "$.erreur" isString

# Corps JSON valide, mais sans aucun champ : 400 (champ manquant)
POST {{base}}/api/emprunts
Content-Type: application/json
```
null
```
HTTP 400
[Asserts]
jsonpath "$.erreur" isString
