# MED-302 : réservations (docs/API.md, docs/SPEC_RESERVATION.md). M. Petit (A-0002) et
# Les Misérables (L-00001) ne sont réservés que dans ce fichier.

# M. Petit réserve Les Misérables, emprunté par Mme Dupont
POST {{base}}/api/reservations
{ "adherent": "A-0002", "document": "L-00001" }
HTTP 201
[Asserts]
jsonpath "$.adherent" == "A-0002"
jsonpath "$.document" == "L-00001"
jsonpath "$.statut" == "EN_ATTENTE"
jsonpath "$.dateReservation" matches /^\d{4}-\d{2}-\d{2}$/
jsonpath "$.dateLimiteRetrait" == null
[Captures]
date_reservation: jsonpath "$.dateReservation"

# Enchaînement : la réservation apparaît dans la liste de M. Petit
GET {{base}}/api/adherents/A-0002/reservations
HTTP 200
[Asserts]
jsonpath "$" count == 1
jsonpath "$[0].document" == "L-00001"
jsonpath "$[0].statut" == "EN_ATTENTE"
jsonpath "$[0].dateReservation" == "{{date_reservation}}"

# Déjà réservé par cet adhérent : 409
POST {{base}}/api/reservations
{ "adherent": "A-0002", "document": "L-00001" }
HTTP 409
[Asserts]
jsonpath "$.erreur" isString

# Document disponible en rayon : 409
POST {{base}}/api/reservations
{ "adherent": "A-0002", "document": "V-00001" }
HTTP 409
[Asserts]
jsonpath "$.erreur" isString

# Adhérent inconnu : 404
POST {{base}}/api/reservations
{ "adherent": "Z-9999", "document": "L-00001" }
HTTP 404
[Asserts]
jsonpath "$.erreur" isString

# Document inconnu : 404
POST {{base}}/api/reservations
{ "adherent": "A-0002", "document": "X-99999" }
HTTP 404
[Asserts]
jsonpath "$.erreur" isString

# Un adhérent sans réservation : une liste vide
GET {{base}}/api/adherents/S-0001/reservations
HTTP 200
[Asserts]
jsonpath "$" count == 0

# Adhérent inconnu : 404
GET {{base}}/api/adherents/Z-9999/reservations
HTTP 404
[Asserts]
jsonpath "$.erreur" isString
