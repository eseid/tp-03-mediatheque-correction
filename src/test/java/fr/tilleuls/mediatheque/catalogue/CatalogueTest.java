package fr.tilleuls.mediatheque.catalogue;

import fr.tilleuls.mediatheque.model.Document;
import fr.tilleuls.mediatheque.model.TypeDocument;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CatalogueTest {

    private final Catalogue catalogue = new Catalogue();

    private final Document miserables = new Document("L-00001", "Les Misérables", TypeDocument.LIVRE);
    private final Document petitPrince = new Document("L-00002", "Le Petit Prince", TypeDocument.LIVRE);
    private final Document asterix = new Document("B-00001", "Astérix chez les Bretons", TypeDocument.BD);

    CatalogueTest() {
        catalogue.ajouter(miserables);
        catalogue.ajouter(petitPrince);
        catalogue.ajouter(asterix);
    }

    @Test
    void la_recherche_ignore_les_majuscules_et_les_accents() {
        assertEquals(List.of(miserables), catalogue.rechercherParTitre("MISERABLES", 20));
        assertEquals(List.of(asterix), catalogue.rechercherParTitre("asterix", 20));
    }

    @Test
    void la_recherche_trouve_un_mot_au_milieu_du_titre() {
        assertEquals(List.of(petitPrince), catalogue.rechercherParTitre("petit", 20));
    }

    @Test
    void la_recherche_renvoie_au_plus_le_nombre_demande() {
        assertEquals(List.of(miserables, petitPrince), catalogue.rechercherParTitre("le", 2));
    }

    @Test
    void la_recherche_sans_resultat_renvoie_une_liste_vide() {
        assertEquals(List.of(), catalogue.rechercherParTitre("Germinal", 20));
    }

    @Test
    void on_trouve_un_document_par_son_code() {
        assertEquals(Optional.of(asterix), catalogue.parCode("B-00001"));
        assertEquals(Optional.empty(), catalogue.parCode("X-99999"));
    }

    @Test
    void la_taille_compte_les_documents_ajoutes() {
        assertEquals(3, catalogue.taille());
    }

    // MED-304 : le bug corrigé par Yanis (commit 4363b37). L'import nocturne ajoute des
    // documents pendant que le portail cherche : aucune recherche ne doit échouer. Les
    // opérations tournent dans des threads différents : un verrou jamais relâché bloquerait
    // les autres, et le test échouerait au bout de 30 secondes au lieu de rester bloqué.
    // 5 000 documents suffisent à reproduire l'exception sur le code de départ (5 fois sur 5).
    // Avec 20 000, chaque ajout attend la fin d'une recherche sur une liste de plus en plus
    // longue : l'import dépassait 5 secondes sur le runner Windows de GitHub (run #49).
    @Test
    void les_recherches_pendant_un_import_ne_levent_pas_d_exception() throws Exception {
        ExecutorService threads = Executors.newFixedThreadPool(4);
        try {
            Future<?> importNocturne = threads.submit(() -> {
                for (int i = 0; i < 5_000; i++) {
                    catalogue.ajouter(new Document("L-" + (10_000 + i), "Titre importé " + i, TypeDocument.LIVRE));
                }
            });
            List<Future<?>> portail = new ArrayList<>();
            for (int usager = 0; usager < 3; usager++) {
                portail.add(threads.submit(() -> {
                    while (!importNocturne.isDone()) {
                        catalogue.rechercherParTitre("germinal", 20);
                        catalogue.parCode("X-99999");
                        catalogue.taille();
                    }
                }));
            }
            importNocturne.get(30, TimeUnit.SECONDS);
            for (Future<?> recherches : portail) {
                // Une ConcurrentModificationException dans un thread ressort ici
                recherches.get(30, TimeUnit.SECONDS);
            }
        } finally {
            threads.shutdownNow();
        }
        assertEquals(5_003, catalogue.taille());
    }
}
