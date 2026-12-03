# TP 3 - Notes

## MED-301 - Démarrer l'API et l'appeler

- L'API démarre avec `java -jar target/mediatheque-api.jar` et annonce son port et le
  nombre de documents (100 132). Hurl se lance depuis un second terminal.
- `tests-api/health.hurl` vérifie le code `200`, le `Content-Type` JSON et `status: UP`.
- Déjà visible dans la réponse : `Server: Mediatheque-API/1.4.0`, `X-Powered-By: Java/...`
  et `Access-Control-Allow-Origin: *`. À revoir au scan de sécurité (MED-305).
