package fr.tilleuls.mediatheque.catalogue;

import fr.tilleuls.mediatheque.model.Document;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Le catalogue des documents de la médiathèque.
 * <p>
 * L'import nocturne ajoute des documents pendant que le portail cherche : un verrou
 * lecture/écriture protège les données. Les lectures (recherches, consultations) tournent en
 * parallèle ; seul l'ajout est exclusif.
 */
public class Catalogue {

    // MED-304 : le titre sans accents est calculé une fois, à l'ajout. Avant, la recherche le
    // recalculait pour les 100 000 documents à chaque requête.
    private record Entree(Document document, String titreNormalise) {
    }

    private final List<Entree> entrees = new ArrayList<>();
    private final Map<String, Document> parCode = new HashMap<>();

    // MED-304 : remplace synchronized, qui faisait passer les recherches une par une (P95 de
    // 612 ms à 20 usagers). Retirer synchronized sans le remplacer ferait revenir la
    // ConcurrentModificationException de l'import nocturne (commit 4363b37). parCode() n'était
    // pas protégé du tout : il pouvait encore lever cette exception.
    private final ReadWriteLock verrou = new ReentrantReadWriteLock();

    public void ajouter(Document document) {
        Entree entree = new Entree(document, sansAccents(document.titre()));
        verrou.writeLock().lock();
        try {
            entrees.add(entree);
            parCode.putIfAbsent(document.code(), document);
        } finally {
            verrou.writeLock().unlock();
        }
    }

    public Optional<Document> parCode(String code) {
        verrou.readLock().lock();
        try {
            return Optional.ofNullable(parCode.get(code));
        } finally {
            verrou.readLock().unlock();
        }
    }

    /**
     * Recherche par titre, sans tenir compte des majuscules ni des accents.
     *
     * @return au plus {@code maximum} documents, dans l'ordre du catalogue
     */
    public List<Document> rechercherParTitre(String texte, int maximum) {
        String recherche = sansAccents(texte);
        List<Document> resultats = new ArrayList<>();
        verrou.readLock().lock();
        try {
            for (Entree entree : entrees) {
                if (entree.titreNormalise().contains(recherche)) {
                    resultats.add(entree.document());
                    if (resultats.size() == maximum) {
                        break;
                    }
                }
            }
        } finally {
            verrou.readLock().unlock();
        }
        return resultats;
    }

    public int taille() {
        verrou.readLock().lock();
        try {
            return entrees.size();
        } finally {
            verrou.readLock().unlock();
        }
    }

    static String sansAccents(String texte) {
        return Normalizer.normalize(texte, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }
}
