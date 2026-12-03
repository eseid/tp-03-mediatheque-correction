package fr.tilleuls.mediatheque.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import fr.tilleuls.mediatheque.catalogue.Catalogue;
import fr.tilleuls.mediatheque.emprunt.EmpruntRefuseException;
import fr.tilleuls.mediatheque.emprunt.EmpruntRepository;
import fr.tilleuls.mediatheque.emprunt.ServiceEmprunt;
import fr.tilleuls.mediatheque.model.Adherent;
import fr.tilleuls.mediatheque.model.Document;
import fr.tilleuls.mediatheque.model.Emprunt;
import fr.tilleuls.mediatheque.model.Reservation;
import fr.tilleuls.mediatheque.reservation.ReservationRefuseeException;
import fr.tilleuls.mediatheque.reservation.ReservationRepository;
import fr.tilleuls.mediatheque.reservation.ServiceReservation;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * API HTTP de la médiathèque, pour le portail web de la ville. Contrat : docs/API.md
 */
public class ServeurApi {

    private static final int RESULTATS_MAX = 20;
    private static final int LONGUEUR_MIN_RECHERCHE = 3;
    private static final String ORIGINE_PORTAIL = "https://portail.ville-les-tilleuls.example";

    private final HttpServer serveur;
    private final ExecutorService executeur = Executors.newFixedThreadPool(32);
    private final ObjectMapper json = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final Catalogue catalogue;
    private final Map<String, Adherent> adherents;
    private final EmpruntRepository emprunts;
    private final ReservationRepository reservations;
    private final ServiceEmprunt serviceEmprunt;
    private final ServiceReservation serviceReservation;

    record DocumentJson(String code, String titre, String type, boolean disponible) {
    }

    record EmpruntJson(String adherent, String document, LocalDate dateEmprunt, LocalDate dateRetourPrevue) {
    }

    record ReservationJson(String adherent, String document, String statut, LocalDate dateReservation,
                           LocalDate dateLimiteRetrait) {
    }

    record Erreur(String erreur) {
    }

    public ServeurApi(int port, Catalogue catalogue, Map<String, Adherent> adherents,
                      EmpruntRepository emprunts, ReservationRepository reservations,
                      ServiceEmprunt serviceEmprunt, ServiceReservation serviceReservation) throws IOException {
        this.catalogue = catalogue;
        this.adherents = adherents;
        this.emprunts = emprunts;
        this.reservations = reservations;
        this.serviceEmprunt = serviceEmprunt;
        this.serviceReservation = serviceReservation;
        this.serveur = HttpServer.create(new InetSocketAddress(port), 0);
        serveur.setExecutor(executeur);
        serveur.createContext("/", this::traiter);
    }

    public void demarrer() {
        serveur.start();
    }

    public void arreter() {
        serveur.stop(0);
        executeur.shutdownNow();
    }

    public int port() {
        return serveur.getAddress().getPort();
    }

    private void traiter(HttpExchange echange) throws IOException {
        try {
            router(echange);
        } catch (RuntimeException e) {
            repondre(echange, 500, new Erreur("Erreur interne"));
        } finally {
            echange.close();
        }
    }

    private void router(HttpExchange echange) throws IOException {
        String methode = echange.getRequestMethod();
        String chemin = echange.getRequestURI().getPath();
        if (chemin.equals("/") && methode.equals("GET")) {
            accueil(echange);
        } else if (chemin.equals("/health") && methode.equals("GET")) {
            repondre(echange, 200, Map.of("status", "UP"));
        } else if (chemin.equals("/api/documents") && methode.equals("GET")) {
            rechercher(echange);
        } else if (chemin.startsWith("/api/documents/") && methode.equals("GET")) {
            document(echange, chemin.substring("/api/documents/".length()));
        } else if (chemin.equals("/api/emprunts") && methode.equals("POST")) {
            emprunter(echange);
        } else if (chemin.equals("/api/reservations") && methode.equals("POST")) {
            reserver(echange);
        } else if (chemin.startsWith("/api/adherents/") && chemin.endsWith("/reservations") && methode.equals("GET")) {
            String numero = chemin.substring("/api/adherents/".length(), chemin.length() - "/reservations".length());
            reservationsDe(echange, numero);
        } else {
            repondre(echange, 404, new Erreur("Ressource inconnue : " + methode + " " + chemin));
        }
    }

