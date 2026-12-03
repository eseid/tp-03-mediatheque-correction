# MED-301 : l'API est démarrée et répond. Lancement :
#   hurl --test --variable base=http://localhost:8080 tests-api/
GET {{base}}/health
HTTP 200
[Asserts]
header "Content-Type" contains "application/json"
jsonpath "$.status" == "UP"
