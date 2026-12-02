# MED-302 : recherche et document (docs/API.md). Lecture seule : ce fichier ne modifie
# aucune donnée, il peut tourner en parallèle des autres.

# Recherche sans tenir compte des majuscules ni des accents
GET {{base}}/api/documents
[Query]
titre: MISERABLES
HTTP 200
[Asserts]
header "Content-Type" contains "application/json"
jsonpath "$" count == 1
jsonpath "$[0].code" == "L-00001"
jsonpath "$[0].titre" == "Les Misérables"
jsonpath "$[0].type" == "LIVRE"
# Emprunté par Mme Dupont au démarrage
jsonpath "$[0].disponible" == false
[Captures]
code: jsonpath "$[0].code"

# Enchaînement : le code trouvé par la recherche donne le document
GET {{base}}/api/documents/{{code}}
HTTP 200
[Asserts]
jsonpath "$.code" == "{{code}}"
jsonpath "$.titre" == "Les Misérables"

# Les accents de la recherche sont ignorés aussi
GET {{base}}/api/documents
[Query]
titre: astérix
HTTP 200
[Asserts]
jsonpath "$[0].code" == "B-00001"
jsonpath "$[0].type" == "BD"

# Au plus 20 résultats
GET {{base}}/api/documents
[Query]
titre: jardin
HTTP 200
[Asserts]
jsonpath "$" count == 20

# 3 caractères : accepté
GET {{base}}/api/documents
[Query]
titre: nui
HTTP 200
[Asserts]
jsonpath "$" isCollection

# Aucun résultat : une liste vide, pas une erreur
GET {{base}}/api/documents
[Query]
titre: germinal
HTTP 200
[Asserts]
jsonpath "$" count == 0

# Moins de 3 caractères : 400
GET {{base}}/api/documents
[Query]
titre: le
HTTP 400
[Asserts]
jsonpath "$.erreur" isString

# Paramètre absent : 400
GET {{base}}/api/documents
HTTP 400
[Asserts]
jsonpath "$.erreur" isString

# Document inconnu : 404
GET {{base}}/api/documents/X-99999
HTTP 404
[Asserts]
header "Content-Type" contains "application/json"
jsonpath "$.erreur" isString
