# MED-304 (étape 1) : exigence du contrat, la recherche répond en moins de 300 ms.
# Un titre absent du catalogue oblige à parcourir les 100 000 documents.
GET {{base}}/api/documents
[Query]
titre: germinal
HTTP 200
[Asserts]
duration < 300
jsonpath "$" count == 0