    private void accueil(HttpExchange echange) throws IOException {
        String page = """
                <!DOCTYPE html>
                <html lang="fr">
                <head><meta charset="utf-8"><title>Médiathèque Les Tilleuls - API</title></head>
                <body>
                <h1>Médiathèque Les Tilleuls - API</h1>
                <ul>
                <li><a href="/health">/health</a></li>
                <li><a href="/api/documents?titre=jardin">/api/documents?titre=jardin</a></li>
                <li><a href="/api/documents/L-00001">/api/documents/L-00001</a></li>
                <li><a href="/api/adherents/A-0001/reservations">/api/adherents/A-0001/reservations</a></li>
                </ul>
                </body>
                </html>
                """;
        envoyer(echange, 200, "text/html; charset=utf-8", page.getBytes(StandardCharsets.UTF_8));
    }

    private void rechercher(HttpExchange echange) throws IOException {
        String titre = parametre(echange, "titre").orElse("");
        if (titre.length() < LONGUEUR_MIN_RECHERCHE) {
            repondre(echange, 400, new Erreur("Le paramètre titre doit faire au moins "
                    + LONGUEUR_MIN_RECHERCHE + " caractères"));
            return;
        }
        List<DocumentJson> resultats = catalogue.rechercherParTitre(titre, RESULTATS_MAX).stream()
                .map(this::versJson)
                .toList();
        repondre(echange, 200, resultats);
    }

    private void document(HttpExchange echange, String code) throws IOException {
        Optional<Document> document = catalogue.parCode(code);
        if (document.isEmpty()) {
            repondre(echange, 404, new Erreur("Document inconnu : " + code));
            return;
        }
        repondre(echange, 200, versJson(document.get()));
    }

    private void emprunter(HttpExchange echange) throws IOException {
        Optional<Demande> demande = lireDemande(echange);
        if (demande.isEmpty()) {
            return;
        }
        try {
            Emprunt emprunt = serviceEmprunt.emprunter(demande.get().adherent(), demande.get().document());
            repondre(echange, 201, new EmpruntJson(emprunt.adherent().numero(), emprunt.document().code(),
                    emprunt.dateEmprunt(), emprunt.dateRetourPrevue()));
        } catch (EmpruntRefuseException e) {
            repondre(echange, 409, new Erreur(e.getMessage()));
        }
    }

    private void reserver(HttpExchange echange) throws IOException {
        Optional<Demande> demande = lireDemande(echange);
        if (demande.isEmpty()) {
            return;
        }
        try {
            Reservation reservation = serviceReservation.reserver(demande.get().adherent(), demande.get().document());
            repondre(echange, 201, versJson(reservation));
        } catch (ReservationRefuseeException e) {
            // MED-302 : 409, comme le dit le contrat (docs/API.md). Avant : 200. Le portail ne lit
            // que le code HTTP : il affichait « réservation enregistrée » pour un refus.
            repondre(echange, 409, new Erreur(e.getMessage()));
        }
    }

    private void reservationsDe(HttpExchange echange, String numero) throws IOException {
        if (!adherents.containsKey(numero)) {
            repondre(echange, 404, new Erreur("Adhérent inconnu : " + numero));
            return;
        }
        repondre(echange, 200, reservations.deLAdherent(numero).stream().map(this::versJson).toList());
    }

    private record Demande(Adherent adherent, Document document) {
    }

