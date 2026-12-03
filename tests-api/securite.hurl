# MED-305 : en-têtes de sécurité exigés après le scan ZAP. Ce test les vérifie à chaque
# push, en quelques millisecondes : un en-tête retiré par erreur se voit avant le scan.

# Réponse JSON de l'API
GET {{base}}/health
HTTP 200
[Asserts]
# 10036, 10037 : ni version du serveur, ni version de Java
header "Server" not exists
header "X-Powered-By" not exists
# 10098 : seul le portail de la ville appelle l'API depuis un navigateur (docs/API.md)
header "Access-Control-Allow-Origin" == "https://portail.ville-les-tilleuls.example"
header "Vary" contains "Origin"
# 10021 : le navigateur ne devine pas un autre type de contenu
header "X-Content-Type-Options" == "nosniff"
# 10049 : la disponibilité change à chaque emprunt, rien n'est gardé en cache
header "Cache-Control" == "no-store"

# Les réponses d'erreur ont les mêmes en-têtes
GET {{base}}/api/documents/X-99999
HTTP 404
[Asserts]
header "Server" not exists
header "Access-Control-Allow-Origin" == "https://portail.ville-les-tilleuls.example"
header "X-Content-Type-Options" == "nosniff"

# Page d'accueil HTML
GET {{base}}/
HTTP 200
[Asserts]
header "Content-Type" contains "text/html"
# 10038, 10020 : rien à charger, pas d'affichage dans un cadre
# 10055 : les directives sans repli sur default-src sont écrites explicitement
header "Content-Security-Policy" == "default-src 'none'; frame-ancestors 'none'; form-action 'none'; base-uri 'none'"
header "X-Frame-Options" == "DENY"
# 10063 : aucune fonction du navigateur (caméra, micro, position...)
header "Permissions-Policy" exists
# 90004 : page isolée des autres origines
header "Cross-Origin-Embedder-Policy" == "require-corp"
header "Cross-Origin-Opener-Policy" == "same-origin"
header "Cross-Origin-Resource-Policy" == "same-origin"