    /**
     * Lit un corps {"adherent": "...", "document": "..."}. Répond 400 ou 404 et renvoie vide si la
     * demande n'est pas valable.
     */
    private Optional<Demande> lireDemande(HttpExchange echange) throws IOException {
        Map<?, ?> corps;
        try (InputStream entree = echange.getRequestBody()) {
            corps = json.readValue(entree, Map.class);
        } catch (IOException e) {
            repondre(echange, 400, new Erreur("Corps JSON invalide"));
            return Optional.empty();
        }
        // MED-302 : un corps JSON valide mais vide (null) provoquait une NullPointerException,
        // donc un 500. Le contrat dit 400 pour un champ manquant.
        if (corps == null || !(corps.get("adherent") instanceof String numero) || !(corps.get("document") instanceof String code)) {
            repondre(echange, 400, new Erreur("Les champs adherent et document sont obligatoires"));
            return Optional.empty();
        }
        Adherent adherent = adherents.get(numero);
        if (adherent == null) {
            repondre(echange, 404, new Erreur("Adhérent inconnu : " + numero));
            return Optional.empty();
        }
        Optional<Document> document = catalogue.parCode(code);
        if (document.isEmpty()) {
            repondre(echange, 404, new Erreur("Document inconnu : " + code));
            return Optional.empty();
        }
        return Optional.of(new Demande(adherent, document.get()));
    }

    private DocumentJson versJson(Document document) {
        return new DocumentJson(document.code(), document.titre(), document.type().name(),
                !emprunts.estEmprunte(document.code()));
    }

    private ReservationJson versJson(Reservation reservation) {
        return new ReservationJson(reservation.adherent().numero(), reservation.document().code(),
                reservation.statut().name(), reservation.dateReservation(), reservation.dateLimiteRetrait());
    }

    private Optional<String> parametre(HttpExchange echange, String nom) {
        String requete = echange.getRequestURI().getRawQuery();
        if (requete == null) {
            return Optional.empty();
        }
        for (String paire : requete.split("&")) {
            int egal = paire.indexOf('=');
            if (egal > 0 && paire.substring(0, egal).equals(nom)) {
                return Optional.of(URLDecoder.decode(paire.substring(egal + 1), StandardCharsets.UTF_8));
            }
        }
        return Optional.empty();
    }

    private void repondre(HttpExchange echange, int statut, Object corps) throws IOException {
        envoyer(echange, statut, "application/json; charset=utf-8", json.writeValueAsBytes(corps));
    }

    private void envoyer(HttpExchange echange, int statut, String type, byte[] corps) throws IOException {
        Headers entetes = echange.getResponseHeaders();
        entetes.set("Content-Type", type);
        // MED-305, alerte ZAP 10098 : seul le portail de la ville appelle l'API depuis un
        // navigateur (docs/API.md). Avant : « * », n'importe quel site pouvait l'appeler depuis
        // le navigateur d'un usager.
        entetes.set("Access-Control-Allow-Origin", ORIGINE_PORTAIL);
        entetes.set("Vary", "Origin");
        // MED-305, alertes 10036 et 10037 : plus d'en-têtes Server ni X-Powered-By. La version
        // exacte du serveur et de Java aide surtout un attaquant à choisir sa faille. Le support
        // a /health et les logs.
        // MED-305, alerte 10021 : le navigateur s'en tient au Content-Type annoncé.
        entetes.set("X-Content-Type-Options", "nosniff");
        // MED-305, alerte 10049 : la disponibilité change à chaque emprunt, aucun cache.
        entetes.set("Cache-Control", "no-store");
        if (type.startsWith("text/html")) {
            // MED-305, alertes 10038, 10020, 10063, 90004, sur la page d'accueil. Elle n'a ni
            // script, ni style, ni ressource externe : on peut tout interdire sans rien casser.
            // 10055 : frame-ancestors, form-action et base-uri ne se replient pas sur
            // default-src. Absents, ils autorisent tout : on les écrit explicitement.
            entetes.set("Content-Security-Policy",
                    "default-src 'none'; frame-ancestors 'none'; form-action 'none'; base-uri 'none'");
            entetes.set("X-Frame-Options", "DENY");
            entetes.set("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()");
            entetes.set("Cross-Origin-Embedder-Policy", "require-corp");
            entetes.set("Cross-Origin-Opener-Policy", "same-origin");
            entetes.set("Cross-Origin-Resource-Policy", "same-origin");
        }
        echange.sendResponseHeaders(statut, corps.length);
        try (OutputStream sortie = echange.getResponseBody()) {
            sortie.write(corps);
        }
    }
}
